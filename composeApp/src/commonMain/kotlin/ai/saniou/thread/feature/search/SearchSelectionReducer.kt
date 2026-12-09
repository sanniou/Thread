package ai.saniou.thread.feature.search

/**
 * Keyboard/mouse selection over the visible result rows, and what activating one does.
 *
 * Split out of [SearchReducer] because it is the one transition whose *target* is a row
 * rather than a control: it must resolve the row's family (topic/post/user/channel/tag)
 * without knowing how pages load. A tag is deliberately re-searched instead of opening a
 * tag page, because a tag hit is a query, not a route.
 */
internal object SearchSelectionReducer {

    fun moveSelection(state: SearchState, delta: Int): SearchReduction {
        val rows = state.visibleRows
        if (rows.isEmpty()) return state.copy(selectedIndex = -1).reduction()
        val current = state.selectedIndex
        val next = if (current !in rows.indices) {
            if (delta >= 0) 0 else rows.lastIndex
        } else {
            (current + delta).coerceIn(0, rows.lastIndex)
        }
        return state.copy(selectedIndex = next).reduction()
    }

    fun activate(state: SearchState, row: SearchRow): SearchReduction = when (row) {
        is SearchRow.Topic -> state.reduction(
            SearchEffect.OpenThread(row.hit.sourceId, row.hit.id),
        )

        is SearchRow.Post -> state.reduction(
            SearchEffect.OpenThread(row.hit.sourceId, row.hit.topicId),
        )

        is SearchRow.User -> state.reduction(
            SearchEffect.OpenUser(row.hit.sourceId, row.hit.id),
        )

        is SearchRow.Channel -> state.reduction(
            SearchEffect.OpenChannel(row.hit.sourceId, row.hit.id),
        )

        // A tag is a search term, not another tag list: the results belong to the All tab,
        // so accepting a tag chip leaves the Tags tab instead of looping back into it.
        is SearchRow.Tag -> SearchReducer.searchFor(state, row.hit.tag, tab = SearchTab.All)
    }
}
