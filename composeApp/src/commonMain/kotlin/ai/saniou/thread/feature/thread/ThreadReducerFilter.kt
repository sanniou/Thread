package ai.saniou.thread.feature.thread

/**
 * Filter switches (只看楼主 / 倒序 / 问答排序).
 *
 * Every switch drops the loaded list and asks the source again: the server owns the order and
 * the filter, so re-sorting or filtering locally would disagree with the next page.
 */

object ThreadReducerFilter {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction = when (event) {
        ThreadEvent.TogglePoOnly -> togglePoOnly(state)
        ThreadEvent.ToggleReverse -> toggleReverse(state)
        ThreadEvent.ToggleNestedVisible ->
            state.copy(nestedVisible = !state.nestedVisible).reduction()
        is ThreadEvent.SetVoteOrder -> setVoteOrder(state, event.order)
        is SetThreadViewFilter -> setViewFilter(state, event.filter)
        else -> state.reduction()
    }

// Filters and per-post toggles
// ---------------------------------------------------------------------------------------------

private fun togglePoOnly(state: ThreadState): ThreadReduction {
    if (!state.dialect.supportsPoOnly) return state.reduction()
    val next = state.copy(
        poOnly = !state.poOnly,
        posts = emptyList(),
        phase = ThreadPhase.Loading,
        hasNext = true,
        hasPrevious = false,
        nextToken = null,
        previousToken = null,
        totalItems = null,
        totalPages = null,
        pageIndex = null,
        pendingFocusFloor = null,
        loadingPage = ThreadPageLoad.Refresh,
        expandedNested = emptySet(),
        stream = emptyList(),
    )
    return next.reduction(
        ThreadEffect.LoadPage(next.request(), ThreadPageLoad.Refresh),
    )
}

private fun toggleReverse(state: ThreadState): ThreadReduction {
    if (!state.dialect.supportsReverse) return state.reduction()
    val next = state.copy(
        reverse = !state.reverse,
        posts = emptyList(),
        phase = ThreadPhase.Loading,
        hasNext = true,
        hasPrevious = false,
        nextToken = null,
        previousToken = null,
        totalItems = null,
        totalPages = null,
        pageIndex = null,
        pendingFocusFloor = null,
        loadingPage = ThreadPageLoad.Refresh,
        stream = emptyList(),
    )
    return next.reduction(
        ThreadEffect.LoadPage(next.request(), ThreadPageLoad.Refresh),
    )
}

/**
 * Switch the server-side view filter.
 *
 * The filter is part of the request, so the loaded window is dropped and re-read. A mode the
 * source did not advertise is a no-op (no control can change nothing).
 */
private fun setViewFilter(
    state: ThreadState,
    filter: ThreadViewFilter,
): ThreadReduction {
    if (state.viewFilter == filter) return state.reduction()
    if (!state.dialect.supportsTopicViewFilters && filter.isActive) return state.reduction()
    if (filter.mode == ThreadTopicView.User && filter.username.isNullOrBlank()) {
        return state.reduction()
    }
    val next = state.copy(
        viewFilter = filter,
        posts = emptyList(),
        phase = ThreadPhase.Loading,
        hasNext = true,
        hasPrevious = false,
        nextToken = null,
        previousToken = null,
        totalItems = null,
        totalPages = null,
        pageIndex = null,
        pendingFocusFloor = null,
        loadingPage = ThreadPageLoad.Refresh,
        expandedNested = emptySet(),
        stream = emptyList(),
        bannerMessage = null,
    )
    return next.reduction(
        ThreadEffect.LoadPage(next.request(), ThreadPageLoad.Refresh),
    )
}

/**
 * Switch the answer order of a Q&A topic.
 *
 * Only meaningful when the topic really is Q&A and the source carries the filter through
 * its topic-window connector; anything else is a no-op, so no control can change nothing.
 * The list is dropped and reloaded for the same reason as 倒序: the server owns the order
 * and a locally re-sorted list would disagree with the next window.
 */
private fun setVoteOrder(state: ThreadState, order: ThreadOrder): ThreadReduction {
    if (!state.dialect.supportsVoteOrder || !state.isQa) return state.reduction()
    if (state.voteOrder == order) return state.reduction()
    val next = state.copy(
        voteOrder = order,
        posts = emptyList(),
        phase = ThreadPhase.Loading,
        hasNext = true,
        hasPrevious = false,
        nextToken = null,
        previousToken = null,
        totalItems = null,
        totalPages = null,
        pageIndex = null,
        pendingFocusFloor = null,
        loadingPage = ThreadPageLoad.Refresh,
        expandedNested = emptySet(),
        stream = emptyList(),
    )
    return next.reduction(
        ThreadEffect.LoadPage(next.request(), ThreadPageLoad.Refresh),
    )
}
}
