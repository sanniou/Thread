package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.repository.BookmarkCommentTarget
import ai.saniou.thread.domain.repository.BookmarkQueryRepository
import ai.saniou.thread.domain.repository.SubscriptionRepository
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.absoluteDateTimeLabel
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.library.BulkRemoveResult
import ai.saniou.thread.feature.library.LibraryDependencies
import ai.saniou.thread.feature.library.LibraryItem
import ai.saniou.thread.feature.library.LibraryPageData
import ai.saniou.thread.feature.library.LibraryQuery
import ai.saniou.thread.feature.library.LibraryType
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
interface LibraryArticleState {
    suspend fun isRead(articleId: String): Boolean
    suspend fun setBookmarked(articleId: String, bookmarked: Boolean)

    companion object {
        val None: LibraryArticleState = object : LibraryArticleState {
            override suspend fun isRead(articleId: String): Boolean = false
            override suspend fun setBookmarked(articleId: String, bookmarked: Boolean) = Unit
        }
    }
}

/** Production [LibraryArticleState] over [ReaderRepository]. */
class ReaderArticleState(
    private val readerRepository: ReaderRepository,
) : LibraryArticleState {
    override suspend fun isRead(articleId: String): Boolean =
        runCatching { readerRepository.getArticle(articleId)?.isRead }.getOrNull() == true

    override suspend fun setBookmarked(articleId: String, bookmarked: Boolean) {
        readerRepository.markArticleAsBookmarked(articleId, bookmarked)
    }
}

/**
 * Production [LibraryDependencies].
 *
 * - A page is one keyset read from the repository: the [LibraryQuery.anchor]
 *   is the previous page's opaque token (`(createdAt, id)` position), the type
 *   chip is a real SQL predicate, keyword and tag keep the repository's own
 *   rules, and the total plus the per-type counts come from the same queries.
 * - Reader article rows join the article's read flag through
 *   [LibraryArticleState]; a failing article read degrades to "unread" instead
 *   of failing the whole page.
 * - Removing an article bookmark clears the Reader bookmark flag as well, and
 *   undo restores both the stored row (original timestamp and tags) and the flag.
 */
class DomainLibraryDependencies(
    private val bookmarkRepository: BookmarkRepository,
    private val bookmarkQuery: BookmarkQueryRepository,
    private val articleState: LibraryArticleState = LibraryArticleState.None,
    private val nowMs: () -> Long = { currentTimeMs() },
    private val onOpenItem: (LibraryItem) -> Unit = {},
    /**
     * NMB's cloud subscription set. Optional: a graph without it simply has no
     * sync affordance, and the Library says nothing about a cloud it cannot reach.
     */
    private val subscriptionRepository: SubscriptionRepository? = null,
    private val onCopyLink: (String) -> Unit = {},
    private val onOpenLink: (String) -> Unit = {},
) : LibraryDependencies {

    override suspend fun load(query: LibraryQuery): Result<LibraryPageData> = runCatching {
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
            LibraryType.fromWireName(wireName)?.let { it to count }
        }.toMap()
        LibraryPageData(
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
    override suspend fun remove(item: LibraryItem): Result<Unit> = runCatching {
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

    /**
     * Bulk delete: one write per row, and the ids that survived are reported.
     *
     * A partial failure is not rolled back as a whole: the rows that really were
     * removed stay removed, and the reducer restores only the failed ones.
     */
    override suspend fun removeMany(items: List<LibraryItem>): Result<BulkRemoveResult> {
        val failed = mutableListOf<String>()
        items.forEach { item ->
            remove(item).onFailure { failed += item.id }
        }
        return Result.success(BulkRemoveResult(failedIds = failed))
    }

    override suspend fun restoreMany(bookmarks: List<Bookmark>): Result<Unit> = runCatching {
        bookmarks.forEach { restore(it).getOrThrow() }
    }

    override suspend fun saveMeta(
        item: LibraryItem,
        name: String?,
        reminderAtMs: Long?,
    ): Result<Unit> = bookmarkRepository.updateBookmarkMeta(
        id = item.id,
        name = name,
        reminderAt = reminderAtMs,
    )

    override suspend fun dueReminderCount(): Int =
        runCatching { bookmarkQuery.countDueReminders(nowMs()) }.getOrDefault(0)

    override suspend fun clearDueReminders(): Result<Unit> =
        bookmarkRepository.clearDueReminders(nowMs())

    override val syncAvailable: Boolean get() = subscriptionRepository != null

    override suspend fun syncKey(): String? =
        subscriptionRepository?.getActiveSubscriptionKey()?.takeIf { it.isNotBlank() }

    /**
     * Pushes local-only subscriptions and reports what really happened.
     *
     * `syncLocalSubscriptions` marks a row synced only when the server accepted it,
     * so the honest report is "how many are still local-only afterwards", not
     * "how many we tried".
     */
    override suspend fun syncPush(): Result<String> {
        val repository = subscriptionRepository
            ?: return Result.failure(UnsupportedOperationException("当前来源没有云端订阅"))
        val key = repository.getActiveSubscriptionKey()?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("尚未设置订阅 ID"))
        val before = repository.localSubscriptionCount(key)
        if (before == 0) return Result.success("没有需要推送的本地订阅")
        repository.syncLocalSubscriptions(key)
        val remaining = repository.localSubscriptionCount(key)
        val pushed = before - remaining
        return Result.success(
            if (remaining == 0) {
                "已推送 $pushed 条本地订阅到云端（订阅 ID $key）"
            } else {
                "已推送 $pushed 条，服务器仍拒绝 $remaining 条本地订阅（订阅 ID $key）"
            },
        )
    }

    /**
     * Pulls the cloud set. The pull is a union: it only inserts rows that are not
     * local yet, and never deletes a local-only subscription — a destructive sync
     * nobody asked for is worse than a stale one.
     */
    override suspend fun syncPull(): Result<String> {
        val repository = subscriptionRepository
            ?: return Result.failure(UnsupportedOperationException("当前来源没有云端订阅"))
        val key = repository.getActiveSubscriptionKey()?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("尚未设置订阅 ID"))
        return repository.pullRemoteSubscriptions(key).map { added ->
            "已从云端补充 $added 条订阅（订阅 ID $key，不会删除本机订阅）"
        }
    }

    override fun openItem(item: LibraryItem) = onOpenItem(item)

    override fun copyLink(link: String) {
        if (link.isNotBlank()) onCopyLink(link)
    }

    override fun openLink(link: String) {
        if (link.isNotBlank()) onOpenLink(link)
    }

    private suspend fun List<Bookmark>.toLibraryItems(now: Long): List<LibraryItem> = coroutineScope {
        map { bookmark ->
            async {
                val read = bookmark.articleIdOrNull()
                    ?.let { articleId ->
                        runCatching { articleState.isRead(articleId) }.getOrDefault(false)
                    }
                    ?: false
                bookmark.toLibraryItem(now, read, resolveCommentTarget(bookmark))
            }
        }.awaitAll()
    }

    /**
     * Parent topic of a floor bookmark.
     *
     * The stored row knows it for anything saved after the column existed. A row
     * saved before that names only its post, so the cached `Comment` row is asked
     * for the topic; when the comment is not cached either, the row keeps its
     * "cannot open" state instead of opening a guessed thread id.
     */
    private suspend fun resolveCommentTarget(bookmark: Bookmark): BookmarkCommentTarget? {
        val quote = bookmark as? Bookmark.Quote ?: return null
        if (!quote.sourceType.endsWith(".Comment")) return null
        val storedTopic = quote.topicId?.takeIf { it.isNotBlank() }
        if (storedTopic != null) {
            return BookmarkCommentTarget(topicId = storedTopic, floor = quote.floor)
        }
        val sourceId = quote.sourceType.substringBeforeLast('.')
        return runCatching {
            bookmarkQuery.resolveCommentTarget(sourceId, quote.sourceId)
        }.getOrNull()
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
internal fun Bookmark.toLibraryItem(
    nowMs: Long,
    read: Boolean = false,
    commentTarget: BookmarkCommentTarget? = null,
): LibraryItem {
    val createdAtLabel = relativeTimeLabel(nowMs, createdAt.toEpochMilliseconds())
    val absoluteLabel = absoluteDateTimeLabel(createdAt.toEpochMilliseconds())
    val tagNames = tags.map { it.name }
    return when (this) {
        is Bookmark.Quote -> {
            // A topic bookmark names its thread directly; a floor bookmark names a
            // post and needs the parent topic (stored, or resolved from the cache).
            val isFloor = sourceType.endsWith(".Comment")
            val threadSourceId = sourceType
                .substringBeforeLast('.')
                .takeIf { it.isNotBlank() && (sourceType.endsWith(".Topic") || isFloor) }
            val topicId = when {
                !isFloor -> sourceId.takeIf { threadSourceId != null }
                // The row's own column wins; the cache lookup is only a fallback for
                // bookmarks written before the writer stored the parent topic.
                else -> this.topicId?.takeIf { it.isNotBlank() } ?: commentTarget?.topicId
            }
            val articleId = articleIdOrNull()
            val resolvedPostId = postId ?: sourceId.takeIf { isFloor }
            LibraryItem(
                bookmark = this,
                type = LibraryType.Quote,
                title = content.lineSequence().firstOrNull()?.trim().orEmpty()
                    .ifBlank { if (articleId != null) "文章收藏" else "帖子收藏" }
                    .take(80),
                snippet = content.replace('\n', ' ').take(120),
                meta = createdAtLabel,
                absoluteTimeLabel = absoluteLabel,
                tags = tagNames,
                topicSourceId = threadSourceId,
                topicId = topicId,
                articleId = articleId,
                source = SourceIdentityTable.accentFor(threadSourceId ?: "feed"),
                read = read,
                postId = resolvedPostId,
                floor = floor ?: commentTarget?.floor,
                // NMB has no ordinal floor: the saved post id is the reference and is
                // shown as `No.<id>` instead of a fabricated `#0 楼`.
                postLabel = resolvedPostId
                    ?.takeIf { isFloor && threadSourceId == SourceType.NMB.value }
                    ?.let { "No.$it" },
                name = name,
                reminderDue = reminderAt?.toEpochMilliseconds()?.let { it <= nowMs } == true,
            )
        }

        is Bookmark.Text -> LibraryItem(
            bookmark = this,
            type = LibraryType.Text,
            title = content.lineSequence().firstOrNull()?.trim().orEmpty()
                .ifBlank { "笔记" }
                .take(80),
            snippet = content.replace('\n', ' ').take(120),
            meta = createdAtLabel,
            absoluteTimeLabel = absoluteLabel,
            tags = tagNames,
            source = ThreadSource.Feed,
        )

        is Bookmark.Link -> LibraryItem(
            bookmark = this,
            type = LibraryType.Link,
            title = title?.takeIf { it.isNotBlank() } ?: url,
            snippet = description.orEmpty().replace('\n', ' ').take(120),
            meta = createdAtLabel,
            absoluteTimeLabel = absoluteLabel,
            tags = tagNames,
            url = url,
            source = ThreadSource.Feed,
        )

        is Bookmark.Image -> LibraryItem(
            bookmark = this,
            type = LibraryType.Image,
            title = "图片收藏",
            snippet = url,
            meta = createdAtLabel,
            absoluteTimeLabel = absoluteLabel,
            tags = tagNames,
            url = url,
            source = ThreadSource.Feed,
        )

        is Bookmark.Media -> LibraryItem(
            bookmark = this,
            type = LibraryType.Media,
            title = "媒体收藏",
            snippet = listOfNotNull(mimeType, duration?.let { "$it 秒" }).joinToString(" · "),
            meta = createdAtLabel,
            absoluteTimeLabel = absoluteLabel,
            tags = tagNames,
            url = url,
            source = ThreadSource.Feed,
        )
    }
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
