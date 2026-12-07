package ai.saniou.thread.v2.feed

import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.dialect.FeedSortV2

/**
 * Read-axis transitions: filter, sort, period, subset, tags, category scope, trend scope and
 * the persisted view preferences.
 *
 * Every axis restart drops the per-source tokens **and** the cached/stale markers, because a
 * token or a cached page belongs to the exact query that produced it.
 */

internal fun onSelectFilter(state: FeedStateV2, filter: FeedFilterKindV2): FeedReductionV2 {
    if (filter == state.filter) return state.scrollToTop()
    // A capability the active source does not advertise removes the chip entirely,
    // so an event for it can only come from stale UI: ignore instead of lying.
    if (filter !in state.availableFilters) return state.reduction()
    val next = state.copy(filter = filter).restarting()
    return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
}

internal fun onSelectSort(state: FeedStateV2, sort: FeedSortV2): FeedReductionV2 {
    if (sort == state.sort || sort !in state.availableSorts) return state.reduction()
    val key = state.selectedSourceId ?: ALL_SOURCES_KEY
    val next = state.copy(
        sort = sort,
        sortBySource = state.sortBySource + (key to sort),
    ).restarting()
    return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
}

/**
 * `top` period. Only the period chip group that the source's capabilities advertise can
 * reach this, and `null` restores the site default; a repeat selection is a no-op.
 */
internal fun onSelectPeriod(state: FeedStateV2, period: String?): FeedReductionV2 {
    if (period == state.period) return state.reduction()
    val next = state.copy(period = period).restarting()
    return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
}

/** `new` subset: topics only or replies only. Only a source that declares it shows the switch. */
internal fun onSelectSubset(state: FeedStateV2, subset: FeedSubsetV2?): FeedReductionV2 {
    if (subset == state.subset) return state.reduction()
    val next = state.copy(subset = subset).restarting()
    return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
}

/** Tag filter; an unchanged list is a no-op so a re-emitted chip does not restart paging. */
internal fun onSetTags(state: FeedStateV2, tags: List<String>): FeedReductionV2 {
    val cleaned = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (cleaned == state.tags) return state.reduction()
    val next = state.copy(
        tags = cleaned,
        // A tag filter the source cannot forward would fail every read; the chips are only
        // rendered for sources that declare it, so a stale event must not leave a dead axis.
        matchAllTags = state.matchAllTags && cleaned.size > 1,
    ).restarting()
    return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
}

/** AND semantics over the selected tags (`match_all_tags`); only meaningful with two or more. */
internal fun onSetMatchAllTags(state: FeedStateV2, enabled: Boolean): FeedReductionV2 {
    if (state.tags.size < 2) return state.reduction()
    if (enabled == state.matchAllTags) return state.reduction()
    val next = state.copy(matchAllTags = enabled).restarting()
    return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
}

/**
 * Category scope. A path-based category feed needs the slug as well as the id: with the id
 * alone the connector falls back to `/c/{id}.json`, which is the category default view and
 * drops the read filter. Selecting a category therefore clears both, and a null id clears
 * the slug with it.
 */
internal fun onSelectCategory(
    state: FeedStateV2,
    categoryId: String?,
    categorySlug: String?,
): FeedReductionV2 {
    if (categoryId == state.categoryId && categorySlug == state.categorySlug) {
        return state.scrollToTop()
    }
    val option = state.categoryOptions.firstOrNull { it.id == categoryId }
    val next = state.copy(
        categoryId = categoryId,
        categorySlug = categorySlug?.takeIf { categoryId != null }
            ?: option?.slug?.takeIf { categoryId != null },
    ).restarting()
    return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
}

/**
 * Pins or unpins one category tab. The pinned list is the tab order and is persisted; a
 * category can only be pinned when the scoped source's catalog carries it.
 */
internal fun onToggleCategoryPin(state: FeedStateV2, categoryId: String): FeedReductionV2 {
    val sourceId = state.selectedSourceId ?: return state.reduction()
    if (state.categoryOptions.none { it.id == categoryId }) return state.reduction()
    val current = state.preferences.pinnedCategoryIds[sourceId].orEmpty()
    val pins = if (categoryId in current) current - categoryId else current + categoryId
    val preferences = state.preferences.copy(
        pinnedCategoryIds = state.preferences.pinnedCategoryIds + (sourceId to pins),
    )
    val unpinnedSelection = categoryId !in pins && state.categoryId == categoryId
    val next = state.copy(
        preferences = preferences,
        // Unpinning the tab that is currently scoped leaves a chip-less scope; return to 全部.
        categoryId = if (unpinnedSelection) null else state.categoryId,
        categorySlug = if (unpinnedSelection) null else state.categorySlug,
    )
    return if (unpinnedSelection) {
        val restarted = next.restarting()
        restarted.reduction(
            persist(state, preferences),
            FeedEffectV2.Load(restarted.query(emptyMap()), append = false),
        )
    } else {
        next.reduction(persist(state, preferences))
    }
}

/** Moves a pinned tab one slot; a no-op at either end. */
internal fun onMoveCategoryPin(state: FeedStateV2, categoryId: String, delta: Int): FeedReductionV2 {
    val sourceId = state.selectedSourceId ?: return state.reduction()
    val current = state.preferences.pinnedCategoryIds[sourceId].orEmpty().toMutableList()
    val from = current.indexOf(categoryId)
    if (from < 0) return state.reduction()
    val to = (from + delta).coerceIn(0, current.lastIndex)
    if (to == from) return state.reduction()
    current.add(to, current.removeAt(from))
    val preferences = state.preferences.copy(
        pinnedCategoryIds = state.preferences.pinnedCategoryIds + (sourceId to current.toList()),
    )
    return state.copy(preferences = preferences)
        .reduction(persist(state, preferences))
}

/**
 * Trend scope (推荐/关注/热议). The tab must be one the scoped source declares; a tab id from
 * a stale source is ignored instead of reading another source's list.
 */internal fun onSelectTrendTab(state: FeedStateV2, tabId: String?): FeedReductionV2 {
    val tab = tabId?.let { id -> state.trendTabs.firstOrNull { it.id == id } }
    if (tabId != null && tab == null) return state.reduction()
    if (tab?.id == state.trendTabId) return state.scrollToTop()
    val next = state.copy(trendTabId = tab?.id).restarting()
    return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
}

/** Row grammar is a view preference: switching it must not reload the page. */
internal fun onSelectViewMode(state: FeedStateV2, mode: FeedViewModeV2): FeedReductionV2 {
    if (mode == state.preferences.viewMode) return state.reduction()
    val preferences = state.preferences.copy(viewMode = mode)
    return state.copy(preferences = preferences)
        .reduction(persist(state, preferences))
}

/** Multi-column is opt-in: the compact list stays single-column like the reference default. */
internal fun onToggleMultiColumn(state: FeedStateV2): FeedReductionV2 {
    val preferences = state.preferences.copy(multiColumn = !state.preferences.multiColumn)
    return state.copy(preferences = preferences)
        .reduction(persist(state, preferences))
}

/** Column width is clamped to the reference's range and snapped to its 10 dp step. */
internal fun onSetColumnWidth(state: FeedStateV2, widthDp: Int): FeedReductionV2 {
    val snapped = (
        widthDp.coerceIn(
            FeedPreferencesV2.MIN_COLUMN_WIDTH_DP,
            FeedPreferencesV2.MAX_COLUMN_WIDTH_DP,
        ) / FeedPreferencesV2.COLUMN_WIDTH_STEP_DP
        ) * FeedPreferencesV2.COLUMN_WIDTH_STEP_DP
    if (snapped == state.preferences.columnWidthDp) return state.reduction()
    val preferences = state.preferences.copy(columnWidthDp = snapped)
    return state.copy(preferences = preferences)
        .reduction(persist(state, preferences))
}

/**
 * A preference write that carries the value it replaces.
 *
 * The effect needs both halves: on failure the reducer must be able to restore exactly the
 * stored value, and it must not clobber a newer edit made while the write was in flight.
 */
private fun persist(state: FeedStateV2, preferences: FeedPreferencesV2): FeedEffectV2 =
    FeedEffectV2.PersistPreferences(preferences = preferences, previous = state.preferences)

internal fun onClearFilters(state: FeedStateV2): FeedReductionV2 {
    if (!state.hasActiveFilters) return state.reduction()
    val next = state.copy(
        selectedSourceId = null,
        filter = FeedFilterKindV2.Latest,
        sort = FeedSortV2.LatestActivity,
        searchOpen = false,
        searchQuery = "",
        appliedQuery = "",
        period = null,
        tags = emptyList(),
        matchAllTags = false,
        subset = null,
        categoryId = null,
        categorySlug = null,
        trendTabId = null,
    ).restarting()
    return next.reduction(FeedEffectV2.Load(next.query(emptyMap()), append = false))
}

private const val ALL_SOURCES_KEY = "*"
