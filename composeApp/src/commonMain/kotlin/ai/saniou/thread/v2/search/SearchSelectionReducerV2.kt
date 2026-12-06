package ai.saniou.thread.v2.search

/**
 * Keyboard/mouse selection over the visible result rows, and what activating one does.
 *
 * Split out of [SearchReducerV2] because it is the one transition whose *target* is a row
 * rather than a control: it must resolve the row's family (topic/post/user/channel/tag)
 * without knowing how pages load. A tag is deliberately re-searched instead of opening a
 * tag page, because a tag hit is a query, not a route.
 */
internal object SearchSelectionReducerV2 {

    fun moveSelection(state: SearchStateV2, delta: Int): SearchReductionV2 {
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

    fun activate(state: SearchStateV2, row: SearchRowV2): SearchReductionV2 = when (row) {
        is SearchRowV2.Topic -> state.reduction(
            SearchEffectV2.OpenThread(row.hit.sourceId, row.hit.id),
        )

        is SearchRowV2.Post -> state.reduction(
            SearchEffectV2.OpenThread(row.hit.sourceId, row.hit.topicId),
        )

        is SearchRowV2.User -> state.reduction(
            SearchEffectV2.OpenUser(row.hit.sourceId, row.hit.id),
        )

        is SearchRowV2.Channel -> state.reduction(
            SearchEffectV2.OpenChannel(row.hit.sourceId, row.hit.id),
        )

        // A tag is a search term, not another tag list: the results belong to the All tab,
        // so accepting a tag chip leaves the Tags tab instead of looping back into it.
        is SearchRowV2.Tag -> SearchReducerV2.searchFor(state, row.hit.tag, tab = SearchTabV2.All)
    }
}
