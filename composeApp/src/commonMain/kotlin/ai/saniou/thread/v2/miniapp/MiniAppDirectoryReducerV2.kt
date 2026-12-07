package ai.saniou.thread.v2.miniapp

/**
 * 广场的纯 reducer。
 *
 * 三条规则：
 * 1. 筛选条件（排序 / 搜索词 / 只看收藏）一变，令牌立刻作废：旧令牌属于另一条查询，
 *    继续用它会让两种排序混进同一个列表。
 * 2. 追加页失败不清空已读到的行，只把 [MiniAppDirectoryStateV2.pageError] 置起来，
 *    让行尾显示一个可重试的错误 —— 把列表清空等于谎报"什么都没有"。
 * 3. 去重按 `appId`：服务端分页在内容变动时会重复吐同一行，重复的 key 会让列表崩。
 */
object MiniAppDirectoryReducerV2 {

    fun reduce(
        state: MiniAppDirectoryStateV2,
        event: MiniAppDirectoryEventV2,
    ): MiniAppDirectoryReductionV2 = when (event) {
        MiniAppDirectoryEventV2.Load,
        MiniAppDirectoryEventV2.Refresh,
        -> reload(state)

        MiniAppDirectoryEventV2.LoadMore -> loadMore(state)

        is MiniAppDirectoryEventV2.SortChanged -> {
            if (state.sort == event.sort) return state.reduction()
            reload(state.copy(sort = event.sort))
        }

        is MiniAppDirectoryEventV2.SearchChanged -> {
            val query = event.query
            if (state.search == query) return state.reduction()
            reload(state.copy(search = query))
        }

        MiniAppDirectoryEventV2.ToggleFavorite ->
            reload(state.copy(favoriteOnly = !state.favoriteOnly))

        is MiniAppDirectoryEventV2.Loaded -> state.copy(
            phase = MiniAppDirectoryPhaseV2.Ready,
            rows = event.rows.distinctBy { it.appId },
            error = null,
            pageError = null,
            loadingMore = false,
            nextToken = event.nextToken,
            totalCount = event.totalCount,
        ).reduction()

        is MiniAppDirectoryEventV2.PageLoaded -> state.copy(
            phase = MiniAppDirectoryPhaseV2.Ready,
            // Append, then de-duplicate: a row that already exists keeps its first position
            // instead of jumping to the end of the list on every refresh.
            rows = (state.rows + event.rows).distinctBy { it.appId },
            pageError = null,
            loadingMore = false,
            nextToken = event.nextToken,
            totalCount = event.totalCount ?: state.totalCount,
        ).reduction()

        is MiniAppDirectoryEventV2.Failed -> state.copy(
            phase = MiniAppDirectoryPhaseV2.Error,
            rows = emptyList(),
            error = event.message,
            loadingMore = false,
            pageError = null,
            nextToken = null,
        ).reduction()

        is MiniAppDirectoryEventV2.PageFailed -> state.copy(
            loadingMore = false,
            pageError = event.message,
        ).reduction()

        is MiniAppDirectoryEventV2.Unsupported -> state.copy(
            phase = MiniAppDirectoryPhaseV2.Unsupported,
            rows = emptyList(),
            error = event.message,
            loadingMore = false,
            pageError = null,
            nextToken = null,
        ).reduction()

        is MiniAppDirectoryEventV2.OpenApp -> state.reduction(
            MiniAppDirectoryEffectV2.OpenApp(state.sourceId, event.appId),
        )
    }

    private fun reload(state: MiniAppDirectoryStateV2): MiniAppDirectoryReductionV2 =
        state.copy(
            phase = MiniAppDirectoryPhaseV2.Loading,
            rows = emptyList(),
            error = null,
            pageError = null,
            loadingMore = false,
            nextToken = null,
        ).reduction(
            MiniAppDirectoryEffectV2.Load(
                sourceId = state.sourceId,
                sort = state.sort,
                search = state.search.trim(),
                favoriteOnly = state.favoriteOnly,
                token = null,
            ),
        )

    private fun loadMore(state: MiniAppDirectoryStateV2): MiniAppDirectoryReductionV2 {
        val token = state.nextToken ?: return state.reduction()
        // A second tap while the page is in flight would request the same token twice and
        // duplicate every row of that page.
        if (state.loadingMore) return state.reduction()
        if (state.phase != MiniAppDirectoryPhaseV2.Ready) return state.reduction()
        return state.copy(loadingMore = true, pageError = null).reduction(
            MiniAppDirectoryEffectV2.Load(
                sourceId = state.sourceId,
                sort = state.sort,
                search = state.search.trim(),
                favoriteOnly = state.favoriteOnly,
                token = token,
            ),
        )
    }

    private fun MiniAppDirectoryStateV2.reduction(
        vararg effects: MiniAppDirectoryEffectV2,
    ): MiniAppDirectoryReductionV2 = MiniAppDirectoryReductionV2(this, effects.toList())
}
