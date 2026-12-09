package ai.saniou.thread.feature.store

/**
 * 商城的纯 reducer。
 *
 * 四条规则：
 * 1. 筛选（分类 / 搜索 / 有货）一变，令牌立刻作废：旧令牌属于另一条查询，继续用它
 *    会让两种筛选混进同一个列表。
 * 2. 追加页失败不清空已读到的行，也不丢令牌，只把 [StoreState.pageError] 置起来，
 *    行尾显示一个可重试的错误 —— 清空等于谎报"商城里什么都没有"。
 * 3. 去重按商品 id：服务端分页在商品变动时会重复吐同一行，重复 key 会让网格崩。
 * 4. 探测结论（Unavailable / Unknown / Unsupported）一律清空行与令牌，因为它描述的
 *    不是"这一页失败"，而是"这个站点现在没有可读的商城"。
 */
object StoreReducer {

    fun reduce(state: StoreState, event: StoreEvent): StoreReduction = when (event) {
        StoreEvent.Load, StoreEvent.Refresh -> reload(state)

        StoreEvent.LoadMore -> loadMore(state)

        is StoreEvent.CategorySelected -> {
            val categoryId = event.categoryId?.takeIf { it.isNotBlank() }
            if (state.selectedCategoryId == categoryId) return state.reduction()
            reload(state.copy(selectedCategoryId = categoryId))
        }

        is StoreEvent.SortChanged -> {
            if (state.sort == event.sort) return state.reduction()
            reload(state.copy(sort = event.sort))
        }

        is StoreEvent.SearchChanged -> {
            if (state.search == event.query) return state.reduction()
            reload(state.copy(search = event.query), debounce = true)
        }

        StoreEvent.ToggleInStock ->
            reload(state.copy(inStockOnly = !state.inStockOnly))

        StoreEvent.ClearFilters -> {
            if (!state.isFiltered) return state.reduction()
            reload(
                state.copy(
                    search = "",
                    selectedCategoryId = null,
                    inStockOnly = false,
                ),
            )
        }

        is StoreEvent.Loaded -> state.copy(
            phase = StorePhase.Ready,
            categories = event.categories,
            rows = event.page.products.distinctBy { it.id },
            error = null,
            reason = null,
            pageError = null,
            loadingMore = false,
            nextToken = event.page.nextToken,
            totalCount = event.page.totalCount,
        ).reduction()

        is StoreEvent.PageLoaded -> state.copy(
            phase = StorePhase.Ready,
            // Append, then de-duplicate: a row already on screen keeps its position
            // instead of jumping to the end of the grid on every page.
            rows = (state.rows + event.page.products).distinctBy { it.id },
            pageError = null,
            loadingMore = false,
            nextToken = event.page.nextToken,
            totalCount = event.page.totalCount ?: state.totalCount,
        ).reduction()

        is StoreEvent.Failed -> state.copy(
            phase = StorePhase.Error,
            rows = emptyList(),
            error = event.message,
            loadingMore = false,
            pageError = null,
            nextToken = null,
        ).reduction()

        is StoreEvent.PageFailed -> state.copy(
            loadingMore = false,
            pageError = event.message,
        ).reduction()

        is StoreEvent.Unavailable -> state.copy(
            phase = StorePhase.Unavailable,
            rows = emptyList(),
            error = null,
            reason = event.reason,
            loadingMore = false,
            pageError = null,
            nextToken = null,
        ).reduction()

        is StoreEvent.Unknown -> state.copy(
            phase = StorePhase.Unknown,
            rows = emptyList(),
            error = null,
            reason = event.reason,
            loadingMore = false,
            pageError = null,
            nextToken = null,
        ).reduction()

        is StoreEvent.Unsupported -> state.copy(
            phase = StorePhase.Unsupported,
            rows = emptyList(),
            error = null,
            reason = event.reason,
            loadingMore = false,
            pageError = null,
            nextToken = null,
        ).reduction()

        is StoreEvent.OpenProduct -> state.reduction(
            StoreEffect.OpenProduct(event.productId),
        )
    }

    private fun reload(
        state: StoreState,
        debounce: Boolean = false,
    ): StoreReduction = state.copy(
        phase = StorePhase.Checking,
        rows = emptyList(),
        error = null,
        reason = null,
        pageError = null,
        loadingMore = false,
        nextToken = null,
    ).reduction(
        StoreEffect.Load(
            sourceId = state.sourceId,
            categoryId = state.selectedCategoryId,
            search = state.search.trim(),
            sort = state.sort,
            inStockOnly = state.inStockOnly,
            token = null,
            debounce = debounce,
        ),
    )

    private fun loadMore(state: StoreState): StoreReduction {
        val token = state.nextToken ?: return state.reduction()
        // A second tap while the page is in flight would request the same token twice and
        // duplicate the whole page.
        if (state.loadingMore) return state.reduction()
        if (state.phase != StorePhase.Ready) return state.reduction()
        return state.copy(loadingMore = true, pageError = null).reduction(
            StoreEffect.Load(
                sourceId = state.sourceId,
                categoryId = state.selectedCategoryId,
                search = state.search.trim(),
                sort = state.sort,
                inStockOnly = state.inStockOnly,
                token = token,
            ),
        )
    }

    private fun StoreState.reduction(
        vararg effects: StoreEffect,
    ): StoreReduction = StoreReduction(this, effects.toList())
}
