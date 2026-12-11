package ai.saniou.thread.feature.history

import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.domain.model.source.SourceType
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
enum class HistoryFilter(val label: String, val wireName: String? = null) {
    All("全部"),
    Posts("帖子", "post"),
    Articles("文章", "article"),

    /**
     * The user's own replies. Tieba and NMB expose no server "my replies" tab, so
     * this filter reads the local `MyReply` table the composer writes; the row
     * is a real local record, not a fabricated history entry.
     */
    Replies("发言", "reply"),
    ;

    companion object {
        val concrete: List<HistoryFilter> = entries.filter { it != All }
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
data class HistoryRow(
    val item: HistoryItem,
    val title: String,
    val sourceName: String,
    val relativeLabel: String,
    val absoluteLabel: String,
    val unread: Boolean = false,
    val source: ThreadSource = ThreadSource.Discourse,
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
            is HistoryPost -> value.position?.takeIf { it > 0 }?.toString()
            is HistoryReply -> value.floor?.takeIf { it > 0 }?.toString()
            is HistoryArticle -> null
        }

    /** `No.<id>` for a source that names posts without floors (NMB). */
    val postLabel: String?
        get() = (item as? HistoryReply)
            ?.takeIf { it.sourceId == SourceType.NMB.value }
            ?.postId
            ?.takeIf { it.isNotBlank() }
            ?.let { "No.$it" }

    /** True when this row names a target that can be opened at all. */
    val canOpen: Boolean get() = opensThread || opensArticle
}

/**
 * One page request: [filter] is the repository's SQL filter and [anchor] is the
 * opaque page position (`Start` for the first page, `After(previous.nextToken)`
 * to append). There is no offset to add up.
 */
@Immutable
data class HistoryQuery(
    val filter: HistoryFilter = HistoryFilter.All,
    val anchor: PageAnchor = PageAnchor.Start,
)

/**
 * One loaded page. [nextToken] is null only when the repository proved there is
 * no further row; [hasMore] is that same proven fact and [totalItems] is the
 * separate count query for the same filter.
 */
@Immutable
data class HistoryPageData(
    val items: List<HistoryRow>,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = nextToken != null,
    val totalItems: Int = items.size,
)

enum class HistoryPhase { Loading, Refreshing, LoadingMore, Ready }

/** Removed row plus its index, so a failed delete can restore it in place. */
@Immutable
data class RemovedHistoryRow(val index: Int, val row: HistoryRow)

/**
 * The single immutable state of the History surface.
 *
 * Paging is forward-only: [nextToken] is an opaque keyset position
 * (`accessTime DESC, id ASC`) and there is no previous token, because the local
 * keyset cannot walk backwards without a second index. A backward cursor is not
 * faked.
 */
@Immutable
data class HistoryState(
    val items: List<HistoryRow> = emptyList(),
    val filter: HistoryFilter = HistoryFilter.All,
    val phase: HistoryPhase = HistoryPhase.Loading,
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
    val lastRemoved: RemovedHistoryRow? = null,
    val selectedId: String? = null,
    /** Row id whose 稍后读 write is in flight. */
    val savingForLaterId: String? = null,
    /** Rows written to 稍后读 during this session, so the action can show its state. */
    val savedForLaterIds: Set<String> = emptySet(),
    /** True when the host bound a real 稍后读 writer; the row action is hidden otherwise. */
    val readLaterAvailable: Boolean = false,
    /** Recently visited forums, most recent first; empty when nothing was visited. */
    val recentChannels: List<HistoryChannel> = emptyList(),
    /** True while the Markdown export is being written. */
    val exporting: Boolean = false,
) {
    val isInitialLoading: Boolean
        get() = phase == HistoryPhase.Loading && items.isEmpty()

    val hasActiveFilter: Boolean get() = filter != HistoryFilter.All

    fun row(id: String): HistoryRow? = items.firstOrNull { it.id == id }

    fun query(anchor: PageAnchor = PageAnchor.Start): HistoryQuery =
        HistoryQuery(filter = filter, anchor = anchor)

    fun emptyReason(): ThreadEmptyReason? = when {
        items.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReason.Error
        hasActiveFilter -> ThreadEmptyReason.FilteredEmpty
        else -> ThreadEmptyReason.NoContent
    }
}

/**
 * A recently visited forum.
 *
 * It is the real `ChannelVisit` row (source + channel id + last visit time); the
 * name is whatever the local channel cache holds, falling back to the id.
 */
@Immutable
data class HistoryChannel(
    val sourceId: String,
    val channelId: String,
    val name: String,
    val visitedAtMs: Long,
    val source: ThreadSource = ThreadSource.Discourse,
)

/** History page events; every mutation flows through [HistoryReducer]. */
sealed interface HistoryEvent {
    data object Refresh : HistoryEvent
    data object Retry : HistoryEvent
    data object LoadMore : HistoryEvent

    data class Loaded(
        val items: List<HistoryRow>,
        val nextToken: PageToken? = null,
        val hasMore: Boolean = nextToken != null,
        val append: Boolean = false,
        val totalItems: Int = 0,
    ) : HistoryEvent

    /**
     * A failed page. [staleToken] means the token no longer describes the query
     * (the repository rejected it); the reducer restarts from the first page with
     * a banner instead of reusing it.
     */
    data class LoadFailed(
        val message: String,
        val append: Boolean = false,
        val staleToken: Boolean = false,
    ) : HistoryEvent

    data class SelectFilter(val filter: HistoryFilter) : HistoryEvent

    /** Opens one row (the host owns the route grammar). */
    data class RowClicked(val id: String) : HistoryEvent
    data object ClearSelection : HistoryEvent

    data class RequestRemove(val id: String) : HistoryEvent
    data object CancelRemove : HistoryEvent
    data object ConfirmRemove : HistoryEvent
    data class Removed(val id: String) : HistoryEvent
    data class RemoveFailed(val id: String, val message: String? = null) : HistoryEvent

    data object RequestClear : HistoryEvent
    data object CancelClear : HistoryEvent
    data object ConfirmClear : HistoryEvent
    data object Cleared : HistoryEvent
    data class ClearFailed(val message: String? = null) : HistoryEvent

    /** Saves one row's target to 稍后读; the effect performs the write. */
    data class SaveForLater(val id: String) : HistoryEvent
    data class SavedForLater(val id: String) : HistoryEvent
    data class SaveForLaterFailed(val id: String, val message: String? = null) : HistoryEvent

    data object DismissBanner : HistoryEvent

    /** Exports the loaded rows to Markdown through the host's file service. */
    data object Export : HistoryEvent
    data class Exported(val message: String) : HistoryEvent
    data class ExportFailed(val message: String? = null) : HistoryEvent

    data class ChannelsLoaded(val channels: List<HistoryChannel>) : HistoryEvent

    /** Opens a visited forum (the host owns the route). */
    data class ChannelClicked(val sourceId: String, val channelId: String) : HistoryEvent
}

/** One-shot side effects executed by [HistoryStore]. */
sealed interface HistoryEffect {
    data class Load(val query: HistoryQuery, val append: Boolean) : HistoryEffect
    data class OpenRow(val row: HistoryRow) : HistoryEffect
    data class RemoveRow(val row: HistoryRow) : HistoryEffect
    data object ClearHistory : HistoryEffect
    data class SaveForLater(val row: HistoryRow) : HistoryEffect
    data class Export(val rows: List<HistoryRow>) : HistoryEffect
    data class OpenChannel(val channel: HistoryChannel) : HistoryEffect
    data class Notify(val message: String) : HistoryEffect
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class HistoryReduction(
    val state: HistoryState,
    val effects: List<HistoryEffect> = emptyList(),
)
