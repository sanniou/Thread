package ai.saniou.thread.v2.feed

/**
 * Shared state transitions used by more than one reducer file.
 *
 * They live at top level (not inside `FeedReducerV2`) so the filter, action and item reducers can
 * restart a read and reset errors without duplicating the exact set of fields a restart clears.
 */

/** Restarts the read: drops rows, tokens and the cached/stale markers. */
internal fun FeedStateV2.restarting(): FeedStateV2 = clearingSourceFailures().copy(
    items = emptyList(),
    phase = FeedLoadPhaseV2.Loading,
    sourceTokens = emptyMap(),
    hasMore = true,
    totalItems = null,
    totalPages = null,
    cached = false,
    offline = false,
    staleLabel = null,
    newItems = 0,
    pendingItems = null,
    menuItemId = null,
)

internal fun FeedStateV2.withValidFilterAndSort(): FeedStateV2 {
    val filters = availableFilters
    val sorts = availableSorts
    return copy(
        // A trend scope advertises no filter/sort; keep the remembered values so leaving the
        // scope restores the previous read instead of silently resetting it.
        filter = if (filters.isEmpty() || filter in filters) filter else filters.first(),
        sort = if (sorts.isEmpty() || sort in sorts) sort else sorts.first(),
    )
}

internal fun FeedStateV2.clearErrors(): FeedStateV2 = copy(
    errorMessage = null,
    bannerMessage = null,
    loadMoreError = null,
).clearingSourceFailures()

internal fun FeedStateV2.clearingSourceFailures(): FeedStateV2 = copy(
    sourceFailures = emptyList(),
    failuresDismissed = false,
    retryingSourceIds = emptySet(),
    retryError = null,
)

/** Asks the list to return to the top; used by a re-tap of the active scope. */
internal fun FeedStateV2.scrollToTop(): FeedReductionV2 = copy(
    scrollToTopSignal = scrollToTopSignal + 1,
).reduction(FeedEffectV2.ScrollToTop)
