package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryItemV2
import ai.saniou.thread.v2.library.LibraryPageDataV2
import ai.saniou.thread.v2.library.LibraryQueryV2
import ai.saniou.thread.v2.library.LibraryTypeV2
import androidx.paging.PagingSource
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production [LibraryDependenciesV2].
 *
 * Reads go straight through [BookmarkRepository.getBookmarks]' PagingSource: each
 * page is an explicit `PagingSource.load` at the query offset, so no Paging 3
 * collector or fake in-memory list is involved. Keyword and tag filters are the
 * repository's own SQL filters; the page-level type filter is presentation-only
 * because the repository has no type parameter.
 */
class DomainLibraryDependenciesV2(
    private val bookmarkRepository: BookmarkRepository,
    private val nowMs: () -> Long = { currentTimeMs() },
    private val onOpenItem: (LibraryItemV2) -> Unit = {},
) : LibraryDependenciesV2 {

    override suspend fun load(query: LibraryQueryV2): Result<LibraryPageDataV2> = runCatching {
        val source = bookmarkRepository.getBookmarks(
            query = query.keyword.ifBlank { null },
            tags = query.tags.ifEmpty { null },
        )
        val params = PagingSource.LoadParams.Refresh(
            key = query.offset,
            loadSize = PageSize,
            placeholdersEnabled = false,
        )
        when (val result = source.load(params)) {
            is PagingSource.LoadResult.Page -> {
                val now = nowMs()
                LibraryPageDataV2(
                    items = result.data.map { it.toLibraryItem(now) },
                    nextOffset = result.nextKey,
                )
            }

            is PagingSource.LoadResult.Error -> throw result.throwable
            is PagingSource.LoadResult.Invalid -> LibraryPageDataV2(emptyList(), nextOffset = null)
        }
    }

    override suspend fun remove(bookmarkId: String): Result<Unit> =
        runCatching { bookmarkRepository.removeBookmark(bookmarkId) }

    override fun openItem(item: LibraryItemV2) = onOpenItem(item)

    private companion object {
        const val PageSize = 30
    }
}

@OptIn(ExperimentalTime::class)
internal fun Bookmark.toLibraryItem(nowMs: Long): LibraryItemV2 {
    val createdAtLabel = relativeTimeLabelV2(nowMs, createdAt.toEpochMilliseconds())
    return when (this) {
        is Bookmark.Quote -> {
            val threadSourceId = sourceType
                .takeIf { it.endsWith(".Topic") }
                ?.substringBeforeLast('.')
                ?.takeIf { it.isNotBlank() }
            val articleId = sourceId.takeIf {
                sourceType == "article" || sourceType.endsWith(".Article")
            }
            LibraryItemV2(
                id = id,
                type = LibraryTypeV2.Quote,
                title = content.lineSequence().firstOrNull()?.trim().orEmpty()
                    .ifBlank { "帖子收藏" }
                    .take(80),
                snippet = content.replace('\n', ' ').take(120),
                meta = createdAtLabel,
                tags = tags.map { it.name },
                topicSourceId = threadSourceId,
                topicId = sourceId.takeIf { threadSourceId != null },
                articleId = articleId,
                source = SourceIdentityTableV2.accentFor(threadSourceId ?: "feed"),
            )
        }

        is Bookmark.Text -> LibraryItemV2(
            id = id,
            type = LibraryTypeV2.Text,
            title = content.lineSequence().firstOrNull()?.trim().orEmpty()
                .ifBlank { "笔记" }
                .take(80),
            snippet = content.replace('\n', ' ').take(120),
            meta = createdAtLabel,
            tags = tags.map { it.name },
            source = ThreadSourceV2.Feed,
        )

        is Bookmark.Link -> LibraryItemV2(
            id = id,
            type = LibraryTypeV2.Link,
            title = title?.takeIf { it.isNotBlank() } ?: url,
            snippet = description.orEmpty().replace('\n', ' ').take(120),
            meta = createdAtLabel,
            tags = tags.map { it.name },
            url = url,
            source = ThreadSourceV2.Feed,
        )

        is Bookmark.Image -> LibraryItemV2(
            id = id,
            type = LibraryTypeV2.Image,
            title = "图片收藏",
            snippet = url,
            meta = createdAtLabel,
            tags = tags.map { it.name },
            url = url,
            source = ThreadSourceV2.Feed,
        )

        is Bookmark.Media -> LibraryItemV2(
            id = id,
            type = LibraryTypeV2.Media,
            title = "媒体收藏",
            snippet = listOfNotNull(mimeType, duration?.let { "$it 秒" }).joinToString(" · "),
            meta = createdAtLabel,
            tags = tags.map { it.name },
            url = url,
            source = ThreadSourceV2.Feed,
        )
    }
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
