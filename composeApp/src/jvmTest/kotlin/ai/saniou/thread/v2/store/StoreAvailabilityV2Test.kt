package ai.saniou.thread.v2.store

import ai.saniou.thread.domain.source.StoreAvailability
import ai.saniou.thread.domain.source.StoreCategory
import ai.saniou.thread.domain.source.StoreProductDetail
import ai.saniou.thread.domain.source.StoreProductSummary
import ai.saniou.thread.domain.source.StoreSort
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 入口探测的三种结局各一条测试。
 *
 * 三条门（能力位 + 连接器 + `probe()`）里，前两条由 [StoreDependenciesV2.supported] 回答，
 * 第三条是这里的重点：`Absent` 隐藏入口，`Unknown` 保留入口并可重试，`Available` 才打开。
 * 把 `Unknown` 当成 `Absent` 会让一次网络抖动永久隐藏商城，这是本行最贵的错误。
 */
class StoreAvailabilityV2Test {

    @Test
    fun aSourceWithoutTheCapabilityOrConnectorHasNoEntry() = runTest {
        val port = RecordingPort(supported = false)
        val store = StoreAvailabilityStoreV2(port, this, "discourse")

        store.start()
        runCurrent()

        assertEquals(StoreEntryV2.Hidden, store.entry)
        assertNull(store.availability.value)
        // 没有能力位就不该发出任何探测请求。
        assertTrue(port.probes.isEmpty())
    }

    @Test
    fun anAvailableProbeOpensTheEntry() = runTest {
        val port = RecordingPort(availability = StoreAvailability.Available)
        val store = StoreAvailabilityStoreV2(port, this, "discourse")

        store.start()
        runCurrent()

        assertEquals(StoreEntryV2.Open, store.entry)
        assertEquals(listOf("discourse"), port.probes)
    }

    @Test
    fun anAbsentProbeHidesTheEntry() = runTest {
        val port = RecordingPort(availability = StoreAvailability.Absent("资源不存在或不可访问"))
        val store = StoreAvailabilityStoreV2(port, this, "discourse")

        store.start()
        runCurrent()

        assertEquals(StoreEntryV2.Hidden, store.entry)
        assertEquals(
            "资源不存在或不可访问",
            (store.availability.value as StoreAvailability.Absent).reason,
        )
    }

    @Test
    fun anUnknownProbeKeepsTheEntryWithARetry() = runTest {
        val port = RecordingPort(availability = StoreAvailability.Unknown("商城维护中"))
        val store = StoreAvailabilityStoreV2(port, this, "discourse")

        store.start()
        runCurrent()

        // 关键断言：维护中不等于没有商城，入口必须还在。
        assertEquals(StoreEntryV2.Retry, store.entry)
        assertEquals("商城维护中", (store.availability.value as StoreAvailability.Unknown).reason)
    }

    @Test
    fun retryingAnUnknownProbeCanResolveToOpen() = runTest {
        val port = RecordingPort(availability = StoreAvailability.Unknown("商城维护中"))
        val store = StoreAvailabilityStoreV2(port, this, "discourse")
        store.start()
        runCurrent()
        assertEquals(StoreEntryV2.Retry, store.entry)

        port.availability = StoreAvailability.Available
        store.retry()
        runCurrent()

        assertEquals(StoreEntryV2.Open, store.entry)
        assertEquals(2, port.probes.size)
    }

    @Test
    fun aThrowingProbeIsUnknownNotAbsent() = runTest {
        val port = RecordingPort(failure = IllegalStateException("timeout"))
        val store = StoreAvailabilityStoreV2(port, this, "discourse")

        store.start()
        runCurrent()

        // 读失败不是"没有商城"的证据。
        assertEquals(StoreEntryV2.Retry, store.entry)
        assertEquals("timeout", (store.availability.value as StoreAvailability.Unknown).reason)
    }

    @Test
    fun thePureRuleCoversEveryAvailability() = runTest {
        assertEquals(StoreEntryV2.Hidden, storeEntryV2(supported = false, availability = null))
        assertEquals(
            StoreEntryV2.Hidden,
            storeEntryV2(supported = false, availability = StoreAvailability.Available),
        )
        // 还在探测：结果出来前不渲染入口。
        assertEquals(StoreEntryV2.Hidden, storeEntryV2(supported = true, availability = null))
        assertEquals(
            StoreEntryV2.Hidden,
            storeEntryV2(supported = true, availability = StoreAvailability.Absent("404")),
        )
        assertEquals(
            StoreEntryV2.Retry,
            storeEntryV2(supported = true, availability = StoreAvailability.Unknown("503")),
        )
        assertEquals(
            StoreEntryV2.Open,
            storeEntryV2(supported = true, availability = StoreAvailability.Available),
        )
    }

    private class RecordingPort(
        private val supported: Boolean = true,
        var availability: StoreAvailability = StoreAvailability.Available,
        private val failure: Throwable? = null,
    ) : StoreDependenciesV2 {
        val probes = mutableListOf<String>()

        override fun supported(sourceId: String): Boolean = supported

        override suspend fun probe(sourceId: String): StoreAvailability {
            probes += sourceId
            failure?.let { throw it }
            return availability
        }

        override suspend fun categories(sourceId: String): Result<List<StoreCategory>> =
            Result.success(emptyList())

        override suspend fun products(
            sourceId: String,
            categoryId: String?,
            search: String,
            sort: StoreSort,
            inStockOnly: Boolean,
            token: String?,
        ): Result<StoreProductsPageV2> = Result.success(StoreProductsPageV2(emptyList()))

        override suspend fun product(
            sourceId: String,
            productId: String,
        ): Result<StoreProductDetail> = Result.failure(IllegalStateException("not used"))

        override suspend fun externalPaymentUrl(
            sourceId: String,
            productId: String,
        ): Result<String> = Result.failure(IllegalStateException("not used"))
    }
}

/**
 * 列表 store 的行为测试：探测失败不发商品请求、追加页令牌被原样回传、`Absent` 不进列表。
 *
 * 用假端口，所以它们证明的是"页面这一侧"的契约；路由形状由 `core-data` 的
 * `StoreContractTest` 用 MockEngine 钉住。
 */
class StoreBrowseStoreV2Test {

    @Test
    fun theUnavailablePortRefusesEveryRead() = runTest {
        val port = StoreDependenciesV2.Unavailable

        assertEquals(false, port.supported("discourse"))
        assertTrue(port.categories("discourse").isFailure)
        assertTrue(port.product("discourse", "1").isFailure)
        assertTrue(port.externalPaymentUrl("discourse", "1").isFailure)
        assertTrue(port.probe("discourse") is StoreAvailability.Absent)
    }

    @Test
    fun anUnsupportedSourceNeverSendsAProductRequest() = runTest {
        val port = BrowsePort(supported = false)
        val store = StoreBrowseStoreV2(port, this, StoreStateV2(sourceId = "discourse"))

        store.start()
        runCurrent()

        assertEquals(StorePhaseV2.Unsupported, store.state.value.phase)
        assertTrue(port.productCalls.isEmpty())
    }

    @Test
    fun anAbsentProbeStopsBeforeTheProductList() = runTest {
        val port = BrowsePort(availability = StoreAvailability.Absent("资源不存在或不可访问"))
        val store = StoreBrowseStoreV2(port, this, StoreStateV2(sourceId = "discourse"))

        store.start()
        runCurrent()

        assertEquals(StorePhaseV2.Unavailable, store.state.value.phase)
        assertEquals("资源不存在或不可访问", store.state.value.reason)
        // 站点说没有商城时不该再发商品请求。
        assertTrue(port.productCalls.isEmpty())
        assertTrue(port.categoryCalls.isEmpty())
    }

    @Test
    fun anUnknownProbeStopsBeforeTheProductList() = runTest {
        val port = BrowsePort(availability = StoreAvailability.Unknown("商城维护中"))
        val store = StoreBrowseStoreV2(port, this, StoreStateV2(sourceId = "discourse"))

        store.start()
        runCurrent()

        assertEquals(StorePhaseV2.Unknown, store.state.value.phase)
        assertTrue(port.productCalls.isEmpty())
    }

    @Test
    fun anAvailableProbeReadsCategoriesAndTheFirstPage() = runTest {
        val port = BrowsePort(
            availability = StoreAvailability.Available,
            pages = listOf(
                StoreProductsPageV2(
                    products = listOf(StoreProductSummary("13376", "公益站月卡", finalPrice = "99.00")),
                    nextToken = "server-token-2",
                    totalCount = 224,
                ),
            ),
            categories = listOf(StoreCategory("2", "公益站", productCount = 131)),
        )
        val store = StoreBrowseStoreV2(port, this, StoreStateV2(sourceId = "discourse"))

        store.start()
        runCurrent()

        assertEquals(StorePhaseV2.Ready, store.state.value.phase)
        assertEquals(listOf("公益站"), store.state.value.categories.map { it.name })
        assertEquals(listOf("13376"), store.state.value.rows.map { it.id })
        assertEquals("server-token-2", store.state.value.nextToken)
        assertEquals(224L, store.state.value.totalCount)
        // 追加页不该重新探测、也不该重读分类。
        store.dispatch(StoreEventV2.LoadMore)
        runCurrent()
        assertEquals(1, port.probes.size)
        assertEquals(1, port.categoryCalls.size)
    }

    @Test
    fun theStoreForwardsTheTokenItReceivedBack() = runTest {
        val port = BrowsePort(
            availability = StoreAvailability.Available,
            pages = listOf(
                StoreProductsPageV2(
                    products = listOf(StoreProductSummary("13376", "月卡")),
                    nextToken = "server-token-2",
                    totalCount = 2,
                ),
                StoreProductsPageV2(
                    products = listOf(StoreProductSummary("aa", "盲盒")),
                    nextToken = null,
                    totalCount = 2,
                ),
            ),
        )
        val store = StoreBrowseStoreV2(port, this, StoreStateV2(sourceId = "discourse"))

        store.start()
        runCurrent()
        store.dispatch(StoreEventV2.LoadMore)
        runCurrent()

        assertEquals(listOf(null, "server-token-2"), port.productCalls.map { it.token })
        assertEquals(listOf("13376", "aa"), store.state.value.rows.map { it.id })
        assertNull(store.state.value.nextToken)
    }

    @Test
    fun aFailedAppendKeepsTheRowsAndTheToken() = runTest {
        val port = BrowsePort(
            availability = StoreAvailability.Available,
            pages = listOf(
                StoreProductsPageV2(
                    products = listOf(StoreProductSummary("13376", "月卡")),
                    nextToken = "server-token-2",
                ),
            ),
            failAppend = true,
        )
        val store = StoreBrowseStoreV2(port, this, StoreStateV2(sourceId = "discourse"))

        store.start()
        runCurrent()
        store.dispatch(StoreEventV2.LoadMore)
        runCurrent()

        assertEquals(StorePhaseV2.Ready, store.state.value.phase)
        assertEquals(listOf("13376"), store.state.value.rows.map { it.id })
        assertEquals("server-token-2", store.state.value.nextToken)
        assertEquals("读取失败", store.state.value.pageError)
    }

    @Test
    fun aFailedCategoryReadIsAnErrorNotAnEmptyStore() = runTest {
        val port = BrowsePort(
            availability = StoreAvailability.Available,
            categoriesFailure = IllegalStateException("分类读取失败"),
        )
        val store = StoreBrowseStoreV2(port, this, StoreStateV2(sourceId = "discourse"))

        store.start()
        runCurrent()

        assertEquals(StorePhaseV2.Error, store.state.value.phase)
        assertEquals("分类读取失败", store.state.value.error)
        assertTrue(port.productCalls.isEmpty())
    }

    @Test
    fun aProbeThatThrowsIsUnknownNotAbsent() = runTest {
        val port = BrowsePort(probeFailure = IllegalStateException("timeout"))
        val store = StoreBrowseStoreV2(port, this, StoreStateV2(sourceId = "discourse"))

        store.start()
        runCurrent()

        assertEquals(StorePhaseV2.Unknown, store.state.value.phase)
        assertEquals("timeout", store.state.value.reason)
    }

    private class ProductCall(val categoryId: String?, val search: String, val token: String?)

    private class BrowsePort(
        private val supported: Boolean = true,
        private val availability: StoreAvailability = StoreAvailability.Available,
        private val pages: List<StoreProductsPageV2> = emptyList(),
        private val categories: List<StoreCategory> = emptyList(),
        private val categoriesFailure: Throwable? = null,
        private val probeFailure: Throwable? = null,
        private val failAppend: Boolean = false,
    ) : StoreDependenciesV2 {
        val probes = mutableListOf<String>()
        val categoryCalls = mutableListOf<String>()
        val productCalls = mutableListOf<ProductCall>()
        private var served = 0

        override fun supported(sourceId: String): Boolean = supported

        override suspend fun probe(sourceId: String): StoreAvailability {
            probes += sourceId
            probeFailure?.let { throw it }
            return availability
        }

        override suspend fun categories(sourceId: String): Result<List<StoreCategory>> {
            categoryCalls += sourceId
            categoriesFailure?.let { return Result.failure(it) }
            return Result.success(categories)
        }

        override suspend fun products(
            sourceId: String,
            categoryId: String?,
            search: String,
            sort: StoreSort,
            inStockOnly: Boolean,
            token: String?,
        ): Result<StoreProductsPageV2> {
            productCalls += ProductCall(categoryId, search, token)
            if (failAppend && token != null) {
                return Result.failure(IllegalStateException("读取失败"))
            }
            val page = pages.getOrNull(served) ?: StoreProductsPageV2(emptyList())
            served += 1
            return Result.success(page)
        }

        override suspend fun product(
            sourceId: String,
            productId: String,
        ): Result<StoreProductDetail> = Result.failure(IllegalStateException("not used"))

        override suspend fun externalPaymentUrl(
            sourceId: String,
            productId: String,
        ): Result<String> = Result.failure(IllegalStateException("not used"))
    }
}
