package ai.saniou.thread.v2.feed

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2
import ai.saniou.thread.v2.dialect.feedDialectV2
import ai.saniou.thread.v2.dialect.toDomainFeedFilter
import androidx.compose.runtime.Immutable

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
    /**
     * The host can open a row's board ([FeedDependenciesV2.supportsChannelNavigation]).
     *
     * A row only renders the clickable 版面 chip while this is true; otherwise the channel
     * name stays the plain meta text it has always been.
     */
    val supportsChannelNavigation: Boolean = false,
    val selectedSourceId: String? = null,
    val filter: FeedFilterKindV2 = FeedFilterKindV2.Latest,
    val sort: FeedSortV2 = FeedSortV2.LatestActivity,
    val sortBySource: Map<String, FeedSortV2> = emptyMap(),
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val appliedQuery: String = "",
    val items: List<FeedItemV2> = emptyList(),
    val phase: FeedLoadPhaseV2 = FeedLoadPhaseV2.Loading,
    val sourceTokens: Map<String, PageToken> = emptyMap(),
    val hasMore: Boolean = true,
    val totalItems: Long? = null,
    val totalPages: Long? = null,
    val errorMessage: String? = null,
    val bannerMessage: String? = null,
    val loadMoreError: String? = null,
    /** Per-source failures of the last full read; rows from healthy sources stay visible. */
    val sourceFailures: List<FeedSourceFailureV2> = emptyList(),
    val failuresDismissed: Boolean = false,
    val retryingSourceIds: Set<String> = emptySet(),
    val retryError: String? = null,
    val cached: Boolean = false,
    val offline: Boolean = false,
    val staleLabel: String? = null,
    val hiddenByFilter: Int = 0,
    val hiddenItems: List<HiddenFeedItemV2> = emptyList(),
    /**
     * Rows the optimistic bulk “mark all read” flipped and whose write has not answered yet.
     *
     * A bulk write can fail as a whole (no store) or per row; without this set the failure
     * branch could not tell which rows to put back, and would have to guess.
     */
    val pendingReadIds: Set<String> = emptySet(),
    val newItems: Int = 0,
    val pendingItems: List<FeedItemV2>? = null,
    /** `top` period (`daily`/`weekly`/`monthly`/`quarterly`/`yearly`/`all`); null keeps the site default. */
    val period: String? = null,
    /** Tag filter; forwarded only when the source declares tag support. */
    val tags: List<String> = emptyList(),
    /** Require every selected tag instead of any tag (`match_all_tags`). */
    val matchAllTags: Boolean = false,
    /** New-topic subset; only sent for the `new` read of a source that declares it. */
    val subset: FeedSubsetV2? = null,
    /** Category scope (numeric id); forwarded only when the source declares category support. */
    val categoryId: String? = null,
    /** Category slug used by path-based category feeds. */
    val categorySlug: String? = null,
    /** Active trend scope (推荐/关注/热议); null means the ordinary feed connector read. */
    val trendTabId: String? = null,
    /** Persisted view preferences, applied by the page (row grammar + column width). */
    val preferences: FeedPreferencesV2 = FeedPreferencesV2.Default,
    val selectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val selectionAnchorId: String? = null,
    val menuItemId: String? = null,
    /** Open sheet, one at a time; the page renders exactly the named one. */
    val sheet: FeedSheetV2? = null,
    /** Block rules as last read by the “hidden by filter” manager. */
    val blockRules: List<FeedBlockRuleV2> = emptyList(),
    /** Set while a dismiss request is running, so the confirm button cannot double-fire. */
    val dismissing: Boolean = false,
    /**
     * Roving keyboard cursor for J/K. Page state, not Compose focus: it survives
     * recomposition and a reload, and the reducer can assert where Enter lands.
     */
    val focusedId: String? = null,
    /**
     * Monotonic counter bumped when merged rows replace the list and the reader
     * should return to the top. A counter (not a Boolean) lets the list observe
     * two consecutive merges without a reset round-trip.
     */
    val scrollToTopSignal: Long = 0,
) {
    val selectedSource: FeedSourceV2?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    /** One source's dialect when scoped, otherwise the intersection across all sources. */
    val dialect: ai.saniou.thread.v2.dialect.FeedDialectV2
        get() = selectedSource?.let { feedDialectV2(it.capabilities) } ?: sources.mergeDialects()

    /** The active trend tab when the source declares it; a stale id never scopes a read. */
    val trendTab: FeedTrendTabV2?
        get() = trendTabId?.let { id -> selectedSource?.trendTabs?.firstOrNull { it.id == id } }

    /** A trend scope replaces the filter/sort bar: its rows come from the source's own list. */
    val isTrendScope: Boolean get() = trendTab != null

    val trendTabs: List<FeedTrendTabV2>
        get() = selectedSource?.trendTabs.orEmpty()

    val availableFilters: List<FeedFilterKindV2>
        get() = if (isTrendScope) emptyList() else dialect.filters

    val availableSorts: List<FeedSortV2>
        get() = if (isTrendScope) emptyList() else dialect.sorts

    /** The `new` read can be narrowed to topics or replies (Discourse `subset`). */
    val supportsSubset: Boolean
        get() = !isTrendScope &&
            filter == FeedFilterKindV2.New &&
            (selectedSource?.capabilities?.feed?.supportsSubset
                ?: sources.all { it.capabilities.feed.supportsSubset })

    /** `top` reads carry a period; only sources that declare it get the control. */
    val supportsPeriod: Boolean
        get() = !isTrendScope &&
            filter == FeedFilterKindV2.Top &&
            (selectedSource?.capabilities?.feed?.supportsPeriod
                ?: sources.all { it.capabilities.feed.supportsPeriod })

    /** Tag axes exist only where the scoped source forwards tags. */
    val supportsTags: Boolean
        get() = !isTrendScope && (selectedSource?.capabilities?.feed?.supportsTags
            ?: sources.all { it.capabilities.feed.supportsTags })

    /** Category tabs come from the scoped source's catalog; an aggregate read has none. */
    val categoryOptions: List<FeedCategoryOptionV2>
        get() = selectedSource?.categories.orEmpty()

    val pinnedCategories: List<FeedCategoryOptionV2>
        get() {
            val sourceId = selectedSourceId ?: return emptyList()
            val pins = preferences.pinnedCategoryIds[sourceId].orEmpty()
            if (pins.isEmpty()) return emptyList()
            return pins.mapNotNull { id -> categoryOptions.firstOrNull { it.id == id } }
        }

    /** Tags already present in the loaded rows, offered as shortcuts in the tag sheet. */
    val tagOptions: List<String>
        get() = items.flatMap { it.tags }.distinct().filter { it !in tags }.take(24)

    val supportsDismiss: Boolean
        get() = selectedSource?.supportsDismiss == true && !isTrendScope

    val failedSourceNames: String
        get() = sourceFailures.joinToString("、") { it.sourceName }

    /** True when the last read left at least one source failed and the user has not dismissed it. */
    val showsSourceFailures: Boolean
        get() = sourceFailures.isNotEmpty() && !failuresDismissed

    /**
     * Filters some source offers but the current aggregate request cannot run.
     * Empty for a single source: its chips are simply the ones it declares.
     */
    val restrictedFilters: List<FeedFilterKindV2>
        get() {
            if (sources.size < 2 || isTrendScope) return emptyList()
            val offered = sources.flatMap { feedDialectV2(it.capabilities).filters }.toSet()
            return FeedFilterKindV2.entries.filter { it in offered && it !in availableFilters }
        }

    /** Explains why an aggregate filter bar is narrower than the union of its sources. */
    val filterRestrictionNote: String?
        get() {
            val restricted = restrictedFilters
            if (restricted.isEmpty()) return null
            return "部分来源不支持：" + restricted.joinToString("、") { it.label }
        }

    val supportsSearch: Boolean
        get() = selectedSource?.capabilities?.supportsSearch
            ?: sources.any { it.capabilities.supportsSearch }

    val activeFilterCount: Int
        get() = (if (selectedSourceId != null) 1 else 0) +
            (if (!isTrendScope && filter != FeedFilterKindV2.Latest) 1 else 0) +
            (if (appliedQuery.isNotBlank()) 1 else 0) +
            (if (period != null) 1 else 0) +
            (if (tags.isNotEmpty()) 1 else 0) +
            (if (categoryId != null) 1 else 0) +
            (if (trendTabId != null) 1 else 0)

    val hasActiveFilters: Boolean
        get() = selectedSourceId != null ||
            filter != FeedFilterKindV2.Latest ||
            appliedQuery.isNotBlank() ||
            sort != FeedSortV2.LatestActivity ||
            period != null ||
            tags.isNotEmpty() ||
            categoryId != null ||
            trendTabId != null

    val isInitialLoading: Boolean
        get() = phase == FeedLoadPhaseV2.Loading && items.isEmpty()

    /** Chip of the trend scope when one is active, so the page can label the stream. */
    val trendLabel: String?
        get() = trendTab?.label

    /** True when the pinned strip has anything to show beyond “全部”. */
    val showsCategoryTabs: Boolean
        get() = categoryOptions.isNotEmpty()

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

    /**
     * Hide-row capability belongs to the row's own source, not to the aggregate
     * scope: one source without personalization must not take the action away
     * from rows that support it.
     */
    fun supportsNotInterested(item: FeedItemV2): Boolean =
        sources.firstOrNull { it.id == item.sourceId }
            ?.let { feedDialectV2(it.capabilities).supportsNotInterested }
            ?: dialect.supportsNotInterested

    /**
     * The request the current state describes. Every axis the state holds is carried through:
     * `period`/`tags`/`categoryId` were previously dropped here, so the connector never saw
     * them even though `FeedRequest` supports all three.
     */
    fun query(tokens: Map<String, PageToken> = sourceTokens): FeedQueryV2 = FeedQueryV2(
        sourceId = selectedSourceId,
        filter = filter,
        sort = sort,
        keyword = appliedQuery.ifBlank { null },
        tokens = tokens,
        period = period,
        tags = tags,
        matchAllTags = matchAllTags && tags.isNotEmpty(),
        subset = subset.takeIf { filter == FeedFilterKindV2.New },
        categoryId = categoryId,
        categorySlug = categorySlug,
        trendTabId = trendTab?.id,
    )

    /** Domain filter of the current chip; the connector path is derived from it. */
    val domainFilter: FeedFilter
        get() = filter.toDomainFeedFilter() ?: FeedFilter.LATEST

    /** Pinned column width for the page's grid; the page measures the width. */
    val columnWidthDp: Int
        get() = preferences.columnWidthDp
}

/** Sheets the feed owns; at most one is open, and the page renders exactly that one. */
sealed interface FeedSheetV2 {
    data object Tags : FeedSheetV2
    data object Categories : FeedSheetV2
    data object Blocked : FeedSheetV2
    data class Dismiss(val unreadOnly: Boolean) : FeedSheetV2
}

/**
 * The dialect of an all-source read: the intersection of every source's
 * capabilities. A union would offer a chip some source cannot serve, turning one
 * missing capability into a partially failed feed.
 */
private fun List<FeedSourceV2>.mergeDialects(): ai.saniou.thread.v2.dialect.FeedDialectV2 {
    if (isEmpty()) return ai.saniou.thread.v2.dialect.FeedDialectV2.Minimal
    val dialects = map { feedDialectV2(it.capabilities) }
    return ai.saniou.thread.v2.dialect.FeedDialectV2(
        filters = FeedFilterKindV2.entries.filter { filter -> dialects.all { it.supports(filter) } },
        sorts = FeedSortV2.entries.filter { sort -> dialects.all { it.supports(sort) } },
        supportsNotInterested = dialects.any { it.supportsNotInterested },
    )
}
