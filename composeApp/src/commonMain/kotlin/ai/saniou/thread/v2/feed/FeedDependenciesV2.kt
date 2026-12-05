package ai.saniou.thread.v2.feed

import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/** One failed source in a partial feed read, in presentation form. */
@Immutable
data class FeedSourceFailureV2(
    val sourceId: String,
    val sourceName: String,
    val message: String,
)

/** One loaded feed page in presentation form. */
@Immutable
data class FeedPageDataV2(
    val items: List<FeedItemV2>,
    val loadedSourceIds: Set<String> = emptySet(),
    /** Opaque continuation token per source; absent means that source is exhausted. */
    val tokens: Map<String, PageToken> = emptyMap(),
    val hasMore: Boolean = false,
    val totalItems: Long? = null,
    val totalPages: Long? = null,
    val hiddenByFilter: Int = 0,
    val cached: Boolean = false,
    val staleLabel: String? = null,
    /** Sources that failed while at least one other source produced rows. */
    val failures: List<FeedSourceFailureV2> = emptyList(),
)

/**
 * The narrow port the feed page needs. Wiring adapts repositories/use cases to
 * this interface; previews and tests supply fakes. Nothing here mentions Paging,
 * a connector, or a source type.
 */
interface FeedDependenciesV2 {
    suspend fun sources(): List<FeedSourceV2>

    suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2>

    /**
     * [append] tells the implementation whether this read continues the current
     * session (keep per-source buffers/tokens) or starts a new one (drop them).
     * It cannot be inferred from an empty token map: an exhausted source can still
     * hold buffered rows that the next append must drain.
     */
    suspend fun load(query: FeedQueryV2, append: Boolean): Result<FeedPageDataV2> =
        load(query)

    /** Local-first save; failure rolls the optimistic state back. */
    suspend fun setSaved(itemId: String, saved: Boolean): Result<Unit> = Result.success(Unit)

    /**
     * Item-carrying save. The default keeps fakes written against the id-only
     * overload compiling; production needs the whole row because a local bookmark
     * stores its title as the preview text.
     */
    suspend fun setSaved(item: FeedItemV2, saved: Boolean): Result<Unit> = setSaved(item.id, saved)

    /** Visited/unread bookkeeping; failure is silent because it is not destructive. */
    suspend fun setRead(itemId: String, read: Boolean): Result<Unit> = Result.success(Unit)

    suspend fun setRead(item: FeedItemV2, read: Boolean): Result<Unit> = setRead(item.id, read)

    suspend fun hideNotInterested(item: FeedItemV2): Result<Unit> = Result.success(Unit)

    fun copyToClipboard(text: String) = Unit

    fun share(title: String, link: String) = Unit

    fun openItem(item: FeedItemV2) = Unit
}
