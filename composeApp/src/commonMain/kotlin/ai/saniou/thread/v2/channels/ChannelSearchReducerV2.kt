package ai.saniou.thread.v2.channels

/**
 * In-forum search (`search.inChannel`) as a pure reducer slice.
 *
 * Kept out of [ChannelReducerV2] because it is an independent pager with its own phase,
 * cursor and error: a search failure must never blank the channel's own topic list, and
 * leaving search must restore exactly the rows the pager had.
 *
 * A blank or unchanged query is a no-op, so the page's submit button cannot start a read
 * the reader did not ask for.
 */
internal object ChannelSearchReducerV2 {

    fun onQueryChanged(
        state: ChannelStateV2,
        event: ChannelEventV2.SearchQueryChanged,
    ): ChannelReductionV2 = state.copy(searchQuery = event.query).reduction()

    fun onSubmit(state: ChannelStateV2): ChannelReductionV2 {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val channel = state.selectedChannel ?: return state.reduction()
        if (!state.supportsSearch) return state.reduction()
        val query = state.searchQuery.trim()
        if (query.isEmpty()) return state.reduction()
        val same = query == state.searchSubmitted
        val next = state.copy(
            searchSubmitted = query,
            // A repeat submit refreshes in place instead of showing a blank pane.
            searchResults = if (same) state.searchResults else emptyList(),
            searchPhase = ChannelSearchPhaseV2.Loading,
            searchError = null,
            searchToken = if (same) state.searchToken else null,
            searchHasMore = if (same) state.searchHasMore else false,
        )
        return next.reduction(
            ChannelEffectV2.SearchChannel(
                sourceId = sourceId,
                channelId = channel.id,
                channelName = channel.title,
                query = query,
                token = null,
                append = false,
            ),
        )
    }

    fun onClear(state: ChannelStateV2): ChannelReductionV2 = state.copy(
        searchQuery = "",
        searchSubmitted = "",
        searchResults = emptyList(),
        searchPhase = ChannelSearchPhaseV2.Idle,
        searchError = null,
        searchToken = null,
        searchHasMore = false,
    ).reduction()

    fun onLoadMore(state: ChannelStateV2): ChannelReductionV2 {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val channel = state.selectedChannel ?: return state.reduction()
        val token = state.searchToken ?: return state.reduction()
        if (!state.searchHasMore || state.searchResults.isEmpty()) return state.reduction()
        if (state.searchPhase != ChannelSearchPhaseV2.Ready) return state.reduction()
        val next = state.copy(
            searchPhase = ChannelSearchPhaseV2.LoadingMore,
            searchError = null,
        )
        return next.reduction(
            ChannelEffectV2.SearchChannel(
                sourceId = sourceId,
                channelId = channel.id,
                channelName = channel.title,
                query = state.searchSubmitted,
                token = token,
                append = true,
            ),
        )
    }

    fun onLoaded(
        state: ChannelStateV2,
        event: ChannelEventV2.SearchLoaded,
    ): ChannelReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        if (event.channelId != state.selectedChannelId) return state.reduction()
        val rows = if (event.append) {
            val known = state.searchResults.mapTo(HashSet()) { it.id }
            state.searchResults + event.page.items.filter { known.add(it.id) }
        } else {
            event.page.items
        }
        return state.copy(
            searchResults = rows,
            searchPhase = ChannelSearchPhaseV2.Ready,
            searchError = null,
            searchToken = event.page.nextToken,
            searchHasMore = event.page.hasMore,
        ).reduction()
    }

    fun onFailed(
        state: ChannelStateV2,
        event: ChannelEventV2.SearchFailed,
    ): ChannelReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        if (event.channelId != state.selectedChannelId) return state.reduction()
        if (event.append && event.staleToken) {
            // The cursor no longer decodes (different query/scope): restart honestly.
            val sourceId = state.selectedSourceId
            val channel = state.selectedChannel ?: return state.reduction()
            val reset = state.copy(
                searchResults = emptyList(),
                searchToken = null,
                searchHasMore = false,
                searchPhase = ChannelSearchPhaseV2.Loading,
                searchError = null,
                bannerMessage = "搜索分页已过期，正在从第一页重新加载",
            )
            return reset.reduction(
                ChannelEffectV2.SearchChannel(
                    sourceId = sourceId,
                    channelId = channel.id,
                    channelName = channel.title,
                    query = state.searchSubmitted,
                    token = null,
                    append = false,
                ),
            )
        }
        return state.copy(
            searchPhase = ChannelSearchPhaseV2.Ready,
            searchError = event.message,
        ).reduction()
    }
}
