package ai.saniou.thread.v2.history

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * The type chips the repository can actually filter on.
 *
 * [wireName] is the `History.type` column value; null is the All chip and means
 * "no type predicate". The chip is a real SQL filter, never a filter over the
 * rows that happen to be loaded.
 */
enum class HistoryFilterV2(val label: String, val wireName: String? = null) {
    All("全部"),
    Posts("帖子", "post"),
    Articles("文章", "article"),

    /**
     * The user's own replies. Tieba and NMB expose no server "my replies" tab, so
     * this filter reads the local `MyReply` table the v2 composer writes; the row
     * is a real local record, not a fabricated history entry.
     */
    Replies("发言", "reply"),
    ;

    companion object {
        val concrete: List<HistoryFilterV2> = entries.filter { it != All }
    }
}

/**
 * One rendered history row.
 *
 * [item] is the real domain item (the topic or the article plus its access
 * time), so opening a row routes to a real destination and a removal addresses a
 * real `History` row id ([historyId]) instead of a presentation-only key.
 *
 * [unread] is the stored read flag, not an invention: a topic is unread when its
 * local `lastVisitedAt` marker is missing, an article when its `isRead` is false.
 */
@Immutable
data class HistoryRowV2(
    val item: HistoryItem,
    val title: String,
    val sourceName: String,
    val relativeLabel: String,
    val absoluteLabel: String,
    val unread: Boolean = false,
    val source: ThreadSourceV2 = ThreadSourceV2.Discourse,
) {
    /** Presentation key for list identity and dedupe on append. */
    val id: String get() = item.uniqueId

    /** The `History` row id this row can delete; 0 when it is not a stored row. */
    val historyId: Long get() = item.historyId

    val opensThread: Boolean get() = item is HistoryPost || item is HistoryReply
    val opensArticle: Boolean get() = item is HistoryArticle

    /** True when this row is a local 发言 record rather than a read history row. */
    val isReply: Boolean get() = item is HistoryReply

    /** Floor the row carries, when it has one; never a guessed number. */
    val positionLabel: String?
        get() = when (val value = item) {
            is HistoryPost -> value.position?.toString()
            is HistoryReply -> value.floor?.toString()
            is HistoryArticle -> null
        }

    /** True when this row names a target that can be opened at all. */
    val canOpen: Boolean get() = opensThread || opensArticle
}

/**
 * One page request: [filter] is the repository's SQL filter and [anchor] is the
 * opaque page position (`Start` for the first page, `After(previous.nextToken)`
 * to append). There is no offset to add up.
 */
@Immutable
data class HistoryQueryV2(
    val filter: HistoryFilterV2 = HistoryFilterV2.All,
    val anchor: PageAnchor = PageAnchor.Start,
)

/**
 * One loaded page. [nextToken] is null only when the repository proved there is
 * no further row; [hasMore] is that same proven fact and [totalItems] is the
 * separate count query for the same filter.
 */
@Immutable
data class HistoryPageDataV2(
    val items: List<HistoryRowV2>,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = nextToken != null,
    val totalItems: Int = items.size,
)

enum class HistoryPhaseV2 { Loading, Refreshing, LoadingMore, Ready }

/** Removed row plus its index, so a failed delete can restore it in place. */
@Immutable
data class RemovedHistoryRowV2(val index: Int, val row: HistoryRowV2)

/**
 * The single immutable state of the v2 History surface.
 *
 * Paging is forward-only: [nextToken] is an opaque keyset position
 * (`accessTime DESC, id ASC`) and there is no previous token, because the local
 * keyset cannot walk backwards without a second index. A backward cursor is not
 * faked.
 */
@Immutable
data class HistoryStateV2(
    val items: List<HistoryRowV2> = emptyList(),
    val filter: HistoryFilterV2 = HistoryFilterV2.All,
    val phase: HistoryPhaseV2 = HistoryPhaseV2.Loading,
    /** Opaque keyset position of the next page; null means the walk ended. */
    val nextToken: PageToken? = null,
    /** True only when the repository proved another row exists. */
    val hasMore: Boolean = false,
    /** Row count from the separate count query, not from `items.size`. */
    val totalItems: Int = 0,
    val errorMessage: String? = null,
    /** Informational strip (stale token restart, removal failure, …). */
    val bannerMessage: String? = null,
    /** Append failure with a footer retry; never replaces the loaded rows. */
    val appendError: String? = null,
    /** Row id awaiting the "remove one" confirmation. */
    val pendingRemovalId: String? = null,
    /** True while the 清空历史 confirmation is open. */
    val clearConfirmOpen: Boolean = false,
    val lastRemoved: RemovedHistoryRowV2? = null,
    val selectedId: String? = null,
    /** Row id whose 稍后读 write is in flight. */
    val savingForLaterId: String? = null,
    /** Rows written to 稍后读 during this session, so the action can show its state. */
    val savedForLaterIds: Set<String> = emptySet(),
    /** True when the host bound a real 稍后读 writer; the row action is hidden otherwise. */
    val readLaterAvailable: Boolean = false,
    /** Recently visited forums, most recent first; empty when nothing was visited. */
    val recentChannels: List<HistoryChannelV2> = emptyList(),
    /** True while the Markdown export is being written. */
    val exporting: Boolean = false,
) {
    val isInitialLoading: Boolean
        get() = phase == HistoryPhaseV2.Loading && items.isEmpty()

    val hasActiveFilter: Boolean get() = filter != HistoryFilterV2.All

    fun row(id: String): HistoryRowV2? = items.firstOrNull { it.id == id }

    fun query(anchor: PageAnchor = PageAnchor.Start): HistoryQueryV2 =
        HistoryQueryV2(filter = filter, anchor = anchor)

    fun emptyReason(): ThreadEmptyReasonV2? = when {
        items.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReasonV2.Error
        hasActiveFilter -> ThreadEmptyReasonV2.FilteredEmpty
        else -> ThreadEmptyReasonV2.NoContent
    }
}

/**
 * A recently visited forum.
 *
 * It is the real `ChannelVisit` row (source + channel id + last visit time); the
 * name is whatever the local channel cache holds, falling back to the id.
 */
@Immutable
data class HistoryChannelV2(
    val sourceId: String,
    val channelId: String,
    val name: String,
    val visitedAtMs: Long,
    val source: ThreadSourceV2 = ThreadSourceV2.Discourse,
)

/** History page events; every mutation flows through [HistoryReducerV2]. */
sealed interface HistoryEventV2 {
    data object Refresh : HistoryEventV2
    data object Retry : HistoryEventV2
    data object LoadMore : HistoryEventV2

    data class Loaded(
        val items: List<HistoryRowV2>,
        val nextToken: PageToken? = null,
        val hasMore: Boolean = nextToken != null,
        val append: Boolean = false,
        val totalItems: Int = 0,
    ) : HistoryEventV2

    /**
     * A failed page. [staleToken] means the token no longer describes the query
     * (the repository rejected it); the reducer restarts from the first page with
     * a banner instead of reusing it.
     */
    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
    ) : HistoryEventV2

    data class SelectFilter(val filter: HistoryFilterV2) : HistoryEventV2

    /** Opens one row (the host owns the route grammar). */
    data class RowClicked(val id: String) : HistoryEventV2
    data object ClearSelection : HistoryEventV2

    data class RequestRemove(val id: String) : HistoryEventV2
    data object CancelRemove : HistoryEventV2
    data object ConfirmRemove : HistoryEventV2
    data class Removed(val id: String) : HistoryEventV2
    data class RemoveFailed(val id: String, val message: String? = null) : HistoryEventV2

    data object RequestClear : HistoryEventV2
    data object CancelClear : HistoryEventV2
    data object ConfirmClear : HistoryEventV2
    data object Cleared : HistoryEventV2
    data class ClearFailed(val message: String? = null) : HistoryEventV2

    /** Saves one row's target to 稍后读; the effect performs the write. */
    data class SaveForLater(val id: String) : HistoryEventV2
    data class SavedForLater(val id: String) : HistoryEventV2
    data class SaveForLaterFailed(val id: String, val message: String? = null) : HistoryEventV2

    data object DismissBanner : HistoryEventV2

    /** Exports the loaded rows to Markdown through the host's file service. */
    data object Export : HistoryEventV2
    data class Exported(val message: String) : HistoryEventV2
    data class ExportFailed(val message: String? = null) : HistoryEventV2

    data class ChannelsLoaded(val channels: List<HistoryChannelV2>) : HistoryEventV2

    /** Opens a visited forum (the host owns the route). */
    data class ChannelClicked(val sourceId: String, val channelId: String) : HistoryEventV2
}

/** One-shot side effects executed by [HistoryStoreV2]. */
sealed interface HistoryEffectV2 {
    data class Load(val query: HistoryQueryV2, val append: Boolean) : HistoryEffectV2
    data class OpenRow(val row: HistoryRowV2) : HistoryEffectV2
    data class RemoveRow(val row: HistoryRowV2) : HistoryEffectV2
    data object ClearHistory : HistoryEffectV2
    data class SaveForLater(val row: HistoryRowV2) : HistoryEffectV2
    data class Export(val rows: List<HistoryRowV2>) : HistoryEffectV2
    data class OpenChannel(val channel: HistoryChannelV2) : HistoryEffectV2
    data class Notify(val message: String) : HistoryEffectV2
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class HistoryReductionV2(
    val state: HistoryStateV2,
    val effects: List<HistoryEffectV2> = emptyList(),
)
