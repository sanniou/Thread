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
    /** True when the rows come from the local cache because the network read failed. */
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

    /**
     * View preferences (row grammar, column width, pinned category tabs).
     *
     * A port without a store returns the defaults and ignores writes, so previews and tests
     * stay session-only instead of pretending to persist.
     */
    suspend fun preferences(): FeedPreferencesV2 = FeedPreferencesV2.Default

    suspend fun savePreferences(preferences: FeedPreferencesV2) = Unit

    /** The reader's own block rules, as the “已隐藏 N 条” manager lists them. */
    suspend fun blockRules(): List<FeedBlockRuleV2> = emptyList()

    /** Returns the rules after the write; failure keeps the sheet open with a message. */
    suspend fun addBlockKeyword(keyword: String): Result<List<FeedBlockRuleV2>> =
        Result.failure(UnsupportedOperationException("该来源未接入屏蔽规则"))

    suspend fun removeBlockRule(id: Long): Result<List<FeedBlockRuleV2>> =
        Result.failure(UnsupportedOperationException("该来源未接入屏蔽规则"))

    /**
     * Bulk dismiss of the source's new/unread tracking set.
     *
     * The set is selected server-side, so an empty topic list is the “everything” request
     * (Discourse `filter=unread`); a source without the connector fails instead of pretending.
     */
    suspend fun dismiss(
        sourceId: String,
        unreadOnly: Boolean,
        categoryId: String? = null,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("该来源未接入清除未读"))
}
