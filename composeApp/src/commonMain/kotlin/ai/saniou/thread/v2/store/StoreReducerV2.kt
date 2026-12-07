package ai.saniou.thread.v2.store

/**
 * 商城的纯 reducer。
 *
 * 四条规则：
 * 1. 筛选（分类 / 搜索 / 有货）一变，令牌立刻作废：旧令牌属于另一条查询，继续用它
 *    会让两种筛选混进同一个列表。
 * 2. 追加页失败不清空已读到的行，也不丢令牌，只把 [StoreStateV2.pageError] 置起来，
 *    行尾显示一个可重试的错误 —— 清空等于谎报"商城里什么都没有"。
 * 3. 去重按商品 id：服务端分页在商品变动时会重复吐同一行，重复 key 会让网格崩。
 * 4. 探测结论（Unavailable / Unknown / Unsupported）一律清空行与令牌，因为它描述的
 *    不是"这一页失败"，而是"这个站点现在没有可读的商城"。
 */
object StoreReducerV2 {

    fun reduce(state: StoreStateV2, event: StoreEventV2): StoreReductionV2 = when (event) {
        StoreEventV2.Load, StoreEventV2.Refresh -> reload(state)

        StoreEventV2.LoadMore -> loadMore(state)

        is StoreEventV2.CategorySelected -> {
            val categoryId = event.categoryId?.takeIf { it.isNotBlank() }
            if (state.selectedCategoryId == categoryId) return state.reduction()
            reload(state.copy(selectedCategoryId = categoryId))
        }

        is StoreEventV2.SortChanged -> {
            if (state.sort == event.sort) return state.reduction()
            reload(state.copy(sort = event.sort))
        }

        is StoreEventV2.SearchChanged -> {
            if (state.search == event.query) return state.reduction()
            reload(state.copy(search = event.query), debounce = true)
        }

        StoreEventV2.ToggleInStock ->
            reload(state.copy(inStockOnly = !state.inStockOnly))

        StoreEventV2.ClearFilters -> {
            if (!state.isFiltered) return state.reduction()
            reload(
                state.copy(
                    search = "",
                    selectedCategoryId = null,
                    inStockOnly = false,
                ),
            )
        }

        is StoreEventV2.Loaded -> state.copy(
            phase = StorePhaseV2.Ready,
            categories = event.categories,
            rows = event.page.products.distinctBy { it.id },
            error = null,
            reason = null,
            pageError = null,
            loadingMore = false,
            nextToken = event.page.nextToken,
            totalCount = event.page.totalCount,
        ).reduction()

        is StoreEventV2.PageLoaded -> state.copy(
            phase = StorePhaseV2.Ready,
            // Append, then de-duplicate: a row already on screen keeps its position
            // instead of jumping to the end of the grid on every page.
            rows = (state.rows + event.page.products).distinctBy { it.id },
            pageError = null,
            loadingMore = false,
            nextToken = event.page.nextToken,
            totalCount = event.page.totalCount ?: state.totalCount,
        ).reduction()

        is StoreEventV2.Failed -> state.copy(
            phase = StorePhaseV2.Error,
            rows = emptyList(),
            error = event.message,
            loadingMore = false,
            pageError = null,
            nextToken = null,
        ).reduction()

        is StoreEventV2.PageFailed -> state.copy(
            loadingMore = false,
            pageError = event.message,
        ).reduction()

        is StoreEventV2.Unavailable -> state.copy(
            phase = StorePhaseV2.Unavailable,
            rows = emptyList(),
            error = null,
            reason = event.reason,
            loadingMore = false,
            pageError = null,
            nextToken = null,
        ).reduction()

        is StoreEventV2.Unknown -> state.copy(
            phase = StorePhaseV2.Unknown,
            rows = emptyList(),
            error = null,
            reason = event.reason,
            loadingMore = false,
            pageError = null,
            nextToken = null,
        ).reduction()

        is StoreEventV2.Unsupported -> state.copy(
            phase = StorePhaseV2.Unsupported,
            rows = emptyList(),
            error = null,
            reason = event.reason,
            loadingMore = false,
            pageError = null,
            nextToken = null,
        ).reduction()

        is StoreEventV2.OpenProduct -> state.reduction(
            StoreEffectV2.OpenProduct(event.productId),
        )
    }

    private fun reload(
        state: StoreStateV2,
        debounce: Boolean = false,
    ): StoreReductionV2 = state.copy(
        phase = StorePhaseV2.Checking,
        rows = emptyList(),
        error = null,
        reason = null,
        pageError = null,
        loadingMore = false,
        nextToken = null,
    ).reduction(
        StoreEffectV2.Load(
            sourceId = state.sourceId,
            categoryId = state.selectedCategoryId,
            search = state.search.trim(),
            sort = state.sort,
            inStockOnly = state.inStockOnly,
            token = null,
            debounce = debounce,
        ),
    )

    private fun loadMore(state: StoreStateV2): StoreReductionV2 {
        val token = state.nextToken ?: return state.reduction()
        // A second tap while the page is in flight would request the same token twice and
        // duplicate the whole page.
        if (state.loadingMore) return state.reduction()
        if (state.phase != StorePhaseV2.Ready) return state.reduction()
        return state.copy(loadingMore = true, pageError = null).reduction(
            StoreEffectV2.Load(
                sourceId = state.sourceId,
                categoryId = state.selectedCategoryId,
                search = state.search.trim(),
                sort = state.sort,
                inStockOnly = state.inStockOnly,
                token = token,
            ),
        )
    }

    private fun StoreStateV2.reduction(
        vararg effects: StoreEffectV2,
    ): StoreReductionV2 = StoreReductionV2(this, effects.toList())
}
