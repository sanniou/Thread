package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import ai.saniou.thread.v2.dialect.feedDialectV2
import androidx.compose.runtime.Immutable

/** One feed source as the filter bar sees it. Capabilities are never re-derived in a page. */
@Immutable
data class FeedSourceV2(
    val id: String,
    val name: String,
    val accent: ThreadSourceV2,
    val capabilities: SourceCapabilities = SourceCapabilities.Default,
    val unreadCount: Int? = null,
)

/**
 * One flat feed row.
 *
 * [timeLabel] is pre-formatted by the mapper so the page renders no clocks and
 * tests are deterministic.
 */
@Immutable
data class FeedItemV2(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val channelName: String,
    val title: String,
    val excerpt: String = "",
    val authorName: String = "",
    val replyCount: Long = 0,
    val timeLabel: String = "",
    val unread: Boolean = false,
    val visited: Boolean = false,
    val saved: Boolean = false,
    val tags: List<String> = emptyList(),
    val pinned: Boolean = false,
    val link: String = "",
)

/** The request a page maps to one connector read. */
@Immutable
data class FeedQueryV2(
    val sourceId: String? = null,
    val filter: FeedFilterKindV2 = FeedFilterKindV2.Latest,
    val sort: FeedSortV2 = FeedSortV2.LatestActivity,
    val keyword: String? = null,
    val page: Int = 0,
)

/** Load phases; [Loading] with cached rows is rendered as a top progress line, not a pane swap. */
enum class FeedLoadPhaseV2 { Loading, Refreshing, LoadingMore, Ready }

enum class FeedRowActionV2 {
    Open,
    Save,
    MarkRead,
    MarkUnread,
    NotInterested,
    CopyLink,
    Share,
    Select,
}

/** An optimistically hidden row plus its original index, so undo restores position. */
@Immutable
data class HiddenFeedItemV2(val index: Int, val item: FeedItemV2)

/**
 * The single immutable state of the v2 feed page.
 *
 * Transitions live in [FeedReducerV2]; the page only reads this object and emits
 * [FeedEventV2]. Paging is modelled explicitly instead of through Paging 3 so the
 * empty/error/offline branches are reproducible in plain tests.
 */
@Immutable
data class FeedStateV2(
    val sources: List<FeedSourceV2> = emptyList(),
    val selectedSourceId: String? = null,
    val filter: FeedFilterKindV2 = FeedFilterKindV2.Latest,
    val sort: FeedSortV2 = FeedSortV2.LatestActivity,
    val sortBySource: Map<String, FeedSortV2> = emptyMap(),
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val appliedQuery: String = "",
    val items: List<FeedItemV2> = emptyList(),
    val phase: FeedLoadPhaseV2 = FeedLoadPhaseV2.Loading,
    val page: Int = 0,
    val hasMore: Boolean = true,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val loadMoreError: String? = null,
    val cached: Boolean = false,
    val offline: Boolean = false,
    val staleLabel: String? = null,
    val hiddenByFilter: Int = 0,
    val hiddenItems: List<HiddenFeedItemV2> = emptyList(),
    val newItems: Int = 0,
    val pendingItems: List<FeedItemV2>? = null,
    val selectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val selectionAnchorId: String? = null,
    val menuItemId: String? = null,
) {
    val selectedSource: FeedSourceV2?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    /** One source's dialect when scoped, otherwise the union across all sources. */
    val dialect: ai.saniou.thread.v2.dialect.FeedDialectV2
        get() = selectedSource?.let { feedDialectV2(it.capabilities) } ?: sources.mergeDialects()

    val availableFilters: List<FeedFilterKindV2>
        get() = dialect.filters

    val availableSorts: List<FeedSortV2>
        get() = dialect.sorts

    val supportsSearch: Boolean
        get() = selectedSource?.capabilities?.supportsSearch
            ?: sources.any { it.capabilities.supportsSearch }

    val activeFilterCount: Int
        get() = (if (selectedSourceId != null) 1 else 0) +
            (if (filter != FeedFilterKindV2.Latest) 1 else 0) +
            (if (appliedQuery.isNotBlank()) 1 else 0)

    val hasActiveFilters: Boolean
        get() = selectedSourceId != null ||
            filter != FeedFilterKindV2.Latest ||
            appliedQuery.isNotBlank() ||
            sort != FeedSortV2.LatestActivity

    val isInitialLoading: Boolean
        get() = phase == FeedLoadPhaseV2.Loading && items.isEmpty()

    /** C16 reason for the current empty pane; null when rows exist or the pane is still loading. */
    fun emptyReason(offline: Boolean = false): ThreadEmptyReasonV2? = when {
        items.isNotEmpty() -> null
        isInitialLoading -> null
        errorMessage != null -> ThreadEmptyReasonV2.Error
        offline || cached -> ThreadEmptyReasonV2.Offline
        hasActiveFilters || hiddenByFilter > 0 -> ThreadEmptyReasonV2.FilteredEmpty
        else -> ThreadEmptyReasonV2.NoContent
    }

    fun item(id: String): FeedItemV2? = items.firstOrNull { it.id == id }

    fun query(page: Int): FeedQueryV2 = FeedQueryV2(
        sourceId = selectedSourceId,
        filter = filter,
        sort = sort,
        keyword = appliedQuery.ifBlank { null },
        page = page,
    )
}

private fun List<FeedSourceV2>.mergeDialects(): ai.saniou.thread.v2.dialect.FeedDialectV2 {
    if (isEmpty()) return ai.saniou.thread.v2.dialect.FeedDialectV2.Minimal
    val dialects = map { feedDialectV2(it.capabilities) }
    return ai.saniou.thread.v2.dialect.FeedDialectV2(
        filters = FeedFilterKindV2.entries.filter { filter -> dialects.any { it.supports(filter) } },
        sorts = FeedSortV2.entries.filter { sort -> dialects.any { it.supports(sort) } },
        supportsNotInterested = dialects.any { it.supportsNotInterested },
    )
}

/** Page events. Every mutation flows through [FeedReducerV2]. */
sealed interface FeedEventV2 {
    data class SourcesLoaded(val sources: List<FeedSourceV2>) : FeedEventV2

    data class SelectSource(val sourceId: String?) : FeedEventV2
    data class SelectFilter(val filter: FeedFilterKindV2) : FeedEventV2
    data class SelectSort(val sort: FeedSortV2) : FeedEventV2

    data object ToggleSearch : FeedEventV2
    data class SearchQueryChanged(val query: String) : FeedEventV2
    data object SearchSubmitted : FeedEventV2
    data object SearchDismissed : FeedEventV2

    data object Refresh : FeedEventV2
    data object LoadMore : FeedEventV2
    data object Retry : FeedEventV2

    data class Loaded(
        val page: Int,
        val items: List<FeedItemV2>,
        val loadedSourceIds: Set<String> = emptySet(),
        val hasMore: Boolean = false,
        val hiddenByFilter: Int = 0,
        val cached: Boolean = false,
        val staleLabel: String? = null,
    ) : FeedEventV2

    data class LoadFailed(
        val message: String,
        val page: Int = 0,
        val offline: Boolean = false,
    ) : FeedEventV2

    data class ItemClicked(
        val id: String,
        val additive: Boolean = false,
        val range: Boolean = false,
    ) : FeedEventV2

    data class ItemLongPressed(val id: String) : FeedEventV2
    data object DismissMenu : FeedEventV2

    data class ToggleSaved(val id: String) : FeedEventV2
    data class SaveFailed(val id: String, val message: String? = null) : FeedEventV2

    data class ToggleRead(val id: String) : FeedEventV2
    data object MarkAllRead : FeedEventV2

    data class NotInterested(val id: String) : FeedEventV2
    data class NotInterestedFailed(val id: String, val message: String? = null) : FeedEventV2
    data class UndoNotInterested(val id: String) : FeedEventV2

    data class CopyLink(val id: String) : FeedEventV2
    data class Share(val id: String) : FeedEventV2

    data object ToggleSelectionMode : FeedEventV2
    data object SelectAll : FeedEventV2
    data object ClearSelection : FeedEventV2
    data class ToggleSelected(val id: String) : FeedEventV2

    data object ClearFilters : FeedEventV2
    data object DismissBanner : FeedEventV2
    data object MergeNewItems : FeedEventV2
}

/** One-shot side effects executed by [FeedStoreV2]; the reducer itself stays pure. */
sealed interface FeedEffectV2 {
    data class Load(val query: FeedQueryV2, val append: Boolean) : FeedEffectV2
    data class OpenItem(val item: FeedItemV2) : FeedEffectV2
    data class PersistSaved(val item: FeedItemV2, val saved: Boolean) : FeedEffectV2
    data class PersistRead(val item: FeedItemV2, val read: Boolean) : FeedEffectV2
    data class PersistNotInterested(val item: FeedItemV2) : FeedEffectV2
    data class CopyToClipboard(val text: String) : FeedEffectV2
    data class ShareItem(val title: String, val link: String) : FeedEffectV2
    data class Notify(val message: String, val undoItemId: String? = null) : FeedEffectV2
    data object ScrollToTop : FeedEffectV2
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class FeedReductionV2(
    val state: FeedStateV2,
    val effects: List<FeedEffectV2> = emptyList(),
)
