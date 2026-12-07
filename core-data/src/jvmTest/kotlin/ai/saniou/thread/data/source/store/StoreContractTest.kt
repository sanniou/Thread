package ai.saniou.thread.data.source.store

import ai.saniou.thread.data.contract.ConnectorContractHarness
import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.ktorfitContract
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.source.StoreAvailability
import ai.saniou.thread.domain.source.StorePaymentUrl
import ai.saniou.thread.domain.source.StoreSort
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 商城契约测试。
 *
 * 路由与响应形状对着参考客户端
 * `CFluxDo/lib/services/ld_store/ld_store_shop_service.dart` 的匿名可读部分，并用
 * 2026-12-07 对 `api2.ldspro.qzz.io` 的实测响应体裁剪成夹具。两条实测事实决定了
 * 这里的断言：
 *
 * 1. `external-link` 对没有外链的商品返回 **200 + `success:false`**，所以"HTTP 成功"
 *    不等于"拿到了支付地址"。
 * 2. 商品 id 在同一个列表里既有数字也有 UUID，字段是 snake_case。
 */
class StoreContractTest {

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        ktorfitContract(*exchanges)

    private val KtorfitContract.api: StoreApi
        get() = ktorfit.createStoreApi()

    private fun KtorfitContract.connector() =
        StoreConnectorImpl(api = api, sourceId = "ldstore", sourceType = SourceType.DISCOURSE)

    private val categoriesBody = """
        {"success":true,"data":{"categories":[
          {"id":2,"name":"公益站","icon":"💻","is_system":true,"sort_order":2,"product_count":131},
          {"id":4,"name":"咨询","product_count":45}
        ]}}
    """.trimIndent()

    private val productsBody = """
        {"success":true,"data":{
          "products":[
            {"id":13376,"name":"公益站月卡","description":"一个月","price":"120.00",
             "final_price":"99.00","image_url":"https://img.test/a.png","category_id":2,
             "category_name":"公益站","stock":7,"sold_count":31,"product_type":"cdk",
             "seller_name":"店主","availableStock":7},
            {"id":"cc40d614-87fe-44a7-935f-b69eb732dea7","name":"面经盲盒",
             "description":"随机一份","final_price":"10.00","product_type":"normal"}
          ],
          "pagination":{"total":224,"page":1,"pageSize":20,"totalPages":12}
        }}
    """.trimIndent()

    @Test
    fun categoriesAreReadFromTheDocumentedRoute() = runBlocking {
        contract(FixtureExchange(HttpMethod.Get, "/api/shop/categories", 200, body = categoriesBody))
            .use { fixture ->
                val result = fixture.connector().categories()

                val categories = result.getOrThrow()
                assertEquals(listOf("2", "4"), categories.map { it.id })
                assertEquals("公益站", categories[0].name)
                assertEquals("💻", categories[0].icon)
                assertEquals(131, categories[0].productCount)
                assertNull(categories[1].icon)
                assertEquals("/api/shop/categories", fixture.harness.requests.single().path)
            }
    }

    @Test
    fun theProbeAnswersAvailableOnlyOnASuccessfulRead() = runBlocking {
        contract(FixtureExchange(HttpMethod.Get, "/api/shop/categories", 200, body = categoriesBody))
            .use { fixture ->
                assertEquals(
                    StoreAvailability.Available,
                    fixture.connector().probe().getOrThrow(),
                )
            }
    }

    @Test
    fun aMissingStoreIsAbsentNotUnknown() = runBlocking {
        // 404 is the site saying "there is no shop here": hide the entry.
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/api/shop/categories",
                404,
                body = """{"code":"NOT_FOUND","message":"资源不存在或不可访问"}""",
            ),
        ).use { fixture ->
            val availability = fixture.connector().probe().getOrThrow()
            assertTrue(availability is StoreAvailability.Absent)
            assertEquals("资源不存在或不可访问", (availability as StoreAvailability.Absent).reason)
        }
    }

    @Test
    fun aMaintenanceWindowIsUnknownNotAbsent() = runBlocking {
        // 503 must not permanently hide the entry: the shop exists, it is just down.
        contract(FixtureExchange(HttpMethod.Get, "/api/shop/categories", 503, body = "{}"))
            .use { fixture ->
                val availability = fixture.connector().probe().getOrThrow()
                assertTrue(availability is StoreAvailability.Unknown)
            }
    }

    @Test
    fun aNetworkFailureIsUnknownNotAbsent() = runBlocking {
        // No scripted exchange: the harness answers 599, i.e. no usable response.
        contract().use { fixture ->
            val availability = fixture.connector().probe().getOrThrow()
            assertTrue(availability is StoreAvailability.Unknown)
        }
    }

    /**
     * 线上价格是 JSON **数字**（2026-12-07 实测 `"price":100,"final_price":80`）。
     *
     * 这条夹具是真实响应体裁剪出来的：只声明 `String?` 会让 kotlinx 直接拒绝整页，
     * 页面就只剩"读取商品失败" —— 一个把商城读成空白的缺陷。修法是把数字和字符串
     * 都读成**原文**，仍然不做任何数值换算。
     */
    @Test
    fun numericPricesOnTheWireAreReadAsTheirServerText() = runBlocking {
        val numericBody = """
            {"success":true,"data":{
              "products":[
                {"id":13376,"name":"公益Tailscale/Easytier中转站 100刀额度","price":100,
                 "discount":0.8,"final_price":80,"category_id":2,"category_name":"公益站",
                 "stock":7,"sold_count":93,"product_type":"cdk","seller_name":"DR.Cat"}
              ],
              "pagination":{"total":225,"page":1,"pageSize":20,"totalPages":12}
            }}
        """.trimIndent()
        contract(FixtureExchange(HttpMethod.Get, "/api/shop/products", 200, body = numericBody))
            .use { fixture ->
                val connector = fixture.connector()
                val page = connector.products(
                    categoryId = null,
                    search = "",
                    sort = StoreSort.Default,
                    inStockOnly = false,
                    request = connector.tokens().firstPage(),
                ).getOrThrow()

                val product = page.items.single()
                // 原文，不是 80.0 / 80.00 / ¥80：客户端的数字格式不是站点的事实。
                assertEquals("80", product.finalPrice)
                assertEquals("100", product.price)
                assertEquals(225L, page.totalItems)
            }
    }

    @Test
    fun theProductListSendsOneBasedPageAndTheSortParameters() = runBlocking {
        contract(FixtureExchange(HttpMethod.Get, "/api/shop/products", 200, body = productsBody))
            .use { fixture ->
                val connector = fixture.connector()
                val tokens = connector.tokens()

                val page = connector.products(
                    categoryId = "2",
                    search = "  月卡 ",
                    sort = StoreSort.PriceAsc,
                    inStockOnly = true,
                    request = tokens.firstPage(),
                ).getOrThrow()

                val request = fixture.harness.requests.single()
                val query = request.queryParameters().mapValues { it.value.single() }
                // `page=1` is the first page: the reference client passes `page` straight through.
                assertEquals("1", query["page"])
                assertEquals(tokens.pageSize.toString(), query["pageSize"])
                assertEquals("2", query["categoryId"])
                // The search term is trimmed once, in the adapter.
                assertEquals("月卡", query["search"])
                assertEquals("final_price", query["sortBy"])
                assertEquals("ASC", query["sortOrder"])
                assertEquals("true", query["inStock"])

                assertEquals(listOf("13376", "cc40d614-87fe-44a7-935f-b69eb732dea7"), page.items.map { it.id })
                assertEquals("99.00", page.items[0].finalPrice)
                assertEquals(7, page.items[0].stock)
                assertEquals(31, page.items[0].soldCount)
                assertEquals(224L, page.totalItems)
                assertTrue(page.hasMore)
            }
    }

    @Test
    fun anAnonymousBrowseOmitsTheOptionalFilters() = runBlocking {
        contract(FixtureExchange(HttpMethod.Get, "/api/shop/products", 200, body = productsBody))
            .use { fixture ->
                val connector = fixture.connector()
                connector.products(
                    categoryId = null,
                    search = "",
                    sort = StoreSort.Default,
                    inStockOnly = false,
                    request = connector.tokens().firstPage(),
                ).getOrThrow()

                val query = fixture.harness.requests.single().queryParameters()
                assertTrue("search" !in query)
                assertTrue("categoryId" !in query)
                assertTrue("inStock" !in query)
            }
    }

    @Test
    fun theLastPageReportsNoMore() = runBlocking {
        val lastPageBody = """
            {"success":true,"data":{"products":[],"pagination":{"total":40,"page":3,"pageSize":20}}}
        """.trimIndent()
        contract(FixtureExchange(HttpMethod.Get, "/api/shop/products", 200, body = lastPageBody))
            .use { fixture ->
                val connector = fixture.connector()
                val tokens = connector.tokens()
                val thirdPage = connector.products(
                    categoryId = null,
                    search = "",
                    sort = StoreSort.Default,
                    inStockOnly = false,
                    request = tokens.page(3),
                ).getOrThrow()

                assertEquals(3, thirdPage.pageIndex)
                assertNull(thirdPage.next)
            }
    }

    @Test
    fun aStaleTokenFromAnotherFilterIsRejected() = runBlocking<Unit> {
        contract(FixtureExchange(HttpMethod.Get, "/api/shop/products", 200, body = productsBody))
            .use { fixture ->
                val connector = fixture.connector()
                val priceToken = connector.products(
                    categoryId = null,
                    search = "",
                    sort = StoreSort.PriceAsc,
                    inStockOnly = false,
                    request = connector.tokens().firstPage(),
                ).getOrThrow().next

                assertNotNull(priceToken)
                // Reusing a PriceAsc token under the Sales sort would silently mix two
                // orderings into one list, so the fingerprint must reject it.
                assertFailsWith<Throwable> {
                    connector.products(
                        categoryId = null,
                        search = "",
                        sort = StoreSort.Sales,
                        inStockOnly = false,
                        request = connector.tokens().after(priceToken),
                    ).getOrThrow()
                }
            }
    }

    @Test
    fun productDetailCarriesTheServerReportedPurchaseFlag() = runBlocking {
        val body = """
            {"success":true,"data":{"product":{"id":13376,"name":"公益站月卡",
             "final_price":"99.00","stock":7,"canPurchase":true,"status":"ai_approved"}}}
        """.trimIndent()
        contract(FixtureExchange(HttpMethod.Get, "/api/shop/products/13376", 200, body = body))
            .use { fixture ->
                val detail = fixture.connector().product("13376").getOrThrow()

                assertEquals("公益站月卡", detail.summary.name)
                assertEquals(true, detail.canPurchase)
                assertEquals("/api/shop/products/13376", fixture.harness.requests.single().path)
            }
    }

    @Test
    fun aMissingProductIsAFailureNotAnEmptyDetail() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/api/shop/products/999999",
                404,
                body = """{"code":"NOT_FOUND","message":"资源不存在或不可访问"}""",
            ),
        ).use { fixture ->
            val result = fixture.connector().product("999999")

            assertTrue(result.isFailure)
            assertEquals("资源不存在或不可访问", result.exceptionOrNull()?.message)
        }
    }

    @Test
    fun aTwoHundredWithSuccessFalseIsAFailureNotAnEmptyProduct() = runBlocking {
        // The exact live shape: HTTP 200, business failure in the envelope.
        val body = """
            {"success":false,"data":{"product":null}}
        """.trimIndent()
        contract(FixtureExchange(HttpMethod.Get, "/api/shop/products/1", 200, body = body))
            .use { fixture ->
                val result = fixture.connector().product("1")

                assertTrue(result.isFailure)
                assertTrue(result.exceptionOrNull() is StoreException)
            }
    }

    @Test
    fun theExternalLinkIsReturnedVerbatimForTheCallerToValidate() = runBlocking {
        val body = """
            {"success":true,"data":{"paymentLink":"https://credit.linux.do/epay/pay/submit?trade_no=X"}}
        """.trimIndent()
        contract(
            FixtureExchange(HttpMethod.Get, "/api/shop/products/13376/external-link", 200, body = body),
        ).use { fixture ->
            val url = fixture.connector().externalPaymentUrl("13376").getOrThrow()

            // Verbatim on purpose: validation happens at open time.
            assertEquals("https://credit.linux.do/epay/pay/submit?trade_no=X", url)
            assertTrue(StorePaymentUrl.isTrusted(url))
        }
    }

    @Test
    fun anExternalLinkWithoutPaymentLinkFallsBackToUrl() = runBlocking {
        val body = """{"success":true,"data":{"url":"https://credit.linux.do/epay/pay/submit?trade_no=Y"}}"""
        contract(
            FixtureExchange(HttpMethod.Get, "/api/shop/products/13376/external-link", 200, body = body),
        ).use { fixture ->
            assertEquals(
                "https://credit.linux.do/epay/pay/submit?trade_no=Y",
                fixture.connector().externalPaymentUrl("13376").getOrThrow(),
            )
        }
    }

    @Test
    fun theLiveBusinessFailureOnTwoHundredIsNotReportedAsAPaymentUrl() = runBlocking {
        // Exactly what the live endpoint returns for a product without an external link:
        // 200 + success:false + UNSUPPORTED_PRODUCT_TYPE. Reporting this as success would
        // send the user to a payment page that does not exist.
        val body = """
            {"success":false,"error":{"code":"UNSUPPORTED_PRODUCT_TYPE",
             "message":"该商品没有外部链接","status":200}}
        """.trimIndent()
        contract(
            FixtureExchange(HttpMethod.Get, "/api/shop/products/13376/external-link", 200, body = body),
        ).use { fixture ->
            val result = fixture.connector().externalPaymentUrl("13376")

            assertTrue(result.isFailure)
            val error = result.exceptionOrNull() as StoreException
            assertEquals("该商品没有外部链接", error.message)
            assertEquals("UNSUPPORTED_PRODUCT_TYPE", error.code)
            assertEquals(false, error.isMaintenance)
        }
    }

    @Test
    fun anEmptyLinkPayloadIsAFailureNotAnEmptyString() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/api/shop/products/13376/external-link",
                200,
                body = """{"success":true,"data":{}}""",
            ),
        ).use { fixture ->
            val result = fixture.connector().externalPaymentUrl("13376")

            assertTrue(result.isFailure)
            // An empty string would look like "opened nothing" to the caller.
            assertTrue(result.exceptionOrNull()?.message?.isNotBlank() == true)
        }
    }

    @Test
    fun aMaintenanceResponseIsFlaggedSoTheUiCanSaySo() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/api/shop/categories",
                503,
                body = """{"message":"商城维护中"}""",
            ),
        ).use { fixture ->
            val result = fixture.connector().categories()

            assertTrue(result.isFailure)
            val error = result.exceptionOrNull() as StoreException
            assertEquals(true, error.isMaintenance)
            assertEquals(503, error.status)
        }
    }

    @Test
    fun anHtmlErrorBodyIsNotShownAsAMessage() = runBlocking {
        contract(
            FixtureExchange(
                HttpMethod.Get,
                "/api/shop/categories",
                403,
                body = "<!DOCTYPE html><html><body>Just a moment...</body></html>",
                contentType = io.ktor.http.ContentType.Text.Html,
            ),
        ).use { fixture ->
            val result = fixture.connector().categories()

            assertTrue(result.isFailure)
            val message = result.exceptionOrNull()?.message.orEmpty()
            // A Cloudflare interstitial is not a sentence: never surface the markup.
            assertTrue(!message.contains("<html"), "message was: $message")
        }
    }

    private fun StoreConnectorImpl.tokens() =
        ai.saniou.thread.data.paging.NumberedPageTokens(
            ai.saniou.thread.data.paging.PagingFamily.of("ldstore", SourceType.DISCOURSE),
            ai.saniou.thread.data.paging.PagingSurfaces.STORE,
            "fixture",
        )

    /**
     * A first-page request with the surface's own page size.
     *
     * `NumberedPageTokens.nativePageOf` rejects any other limit, so building the request
     * from the token object (instead of hardcoding 20) keeps this test honest if the
     * surface's page size ever changes.
     */
    private fun NumberedPageTokens.firstPage(): PageRequest =
        PageRequest(anchor = PageAnchor.Start, limit = pageSize, queryFingerprint = "fixture")

    private fun NumberedPageTokens.page(index: Int): PageRequest =
        PageRequest(anchor = PageAnchor.Index(index), limit = pageSize, queryFingerprint = "fixture")

    private fun NumberedPageTokens.after(token: PageToken): PageRequest =
        PageRequest(anchor = PageAnchor.After(token), limit = pageSize, queryFingerprint = "fixture")
}
