package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.StoreAvailability
import ai.saniou.thread.domain.source.StoreCategory
import ai.saniou.thread.domain.source.StoreConnector
import ai.saniou.thread.domain.source.StoreProductDetail
import ai.saniou.thread.domain.source.StoreProductSummary
import ai.saniou.thread.domain.source.StoreSort
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.v2.store.StoreUnsupportedExceptionV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 生产适配器的门与令牌契约。
 *
 * 这里钉住四件事：
 * 1. 能力位与连接器缺一不可（`supported` 是纯检查，不发请求）。
 * 2. 探测失败是 `Unknown`，不是 `Absent` —— 一次超时不能让入口永久消失。
 * 3. 续页令牌原样回传，且换了排序后旧令牌会被拒（查询指纹）。
 * 4. 支付地址原样返回，不在适配器里校验（校验必须发生在打开的那一刻）。
 */
class DomainStoreDependenciesV2Test {

    @Test
    fun supportedNeedsBothTheCapabilityAndTheConnector() = runTest {
        val connector = RecordingStoreConnector()

        assertTrue(dependencies(supportsStore = true, connector = connector).supported(SOURCE))
        assertFalse(dependencies(supportsStore = false, connector = connector).supported(SOURCE))
        assertFalse(dependencies(supportsStore = true, connector = null).supported(SOURCE))
        assertFalse(dependencies(supportsStore = true, connector = connector).supported("other"))
        assertFalse(dependencies(supportsStore = true, connector = connector).supported(""))
    }

    @Test
    fun anUnsupportedSourceFailsEveryReadWithoutCallingTheConnector() = runTest {
        val connector = RecordingStoreConnector()
        val port = dependencies(supportsStore = false, connector = connector)

        assertTrue(port.categories(SOURCE).exceptionOrNull() is StoreUnsupportedExceptionV2)
        assertTrue(
            port.products(SOURCE, null, "", StoreSort.Default, false, null)
                .exceptionOrNull() is StoreUnsupportedExceptionV2,
        )
        assertTrue(port.product(SOURCE, "1").exceptionOrNull() is StoreUnsupportedExceptionV2)
        assertTrue(
            port.externalPaymentUrl(SOURCE, "1")
                .exceptionOrNull() is StoreUnsupportedExceptionV2,
        )
        assertTrue(connector.calls.isEmpty())
    }

    @Test
    fun aProbeFailureIsUnknownNotAbsent() = runTest {
        val connector = RecordingStoreConnector(
            probeFailure = IllegalStateException("timeout"),
        )

        val availability = dependencies(supportsStore = true, connector = connector).probe(SOURCE)

        // 关键：读失败不是"没有商城"的证据。
        assertTrue(availability is StoreAvailability.Unknown)
        assertEquals("timeout", (availability as StoreAvailability.Unknown).reason)
    }

    @Test
    fun anAbsentProbeIsPassedThroughVerbatim() = runTest {
        val connector = RecordingStoreConnector(
            availability = StoreAvailability.Absent("资源不存在或不可访问"),
        )

        val availability = dependencies(supportsStore = true, connector = connector).probe(SOURCE)

        assertEquals("资源不存在或不可访问", (availability as StoreAvailability.Absent).reason)
    }

    @Test
    fun theFirstPageIsRequestedFromStart() = runTest {
        val connector = RecordingStoreConnector()
        val port = dependencies(supportsStore = true, connector = connector)

        port.products(SOURCE, "2", "  月卡 ", StoreSort.PriceAsc, true, token = null)
            .getOrThrow()

        val call = connector.calls.single()
        assertEquals("2", call.categoryId)
        assertEquals("月卡", call.search)
        assertEquals(StoreSort.PriceAsc, call.sort)
        assertEquals(true, call.inStockOnly)
        // 令牌不是页码：第一页由 `PageAnchor.Start` 表达。
        assertTrue(call.request.anchor is ai.saniou.thread.domain.paging.PageAnchor.Start)
    }

    @Test
    fun theTokenIsForwardedBackUnchanged() = runTest {
        val connector = RecordingStoreConnector()
        val port = dependencies(supportsStore = true, connector = connector)

        val first = port.products(SOURCE, null, "", StoreSort.Default, false, null).getOrThrow()
        val token = assertNotNull(first.nextToken)
        port.products(SOURCE, null, "", StoreSort.Default, false, token).getOrThrow()

        // 页面只回传它拿到的那个不透明令牌；它不做页码算术，适配器也不改写令牌。
        val anchor = connector.calls.last().request.anchor
        assertEquals(
            token,
            (anchor as ai.saniou.thread.domain.paging.PageAnchor.After).token.value,
        )
        assertEquals(2, connector.calls.size)
    }

    @Test
    fun aTokenFromAnotherSortIsRejected() = runTest {
        val connector = RecordingStoreConnector()
        val port = dependencies(supportsStore = true, connector = connector)

        val first = port.products(SOURCE, null, "", StoreSort.PriceAsc, false, null).getOrThrow()
        val token = assertNotNull(first.nextToken)

        // 换排序后用同一个令牌：查询指纹不同，必须判过期而不是接着翻页。
        val stale = port.products(SOURCE, null, "", StoreSort.Sales, false, token)

        // 换排序后令牌属于另一条查询：连接器判过期，适配器把失败原样交出去。
        assertTrue(stale.isFailure)
        assertTrue(connector.calls.size == 2)
    }

    @Test
    fun theServerTotalAndTokenAreCarriedThrough() = runTest {
        val connector = RecordingStoreConnector()
        val port = dependencies(supportsStore = true, connector = connector)

        val page = port.products(SOURCE, null, "", StoreSort.Default, false, null).getOrThrow()

        assertEquals(listOf("13376"), page.products.map { it.id })
        // 令牌是连接器自己编出来的那个，不是适配器发明的页码。
        val token = assertNotNull(page.nextToken)
        assertTrue(token.isNotBlank())
        assertTrue(token != "1" && token != "2", "a page number is not a token: $token")
        assertEquals(224L, page.totalCount)
    }

    @Test
    fun thePaymentUrlIsReturnedUnvalidated() = runTest {
        val connector = RecordingStoreConnector(link = "https://evil.example/pay")
        val port = dependencies(supportsStore = true, connector = connector)

        // 适配器不改写、不校验：校验发生在打开它的那一刻。
        assertEquals("https://evil.example/pay", port.externalPaymentUrl(SOURCE, "13376").getOrThrow())
    }

    @Test
    fun aBlankProductIdFailsWithoutCallingTheConnector() = runTest {
        val connector = RecordingStoreConnector()
        val port = dependencies(supportsStore = true, connector = connector)

        assertTrue(port.product(SOURCE, "  ").isFailure)
        assertTrue(port.externalPaymentUrl(SOURCE, "").isFailure)
        assertTrue(connector.calls.isEmpty())
    }

    @Test
    fun openingTheBrowserIsForwardedToTheHost() {
        val opened = mutableListOf<String>()
        val port = DomainStoreDependenciesV2(
            sourceRepository = TestSourceRepository(listOf(testSource(supportsStore = true))),
            registry = DefaultConnectorRegistry(
                sources = setOf(testSource(supportsStore = true)),
                storeConnectors = setOf(RecordingStoreConnector()),
            ),
            onOpenInBrowser = { opened += it },
        )

        port.openInBrowser("https://credit.linux.do/pay")

        assertEquals(listOf("https://credit.linux.do/pay"), opened)
    }

    private fun dependencies(
        supportsStore: Boolean,
        connector: StoreConnector?,
    ): DomainStoreDependenciesV2 {
        val source = testSource(supportsStore = supportsStore)
        val registry = DefaultConnectorRegistry(
            sources = setOf(source),
            storeConnectors = setOfNotNull(connector),
        )
        return DomainStoreDependenciesV2(
            sourceRepository = TestSourceRepository(listOf(source)),
            registry = registry,
        )
    }

    private fun testSource(supportsStore: Boolean): Source = object : Source {
        override val id: String = SOURCE
        override val name: String = "Discourse"
        override val isInitialized: Flow<Boolean> = flowOf(true)
        override val capabilities: SourceCapabilities = SourceCapabilities(
            supportsStore = supportsStore,
        )
        override val loginStrategy: LoginStrategy = LoginStrategy.Manual(
            title = "登录",
            description = "",
            fields = emptyList(),
        )

        override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())

        override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

        override suspend fun getChannelTopics(
            channelId: String,
            cursor: String?,
            isTimeline: Boolean,
        ): Result<PagedResult<Topic>> = Result.success(PagedResult(emptyList()))

        override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
            Result.failure(UnsupportedOperationException("not part of this adapter"))

        override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
    }

    private class ProductCall(
        val categoryId: String?,
        val search: String,
        val sort: StoreSort,
        val inStockOnly: Boolean,
        val request: PageRequest,
    )

    private class RecordingStoreConnector(
        override val sourceId: String = SOURCE,
        private val availability: StoreAvailability = StoreAvailability.Available,
        private val probeFailure: Throwable? = null,
        private val link: String = "https://credit.linux.do/epay/pay/submit?trade_no=X",
    ) : StoreConnector {
        val calls = mutableListOf<ProductCall>()

        override suspend fun probe(): Result<StoreAvailability> {
            probeFailure?.let { return Result.failure(it) }
            return Result.success(availability)
        }

        override suspend fun categories(): Result<List<StoreCategory>> =
            Result.success(listOf(StoreCategory("2", "公益站", productCount = 131)))

        override suspend fun products(
            categoryId: String?,
            search: String,
            sort: StoreSort,
            inStockOnly: Boolean,
            request: PageRequest,
        ): Result<Page<StoreProductSummary>> {
            calls += ProductCall(categoryId, search, sort, inStockOnly, request)
            // The adapter's own token object validates the request; a stale token throws here.
            val tokens = ai.saniou.thread.data.paging.ConnectorPageTokens(
                family = ai.saniou.thread.data.paging.PagingFamily.of(SOURCE, SourceType.DISCOURSE),
                surface = ai.saniou.thread.data.paging.PagingSurfaces.STORE,
                query = (request.queryFingerprint),
            )
            val nativePage = tokens.nativePageOf(request)
            return Result.success(
                tokens.page(
                    items = listOf(
                        StoreProductSummary(id = "13376", name = "公益站月卡", finalPrice = "99.00"),
                    ),
                    nativePage = nativePage,
                    hasMore = true,
                    totalItems = 224,
                ),
            )
        }

        override suspend fun product(productId: String): Result<StoreProductDetail> =
            Result.success(
                StoreProductDetail(
                    summary = StoreProductSummary(id = productId, name = "公益站月卡"),
                    canPurchase = true,
                ),
            )

        override suspend fun externalPaymentUrl(productId: String): Result<String> =
            Result.success(link)
    }

    private class TestSourceRepository(
        private val sources: List<Source>,
    ) : SourceRepository {
        override suspend fun getAggregatedFeed(
            page: Int,
            sourceIds: Set<String>?,
        ): Result<ai.saniou.thread.domain.model.feed.AggregatedFeedPage> =
            Result.success(ai.saniou.thread.domain.model.feed.AggregatedFeedPage(emptyList()))

        override fun getAvailableSources(): List<Source> = sources

        override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

        override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
    }

    private companion object {
        const val SOURCE = "discourse"
    }
}
