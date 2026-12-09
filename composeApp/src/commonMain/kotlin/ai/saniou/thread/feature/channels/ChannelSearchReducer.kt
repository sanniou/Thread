package ai.saniou.thread.feature.channels

/**
 * In-forum search (`search.inChannel`) as a pure reducer slice.
 *
 * Kept out of [ChannelReducer] because it is an independent pager with its own phase,
 * cursor and error: a search failure must never blank the channel's own topic list, and
 * leaving search must restore exactly the rows the pager had.
 *
 * A blank or unchanged query is a no-op, so the page's submit button cannot start a read
 * the reader did not ask for.
 */
internal object ChannelSearchReducer {

    fun onQueryChanged(
        state: ChannelState,
        event: ChannelEvent.SearchQueryChanged,
    ): ChannelReduction = state.copy(searchQuery = event.query).reduction()

    fun onSubmit(state: ChannelState): ChannelReduction {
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
            searchPhase = ChannelSearchPhase.Loading,
            searchError = null,
            searchToken = if (same) state.searchToken else null,
            searchHasMore = if (same) state.searchHasMore else false,
        )
        return next.reduction(
            ChannelEffect.SearchChannel(
                sourceId = sourceId,
                channelId = channel.id,
                channelName = channel.title,
                query = query,
                token = null,
                append = false,
            ),
        )
    }

    fun onClear(state: ChannelState): ChannelReduction = state.copy(
        searchQuery = "",
        searchSubmitted = "",
        searchResults = emptyList(),
        searchPhase = ChannelSearchPhase.Idle,
        searchError = null,
        searchToken = null,
        searchHasMore = false,
    ).reduction()

    fun onLoadMore(state: ChannelState): ChannelReduction {
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val channel = state.selectedChannel ?: return state.reduction()
        val token = state.searchToken ?: return state.reduction()
        if (!state.searchHasMore || state.searchResults.isEmpty()) return state.reduction()
        if (state.searchPhase != ChannelSearchPhase.Ready) return state.reduction()
        val next = state.copy(
            searchPhase = ChannelSearchPhase.LoadingMore,
            searchError = null,
        )
        return next.reduction(
            ChannelEffect.SearchChannel(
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
        state: ChannelState,
        event: ChannelEvent.SearchLoaded,
    ): ChannelReduction {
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
            searchPhase = ChannelSearchPhase.Ready,
            searchError = null,
            searchToken = event.page.nextToken,
            searchHasMore = event.page.hasMore,
        ).reduction()
    }

    fun onFailed(
        state: ChannelState,
        event: ChannelEvent.SearchFailed,
    ): ChannelReduction {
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
                searchPhase = ChannelSearchPhase.Loading,
                searchError = null,
                bannerMessage = "搜索分页已过期，正在从第一页重新加载",
            )
            return reset.reduction(
                ChannelEffect.SearchChannel(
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
            searchPhase = ChannelSearchPhase.Ready,
            searchError = event.message,
        ).reduction()
    }
}
