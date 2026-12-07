package ai.saniou.thread.v2.store

import ai.saniou.thread.domain.source.StoreCategory
import ai.saniou.thread.domain.source.StoreProductSummary
import ai.saniou.thread.domain.source.StoreSort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 商城 reducer 的规则测试。
 *
 * 这里锁住三件会让页面说谎的事：切换筛选后还接着用旧令牌、追加页失败把列表清空、
 * 以及重复商品进入网格。价格全程是服务端字符串，这里不做任何算术。
 */
class StoreReducerV2Test {

    private fun product(id: String, price: String = "99.00") = StoreProductSummary(
        id = id,
        name = "商品 $id",
        finalPrice = price,
    )

    private fun page(vararg ids: String, next: String? = null, total: Long? = null) =
        StoreProductsPageV2(
            products = ids.map { product(it) },
            nextToken = next,
            totalCount = total,
        )

    private fun ready() = StoreStateV2(
        sourceId = "discourse",
        phase = StorePhaseV2.Ready,
        categories = listOf(StoreCategory("2", "公益站")),
        rows = listOf(product("13376"), product("aa")),
        nextToken = "page-2",
        totalCount = 224,
    )

    @Test
    fun loadRequestsTheFirstPageWithTheCurrentFilters() {
        val reduction = StoreReducerV2.reduce(
            StoreStateV2(
                sourceId = "discourse",
                sort = StoreSort.Sales,
                search = "  月卡 ",
                inStockOnly = true,
                selectedCategoryId = "2",
            ),
            StoreEventV2.Load,
        )

        assertEquals(StorePhaseV2.Checking, reduction.state.phase)
        assertEquals(
            listOf(
                StoreEffectV2.Load(
                    sourceId = "discourse",
                    categoryId = "2",
                    // 搜索词只在这里 trim 一次：带空格是另一个查询，也是另一个令牌指纹。
                    search = "月卡",
                    sort = StoreSort.Sales,
                    inStockOnly = true,
                    token = null,
                ),
            ),
            reduction.effects,
        )
    }

    @Test
    fun changingTheSortDropsTheOldTokenAndReloads() {
        val reduction = StoreReducerV2.reduce(
            ready(),
            StoreEventV2.SortChanged(StoreSort.PriceAsc),
        )

        assertEquals(StoreSort.PriceAsc, reduction.state.sort)
        assertNull(reduction.state.nextToken)
        assertTrue(reduction.state.rows.isEmpty())
        assertEquals(
            StoreEffectV2.Load(
                sourceId = "discourse",
                categoryId = null,
                search = "",
                sort = StoreSort.PriceAsc,
                inStockOnly = false,
                token = null,
            ),
            reduction.effects.single(),
        )
    }

    @Test
    fun selectingTheSameSortDoesNothing() {
        val reduction = StoreReducerV2.reduce(ready(), StoreEventV2.SortChanged(StoreSort.Default))

        assertTrue(reduction.effects.isEmpty())
        assertEquals("page-2", reduction.state.nextToken)
    }

    @Test
    fun aSearchChangeIsDebouncedButACategoryTapIsNot() {
        val search = StoreReducerV2.reduce(ready(), StoreEventV2.SearchChanged("卡"))
        val category = StoreReducerV2.reduce(ready(), StoreEventV2.CategorySelected("2"))

        // 边打字边发请求：只有搜索触发的第一页防抖。
        assertEquals(true, (search.effects.single() as StoreEffectV2.Load).debounce)
        assertEquals(false, (category.effects.single() as StoreEffectV2.Load).debounce)
        assertEquals("2", category.state.selectedCategoryId)
    }

    @Test
    fun clearingFiltersKeepsTheSortAndReloads() {
        val state = ready().copy(
            search = "卡",
            inStockOnly = true,
            selectedCategoryId = "2",
            sort = StoreSort.PriceDesc,
        )

        val reduction = StoreReducerV2.reduce(state, StoreEventV2.ClearFilters)

        assertEquals("", reduction.state.search)
        assertNull(reduction.state.selectedCategoryId)
        assertEquals(false, reduction.state.inStockOnly)
        // 排序不是筛选：清除筛选不该偷偷改掉它。
        assertEquals(StoreSort.PriceDesc, reduction.state.sort)
        assertEquals(false, reduction.state.isFiltered)
    }

    @Test
    fun clearingFiltersWhenNothingIsFilteredDoesNothing() {
        val reduction = StoreReducerV2.reduce(ready(), StoreEventV2.ClearFilters)

        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aFailedAppendKeepsTheRowsAndTheToken() {
        val state = ready().copy(loadingMore = true)

        val reduction = StoreReducerV2.reduce(state, StoreEventV2.PageFailed("读取失败"))

        assertEquals(StorePhaseV2.Ready, reduction.state.phase)
        assertEquals(listOf("13376", "aa"), reduction.state.rows.map { it.id })
        // 令牌必须保留：清空等于把已经读到的页也算成没读到。
        assertEquals("page-2", reduction.state.nextToken)
        assertEquals("读取失败", reduction.state.pageError)
        assertEquals(false, reduction.state.loadingMore)
    }

    @Test
    fun aLoadedPageAppendsAndDeduplicatesById() {
        val state = ready().copy(loadingMore = true)

        val reduction = StoreReducerV2.reduce(
            state,
            StoreEventV2.PageLoaded(page("aa", "bb", next = "page-3")),
        )

        // 已经存在的行保持原位置，而不是跳到列表末尾。
        assertEquals(listOf("13376", "aa", "bb"), reduction.state.rows.map { it.id })
        assertEquals("page-3", reduction.state.nextToken)
        assertNull(reduction.state.pageError)
    }

    @Test
    fun loadMoreRefusesWithoutATokenOrWhileInFlight() {
        val noToken = StoreReducerV2.reduce(
            ready().copy(nextToken = null),
            StoreEventV2.LoadMore,
        )
        val inFlight = StoreReducerV2.reduce(
            ready().copy(loadingMore = true),
            StoreEventV2.LoadMore,
        )

        assertTrue(noToken.effects.isEmpty())
        assertTrue(inFlight.effects.isEmpty())
    }

    @Test
    fun loadMoreSendsTheTokenItWasGiven() {
        val reduction = StoreReducerV2.reduce(ready(), StoreEventV2.LoadMore)

        assertEquals(
            "page-2",
            (reduction.effects.single() as StoreEffectV2.Load).token,
        )
        assertEquals(true, reduction.state.loadingMore)
    }

    @Test
    fun aFailedFirstPageIsAnErrorNotAnEmptyStore() {
        val reduction = StoreReducerV2.reduce(ready(), StoreEventV2.Failed("读取商城失败"))

        assertEquals(StorePhaseV2.Error, reduction.state.phase)
        assertEquals("读取商城失败", reduction.state.error)
        assertTrue(reduction.state.rows.isEmpty())
    }

    @Test
    fun anAbsentProbeBecomesUnavailableWithItsReason() {
        val reduction = StoreReducerV2.reduce(
            ready(),
            StoreEventV2.Unavailable("资源不存在或不可访问"),
        )

        assertEquals(StorePhaseV2.Unavailable, reduction.state.phase)
        assertEquals("资源不存在或不可访问", reduction.state.reason)
        // 站点说没有商城时，残留的商品行必须消失。
        assertTrue(reduction.state.rows.isEmpty())
    }

    @Test
    fun anUnknownProbeKeepsTheRetryStateAndSaysWhy() {
        val reduction = StoreReducerV2.reduce(
            StoreStateV2(sourceId = "discourse", phase = StorePhaseV2.Checking),
            StoreEventV2.Unknown("商城维护中"),
        )

        assertEquals(StorePhaseV2.Unknown, reduction.state.phase)
        assertEquals("商城维护中", reduction.state.reason)
        // Unknown 不是"没有"：页面必须能重试。
        assertTrue(reduction.state.isEmpty.not())
    }

    @Test
    fun aLoadedPageCarriesCategoriesAndTheServerTotal() {
        val reduction = StoreReducerV2.reduce(
            StoreStateV2(sourceId = "discourse"),
            StoreEventV2.Loaded(
                categories = listOf(StoreCategory("2", "公益站", productCount = 131)),
                page = page("13376", next = "page-2", total = 224),
            ),
        )

        assertEquals(StorePhaseV2.Ready, reduction.state.phase)
        assertEquals(listOf("公益站"), reduction.state.categories.map { it.name })
        assertEquals(224L, reduction.state.totalCount)
        assertEquals("page-2", reduction.state.nextToken)
    }

    @Test
    fun theEmptyStateIsOnlyEmptyWhenNothingIsFilteredOut() {
        val empty = StoreStateV2(sourceId = "discourse", phase = StorePhaseV2.Ready)
        assertTrue(empty.isEmpty)
        assertEquals(false, empty.isFiltered)

        val filtered = empty.copy(search = "卡")
        assertTrue(filtered.isFiltered)
    }

    @Test
    fun openingAProductEmitsTheRouteEffectAndNeverFabricatesAnId() {
        val reduction = StoreReducerV2.reduce(ready(), StoreEventV2.OpenProduct("13376"))

        assertEquals(listOf(StoreEffectV2.OpenProduct("13376")), reduction.effects)
        // 打开商品不改变列表状态：返回后应当还是同一页。
        assertEquals(ready(), reduction.state)
    }
}
