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
 * 支付地址的三种结局与详情 store 的行为。
 *
 * 这一组是整行里唯一"点错就丢钱"的地方：地址被政策拒绝时必须**什么都不打开**，
 * 而且必须把原因说出来。静默失败会让人以为支付页正在加载。
 */
class StorePaymentOutcomeV2Test {

    @Test
    fun aTrustedPaymentUrlIsOpenedVerbatim() {
        val url = "https://credit.linux.do/epay/pay/submit?trade_no=X"

        val outcome = storePaymentOutcomeV2(Result.success(url))

        assertEquals(StorePaymentOutcomeV2.Open(url), outcome)
    }

    @Test
    fun aLookalikeHostIsBlockedWithAReason() {
        val outcome = storePaymentOutcomeV2(
            Result.success("https://credit.linux.do.evil.com/epay/pay/submit"),
        )

        assertEquals(StorePaymentOutcomeV2.Blocked(StorePaymentBlockedReasonV2), outcome)
        assertTrue(StorePaymentBlockedReasonV2.contains("credit.linux.do"))
    }

    @Test
    fun aUserinfoTrickIsBlocked() {
        val outcome = storePaymentOutcomeV2(
            Result.success("https://credit.linux.do@evil.com/epay/pay/submit"),
        )

        assertTrue(outcome is StorePaymentOutcomeV2.Blocked)
    }

    @Test
    fun aNonHttpsUrlIsBlocked() {
        assertTrue(
            storePaymentOutcomeV2(Result.success("http://credit.linux.do/pay")) is
                StorePaymentOutcomeV2.Blocked,
        )
        assertTrue(
            storePaymentOutcomeV2(Result.success("javascript:alert(1)")) is
                StorePaymentOutcomeV2.Blocked,
        )
    }

    @Test
    fun aServerBusinessFailureIsAFailureWithItsOwnText() {
        // 线上真实形状：200 + success:false + UNSUPPORTED_PRODUCT_TYPE。
        val outcome = storePaymentOutcomeV2(
            Result.failure(IllegalStateException("该商品没有外部链接")),
        )

        assertEquals(StorePaymentOutcomeV2.Failed("该商品没有外部链接"), outcome)
    }

    @Test
    fun aFailureWithoutAMessageStillSaysSomething() {
        val outcome = storePaymentOutcomeV2(Result.failure(IllegalStateException()))

        assertEquals(StorePaymentOutcomeV2.Failed("读取支付地址失败"), outcome)
    }
}

/**
 * 详情 store：读详情、读支付地址、把结论写进 notice。
 *
 * 这里钉住三件事：服务端说不可购买时不发请求、地址被拒绝时不打开浏览器、
 * 地址合法时才交给浏览器并说明"已交给浏览器"。
 */
class StoreDetailStoreV2Test {

    @Test
    fun aBlockedPaymentUrlOpensNothingAndSaysWhy() = runTest {
        val port = DetailPort(link = "https://evil.example/pay")
        val store = StoreDetailStoreV2(port, this, "discourse", "13376")
        store.start()
        runCurrent()

        store.buy()
        runCurrent()

        // 关键：没有打开任何东西。
        assertTrue(port.opened.isEmpty())
        assertEquals(StorePaymentBlockedReasonV2, store.state.value.notice)
        assertEquals(true, store.state.value.noticeIsError)
    }

    @Test
    fun aTrustedPaymentUrlIsHandedToTheBrowser() = runTest {
        val url = "https://credit.linux.do/epay/pay/submit?trade_no=X"
        val port = DetailPort(link = url)
        val store = StoreDetailStoreV2(port, this, "discourse", "13376")
        store.start()
        runCurrent()

        store.buy()
        runCurrent()

        assertEquals(listOf(url), port.opened)
        assertEquals(false, store.state.value.noticeIsError)
        assertTrue(store.state.value.notice?.contains("浏览器") == true)
    }

    @Test
    fun aServerFailureIsShownAndOpensNothing() = runTest {
        val port = DetailPort(failure = IllegalStateException("该商品没有外部链接"))
        val store = StoreDetailStoreV2(port, this, "discourse", "13376")
        store.start()
        runCurrent()

        store.buy()
        runCurrent()

        assertTrue(port.opened.isEmpty())
        assertEquals("该商品没有外部链接", store.state.value.notice)
        assertEquals(true, store.state.value.noticeIsError)
    }

    @Test
    fun aServerSaidNotPurchasableSkipsTheRequestEntirely() = runTest {
        val port = DetailPort(canPurchase = false)
        val store = StoreDetailStoreV2(port, this, "discourse", "13376")
        store.start()
        runCurrent()

        store.buy()
        runCurrent()

        // 服务端已经说了不能买，再发一次请求只是多一个必然失败的往返。
        assertTrue(port.linkRequests.isEmpty())
        assertEquals(StoreCannotPurchaseReasonV2, store.state.value.notice)
    }

    @Test
    fun aFailedDetailIsAnErrorWithTheServerText() = runTest {
        val port = DetailPort(detailFailure = IllegalStateException("商品不存在或已下架"))
        val store = StoreDetailStoreV2(port, this, "discourse", "999999")
        store.start()
        runCurrent()

        assertEquals(StoreDetailPhaseV2.Error, store.state.value.phase)
        assertEquals("商品不存在或已下架", store.state.value.error)
        assertNull(store.state.value.detail)
    }

    @Test
    fun anUnsupportedSourceNeverReadsTheProduct() = runTest {
        val port = DetailPort(supported = false)
        val store = StoreDetailStoreV2(port, this, "forum", "1")
        store.start()
        runCurrent()

        assertEquals(StoreDetailPhaseV2.Unsupported, store.state.value.phase)
        assertTrue(port.detailRequests.isEmpty())
    }

    private class DetailPort(
        private val supported: Boolean = true,
        private val link: String = "https://credit.linux.do/epay/pay/submit?trade_no=X",
        private val canPurchase: Boolean? = true,
        private val failure: Throwable? = null,
        private val detailFailure: Throwable? = null,
    ) : StoreDependenciesV2 {
        val opened = mutableListOf<String>()
        val linkRequests = mutableListOf<String>()
        val detailRequests = mutableListOf<String>()

        override fun supported(sourceId: String): Boolean = supported

        override suspend fun probe(sourceId: String): StoreAvailability =
            StoreAvailability.Available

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
        ): Result<StoreProductDetail> {
            detailRequests += productId
            detailFailure?.let { return Result.failure(it) }
            return Result.success(
                StoreProductDetail(
                    summary = StoreProductSummary(
                        id = productId,
                        name = "公益站月卡",
                        finalPrice = "99.00",
                        price = "120.00",
                    ),
                    canPurchase = canPurchase,
                ),
            )
        }

        override suspend fun externalPaymentUrl(
            sourceId: String,
            productId: String,
        ): Result<String> {
            linkRequests += productId
            failure?.let { return Result.failure(it) }
            return Result.success(link)
        }

        override fun openInBrowser(url: String) {
            opened += url
        }
    }
}
