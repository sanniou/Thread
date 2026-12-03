package ai.saniou.thread.v2.feed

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
    val hasMore: Boolean = false,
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

    /** Local-first save; failure rolls the optimistic state back. */
    suspend fun setSaved(itemId: String, saved: Boolean): Result<Unit> = Result.success(Unit)

    /** Visited/unread bookkeeping; failure is silent because it is not destructive. */
    suspend fun setRead(itemId: String, read: Boolean): Result<Unit> = Result.success(Unit)

    suspend fun hideNotInterested(item: FeedItemV2): Result<Unit> = Result.success(Unit)

    fun copyToClipboard(text: String) = Unit

    fun share(title: String, link: String) = Unit

    fun openItem(item: FeedItemV2) = Unit
}
