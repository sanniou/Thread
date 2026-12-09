package ai.saniou.thread.feature.thread

/**
 * 本主题内搜索（`TopicSearchConnector`）的 reducer。
 *
 * 结果页绑定提交时的关键词：旧查询迟到的页（[ThreadEvent.TopicSearchLoaded.term] 与
 * 当前展示的词不同）会被丢弃，所以清空搜索后不会又跳回结果页。点击命中走既有的
 * [ThreadEvent.JumpToFloor] 跳楼路径，并先回到平铺流：树形看板不渲染楼层流，
 * 留在树形里"跳楼"会让读者看不到落点。
 */
object ThreadReducerTopicSearch {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction = when (event) {
        is ThreadEvent.TopicSearchChanged -> onQueryChanged(state, event.text)
        ThreadEvent.SubmitTopicSearch -> submit(state)
        ThreadEvent.ClearTopicSearch -> clear(state)
        ThreadEvent.LoadMoreTopicSearchHits -> loadMore(state)
        is ThreadEvent.TopicSearchLoaded -> onLoaded(state, event)
        is ThreadEvent.TopicSearchFailed -> onFailed(state, event)
        is ThreadEvent.OpenTopicSearchHit -> openHit(state, event.hit)
        else -> state.reduction()
    }

    private fun onQueryChanged(state: ThreadState, text: String): ThreadReduction {
        if (!state.dialect.supportsTopicSearch) return state.reduction()
        return state.copy(
            topicSearch = state.topicSearch.copy(query = text, error = null),
        ).reduction()
    }

    private fun submit(state: ThreadState): ThreadReduction {
        if (!state.dialect.supportsTopicSearch) return state.reduction()
        val term = state.topicSearch.query.trim()
        if (term.isEmpty()) {
            return state.copy(
                topicSearch = state.topicSearch.copy(error = "请输入搜索词"),
            ).reduction()
        }
        val topicId = state.header?.topicId ?: return state.reduction()
        val search = state.topicSearch
        // A second Enter on the same in-flight term must not fire a second request.
        if (search.loading && search.shownTerm == term) return state.reduction()
        val next = state.copy(
            topicSearch = search.copy(
                submittedTerm = term,
                hits = emptyList(),
                nextToken = null,
                loading = true,
                error = null,
            ),
        )
        return next.reduction(
            ThreadEffect.SearchInTopic(topicId, term, token = null, append = false),
        )
    }

    private fun clear(state: ThreadState): ThreadReduction {
        if (!state.dialect.supportsTopicSearch) return state.reduction()
        return state.copy(topicSearch = TopicSearchState()).reduction()
    }

    private fun loadMore(state: ThreadState): ThreadReduction {
        if (!state.dialect.supportsTopicSearch) return state.reduction()
        val search = state.topicSearch
        val term = search.shownTerm ?: return state.reduction()
        if (search.loading) return state.reduction()
        val token = search.nextToken ?: return state.reduction()
        val topicId = state.header?.topicId ?: return state.reduction()
        val next = state.copy(topicSearch = search.copy(loading = true, error = null))
        return next.reduction(
            ThreadEffect.SearchInTopic(topicId, term, token = token, append = true),
        )
    }

    private fun onLoaded(
        state: ThreadState,
        event: ThreadEvent.TopicSearchLoaded,
    ): ThreadReduction {
        if (!state.dialect.supportsTopicSearch) return state.reduction()
        val search = state.topicSearch
        // The result belongs to another (older or cleared) query.
        if (search.shownTerm != event.term) return state.reduction()
        val hits = if (event.append) {
            mergeHits(search.hits, event.page.hits)
        } else {
            event.page.hits
        }
        return state.copy(
            topicSearch = search.copy(
                hits = hits,
                nextToken = event.page.nextToken,
                loading = false,
                error = null,
            ),
        ).reduction()
    }

    private fun onFailed(
        state: ThreadState,
        event: ThreadEvent.TopicSearchFailed,
    ): ThreadReduction {
        if (!state.dialect.supportsTopicSearch) return state.reduction()
        val search = state.topicSearch
        if (search.shownTerm != event.term) return state.reduction()
        return state.copy(
            topicSearch = search.copy(
                loading = false,
                error = event.message?.takeIf(String::isNotBlank) ?: "话题内搜索失败",
            ),
        ).reduction()
    }

    /**
     * Open one hit: clear the result page, return to the flat stream and reuse the floor-jump
     * path. The jump adapter resolves the real post; nothing here invents a landing position.
     */
    private fun openHit(state: ThreadState, hit: TopicSearchHitV2): ThreadReduction {
        if (!state.dialect.supportsTopicSearch) return state.reduction()
        val cleared = state.copy(
            viewMode = ThreadViewMode.Flat,
            topicSearch = TopicSearchState(),
            nestedTree = state.nestedTree.copy(
                loading = false,
                context = null,
                contextPostNumber = null,
                contextLoading = false,
                contextError = null,
            ),
        )
        // A source can expose in-topic search without a jump capability (not the case for
        // Discourse today, but the page must not silently drop the tap either way).
        if (!cleared.dialect.supportsJump || cleared.jumpCapability == null) {
            return cleared.reduction(ThreadEffect.Notify("该来源不支持跳转楼层"))
        }
        return ThreadReducerJump.reduce(
            cleared,
            ThreadEvent.JumpToFloor(hit.postNumber.toString()),
        )
    }

    private fun mergeHits(
        existing: List<TopicSearchHitV2>,
        incoming: List<TopicSearchHitV2>,
    ): List<TopicSearchHitV2> {
        if (existing.isEmpty()) return incoming
        val byId = LinkedHashMap<String, TopicSearchHitV2>(existing.size + incoming.size)
        existing.forEach { byId[it.postId] = it }
        incoming.forEach { byId[it.postId] = it }
        return byId.values.toList()
    }
}