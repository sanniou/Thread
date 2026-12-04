package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.data.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.repository.BookmarkQueryRepository
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.absoluteDateTimeLabelV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryItemV2
import ai.saniou.thread.v2.library.LibraryPageDataV2
import ai.saniou.thread.v2.library.LibraryQueryV2
import ai.saniou.thread.v2.library.LibraryTypeV2
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

/**
 * Reader article state the Library row needs.
 *
 * The two article surfaces are two tables: the Reader article row keeps
 * `isBookmarked`/`isRead`, the Library keeps a `Bookmark` row. This port is the
 * narrow join used by the Library page, so the adapter never reaches into
 * `ReaderRepository` from presentation code.
 */
interface LibraryArticleStateV2 {
    suspend fun isRead(articleId: String): Boolean
    suspend fun setBookmarked(articleId: String, bookmarked: Boolean)

    companion object {
        val None: LibraryArticleStateV2 = object : LibraryArticleStateV2 {
            override suspend fun isRead(articleId: String): Boolean = false
            override suspend fun setBookmarked(articleId: String, bookmarked: Boolean) = Unit
        }
    }
}

/** Production [LibraryArticleStateV2] over [ReaderRepository]. */
class ReaderArticleStateV2(
    private val readerRepository: ReaderRepository,
) : LibraryArticleStateV2 {
    override suspend fun isRead(articleId: String): Boolean =
        runCatching { readerRepository.getArticle(articleId)?.isRead }.getOrNull() == true

    override suspend fun setBookmarked(articleId: String, bookmarked: Boolean) {
        readerRepository.markArticleAsBookmarked(articleId, bookmarked)
    }
}

/**
 * Production [LibraryDependenciesV2].
 *
 * - A page is one keyset read from the repository: the [LibraryQueryV2.anchor]
 *   is the previous page's opaque token (`(createdAt, id)` position), the type
 *   chip is a real SQL predicate, keyword and tag keep the repository's own
 *   rules, and the total plus the per-type counts come from the same queries.
 * - Reader article rows join the article's read flag through
 *   [LibraryArticleStateV2]; a failing article read degrades to "unread" instead
 *   of failing the whole page.
 * - Removing an article bookmark clears the Reader bookmark flag as well, and
 *   undo restores both the stored row (original timestamp and tags) and the flag.
 */
class DomainLibraryDependenciesV2(
    private val bookmarkRepository: BookmarkRepository,
    private val bookmarkQuery: BookmarkQueryRepository,
    private val articleState: LibraryArticleStateV2 = LibraryArticleStateV2.None,
    private val nowMs: () -> Long = { currentTimeMs() },
    private val onOpenItem: (LibraryItemV2) -> Unit = {},
    private val onCopyLink: (String) -> Unit = {},
    private val onOpenLink: (String) -> Unit = {},
) : LibraryDependenciesV2 {

    override suspend fun load(query: LibraryQueryV2): Result<LibraryPageDataV2> = runCatching {
        val keyword = query.keyword.trim()
        val tags = query.tags
        val page = bookmarkQuery.getBookmarksPage(
            query = keyword.ifBlank { null },
            tags = tags.ifEmpty { null },
            type = query.type.wireName,
            request = PageRequest(
                anchor = query.anchor,
                limit = PageSize,
                queryFingerprint = LocalPagingQueries.library(keyword, tags, query.type.wireName),
            ),
        ).getOrThrow()
        val now = nowMs()
        val items = page.items.toLibraryItems(now)
        val typeCounts = bookmarkQuery.getBookmarkTypeCounts(
            query = keyword.ifBlank { null },
            tags = tags.ifEmpty { null },
        ).mapNotNull { (wireName, count) ->
            LibraryTypeV2.fromWireName(wireName)?.let { it to count }
        }.toMap()
        LibraryPageDataV2(
            items = items,
            nextToken = page.next,
            hasMore = page.hasMore,
            totalCount = (page.totalItems ?: items.size.toLong()).toInt(),
            typeCounts = typeCounts,
        )
    }

    /**
     * Removes the bookmark row and clears the Reader article flag.
     *
     * The two tables cannot be written in one transaction, so a failure of the
     * second write is compensated by undoing the first: a returned failure always
     * means "nothing changed", which is what the reducer's row restore assumes.
     */
    override suspend fun remove(item: LibraryItemV2): Result<Unit> = runCatching {
        val articleId = item.articleId
        if (articleId != null) {
            articleState.setBookmarked(articleId, false)
        }
        try {
            bookmarkRepository.removeBookmark(item.id)
        } catch (error: Throwable) {
            if (articleId != null) {
                runCatching { articleState.setBookmarked(articleId, true) }
            }
            throw error
        }
    }

    /** Undo: re-inserts the stored row, then restores the Reader article flag. */
    override suspend fun restore(bookmark: Bookmark): Result<Unit> = runCatching {
        bookmarkRepository.addBookmark(bookmark)
        val articleId = bookmark.articleIdOrNull()
        if (articleId != null) {
            try {
                articleState.setBookmarked(articleId, true)
            } catch (error: Throwable) {
                // Roll the row back so a failure means "nothing was restored".
                runCatching { bookmarkRepository.removeBookmark(bookmark.id) }
                throw IllegalStateException(
                    "收藏恢复失败：文章收藏状态写入出错（${error.message ?: "未知错误"}）",
                    error,
                )
            }
        }
    }

    override fun openItem(item: LibraryItemV2) = onOpenItem(item)

    override fun copyLink(link: String) {
        if (link.isNotBlank()) onCopyLink(link)
    }

    override fun openLink(link: String) {
        if (link.isNotBlank()) onOpenLink(link)
    }

    private suspend fun List<Bookmark>.toLibraryItems(now: Long): List<LibraryItemV2> = coroutineScope {
        map { bookmark ->
            async {
                val read = bookmark.articleIdOrNull()
                    ?.let { articleId ->
                        runCatching { articleState.isRead(articleId) }.getOrDefault(false)
                    }
                    ?: false
                bookmark.toLibraryItem(now, read)
            }
        }.awaitAll()
    }

    private companion object {
        const val PageSize = 30
    }
}

/** Article id when this quote is a Reader article bookmark; null otherwise. */
internal fun Bookmark.articleIdOrNull(): String? {
    val quote = this as? Bookmark.Quote ?: return null
    return quote.sourceId.takeIf {
        quote.sourceType == "article" || quote.sourceType.endsWith(".Article")
    }?.takeIf { it.isNotBlank() }
}

@OptIn(ExperimentalTime::class)
internal fun Bookmark.toLibraryItem(nowMs: Long, read: Boolean = false): LibraryItemV2 {
    val createdAtLabel = relativeTimeLabelV2(nowMs, createdAt.toEpochMilliseconds())
    val absoluteLabel = absoluteDateTimeLabelV2(createdAt.toEpochMilliseconds())
    val tagNames = tags.map { it.name }
    return when (this) {
        is Bookmark.Quote -> {
            val threadSourceId = sourceType
                .takeIf { it.endsWith(".Topic") }
                ?.substringBeforeLast('.')
                ?.takeIf { it.isNotBlank() }
            val articleId = articleIdOrNull()
            LibraryItemV2(
                bookmark = this,
                type = LibraryTypeV2.Quote,
                title = content.lineSequence().firstOrNull()?.trim().orEmpty()
                    .ifBlank { if (articleId != null) "文章收藏" else "帖子收藏" }
                    .take(80),
                snippet = content.replace('\n', ' ').take(120),
                meta = createdAtLabel,
                absoluteTimeLabel = absoluteLabel,
                tags = tagNames,
                topicSourceId = threadSourceId,
                topicId = sourceId.takeIf { threadSourceId != null },
                articleId = articleId,
                source = SourceIdentityTableV2.accentFor(threadSourceId ?: "feed"),
                read = read,
            )
        }

        is Bookmark.Text -> LibraryItemV2(
            bookmark = this,
            type = LibraryTypeV2.Text,
            title = content.lineSequence().firstOrNull()?.trim().orEmpty()
                .ifBlank { "笔记" }
                .take(80),
            snippet = content.replace('\n', ' ').take(120),
            meta = createdAtLabel,
            absoluteTimeLabel = absoluteLabel,
            tags = tagNames,
            source = ThreadSourceV2.Feed,
        )

        is Bookmark.Link -> LibraryItemV2(
            bookmark = this,
            type = LibraryTypeV2.Link,
            title = title?.takeIf { it.isNotBlank() } ?: url,
            snippet = description.orEmpty().replace('\n', ' ').take(120),
            meta = createdAtLabel,
            absoluteTimeLabel = absoluteLabel,
            tags = tagNames,
            url = url,
            source = ThreadSourceV2.Feed,
        )

        is Bookmark.Image -> LibraryItemV2(
            bookmark = this,
            type = LibraryTypeV2.Image,
            title = "图片收藏",
            snippet = url,
            meta = createdAtLabel,
            absoluteTimeLabel = absoluteLabel,
            tags = tagNames,
            url = url,
            source = ThreadSourceV2.Feed,
        )

        is Bookmark.Media -> LibraryItemV2(
            bookmark = this,
            type = LibraryTypeV2.Media,
            title = "媒体收藏",
            snippet = listOfNotNull(mimeType, duration?.let { "$it 秒" }).joinToString(" · "),
            meta = createdAtLabel,
            absoluteTimeLabel = absoluteLabel,
            tags = tagNames,
            url = url,
            source = ThreadSourceV2.Feed,
        )
    }
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
