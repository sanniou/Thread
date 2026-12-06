package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.fixtureTiebaParameterProvider
import ai.saniou.thread.data.contract.ktorfitContract
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.tieba.remote.createAppHybridTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createMiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createOfficialProtobufTiebaApi
import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Tieba 远端搜索的**令牌翻页**契约（`GET mo/q/search/thread`）。
 *
 * 这是 §1.8 `search.remote` 那个“零行”缺陷的回归测试：适配器以前只会调
 * `ForumSearchConnector.search(ForumSearchRequest)`（Tieba 没实现，默认抛异常），
 * 于是 `supportsSearch = true` 却永远贡献 0 行。现在它走真实端点：
 *
 * - `pn` 一基，`rn` 显式页大小（`PagingProfileRegistry` 的 tieba/search = 20）；
 * - `st` 排序、`tt` 过滤来自 `SearchSpec`，只发声明过的值；
 * - `data.has_more == 1` 是唯一的续页信号（满页不是证据）；
 * - `searchUser` / `searchForum` 是单页端点，只在第一页附带，第二页不重复请求。
 */
class TiebaSearchAdapterTest {

    @Test
    fun firstPageRequestsTheRealSearchEndpointWithDeclaredParams() = runBlocking {
        TestDb().use { db ->
            contract(
                searchThread(page = 1, ids = listOf(101, 102), hasMore = 1),
                searchUser(),
                searchForum(),
            ).use { fixture ->
                val page = fixture.search(query = "kotlin")

                val request = fixture.contract.harness.requests.first()
                assertEquals("/mo/q/search/thread", request.path)
                val query = request.queryParameters()
                assertEquals(listOf("1"), query["pn"])
                assertEquals(listOf("20"), query["rn"])
                // Relevance → st=2, TOPIC → tt=1 (只发声明过的值).
                assertEquals(listOf("2"), query["st"])
                assertEquals(listOf("1"), query["tt"])
                assertEquals(listOf("kotlin"), query["word"])

                assertEquals(listOf("101", "102"), page.topics.items.map { it.id })
                assertNotNull(page.topics.next, "has_more=1 must mint a continuation token")
                assertEquals(1, page.users.size)
                assertEquals(1, page.channels.size)
                fixture.contract.harness.assertExhausted()
            }
        }
    }

    @Test
    fun secondPageUsesTheTokenAndDoesNotRefetchSinglePageEndpoints() = runBlocking {
        TestDb().use { db ->
            contract(
                searchThread(page = 1, ids = listOf(1), hasMore = 1),
                searchUser(),
                searchForum(),
                searchThread(page = 2, ids = listOf(2), hasMore = 0),
            ).use { fixture ->
                val first = fixture.search(query = "kotlin")
                val second = fixture.search(
                    query = "kotlin",
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.topics.next)),
                        limit = PAGE_SIZE,
                        queryFingerprint = "all",
                    ),
                )

                val requests = fixture.contract.harness.requests
                assertEquals(4, requests.size)
                // The continuation hits only the thread endpoint, with pn=2.
                assertEquals("/mo/q/search/thread", requests.last().path)
                assertEquals(listOf("2"), requests.last().queryParameters()["pn"])
                assertEquals(listOf("2"), second.topics.items.map { it.id })
                // has_more=0 is the only end signal; a full page is not.
                assertNull(second.topics.next)
                // Users/forums are single-page endpoints: page two must not repeat them.
                assertTrue(second.users.isEmpty())
                assertTrue(second.channels.isEmpty())
                assertEquals(
                    1,
                    requests.count { it.path == "/mo/q/search/user" },
                    "user search must not be re-requested on page two",
                )
                assertEquals(1, requests.count { it.path == "/mo/q/search/forum" })
                fixture.contract.harness.assertExhausted()
            }
        }
    }

    @Test
    fun cachedHitsAreReturnedInsteadOfZeroRows() = runBlocking {
        // The regression this whole adapter exists for: a query with real hits must not
        // come back empty just because the grouped connector is unimplemented.
        TestDb().use { db ->
            contract(
                searchThread(page = 1, ids = (1..20).toList(), hasMore = 1),
                searchUser(),
                searchForum(),
            ).use { fixture ->
                val page: SearchHitPage = fixture.search(query = "compose")

                assertEquals(20, page.topics.items.size)
                assertTrue(page.topics.items.isNotEmpty())
                assertTrue(page.topics.hasMore)
            }
        }
    }

    @Test
    fun sortAndTypeMapToWireValues() = runBlocking {
        TestDb().use { db ->
            contract(
                searchThread(page = 1, ids = listOf(1), hasMore = 0),
                searchThread(page = 1, ids = listOf(1), hasMore = 0),
                searchThread(page = 1, ids = listOf(1), hasMore = 0),
            ).use { fixture ->
                fixture.search(query = "k", spec = SearchSpec(sort = SearchSort.Latest))
                fixture.search(query = "k", spec = SearchSpec(sort = SearchSort.Oldest))
                fixture.search(
                    query = "k",
                    spec = SearchSpec(typeFilter = SearchTypeFilter.POST),
                )

                val queries = fixture.contract.harness.requests.map { it.queryParameters() }
                // Latest → st=1, Oldest → st=0（SearchThreadOrder NEW/OLD）。
                assertEquals(listOf("1"), queries[0]["st"])
                assertEquals(listOf("0"), queries[1]["st"])
                // POST → tt=2（主题 + 回复）。
                assertEquals(listOf("2"), queries[2]["tt"])
            }
        }
    }

    @Test
    fun unsupportedSortFailsInsteadOfSendingAFakeParameter() = runBlocking {
        TestDb().use { db ->
            contract().use { fixture ->
                val error = assertFailsWith<UnsupportedOperationException> {
                    fixture.search(query = "k", spec = SearchSpec(sort = SearchSort.Views))
                }

                assertTrue(error.message.orEmpty().contains("贴吧搜索不支持"))
                assertTrue(fixture.contract.harness.requests.isEmpty())
            }
        }
    }

    @Test
    fun inForumSearchSendsTheForumNameAndUsesServerTotals() = runBlocking {
        TestDb().use { db ->
            contract(
                FixtureExchange(
                    method = HttpMethod.Post,
                    path = "/c/s/searchpost",
                    status = 200,
                    body = """
                        {"page":{"page_size":20,"offset":0,"current_page":1,
                        "total_count":"42","total_page":"3","has_more":"1","has_prev":"0"},
                        "post_list":[{"tid":"900","pid":"9001","title":"吧内命中",
                        "content":"内容","time":"1700000000","fname":"测试吧",
                        "author":{"name":"u","name_show":"作者"}}]}
                    """.trimIndent(),
                ),
            ).use { fixture ->
                val page = fixture.source.searchChannelPage(
                    channelId = "42",
                    channelName = "测试吧",
                    query = "kotlin",
                    request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
                ).getOrThrow()

                val fields = fixture.contract.harness.requests.single().bodyText
                assertTrue(fields.contains("word=kotlin") || fields.contains("word=kotlin&"))
                assertTrue(fields.contains("kw=%E6%B5%8B%E8%AF%95%E5%90%A7") || fields.contains("kw=测试吧"))
                assertEquals(1, page.items.size)
                assertEquals(42L, page.totalItems)
                assertEquals(3L, page.totalPages)
                assertTrue(page.hasMore)
            }
        }
    }

    @Test
    fun tokenFromADifferentQueryIsRejected() = runBlocking {
        TestDb().use { db ->
            contract(
                searchThread(page = 1, ids = listOf(1), hasMore = 1),
                searchUser(),
                searchForum(),
            ).use { fixture ->
                val first = fixture.search(query = "kotlin")
                val token = requireNotNull(first.topics.next)

                val error = assertFailsWith<ai.saniou.thread.data.paging.StalePageToken> {
                    fixture.search(
                        query = "compose",
                        request = PageRequest(
                            anchor = PageAnchor.After(token),
                            limit = PAGE_SIZE,
                            queryFingerprint = "all",
                        ),
                    )
                }

                assertTrue(error.message.orEmpty().isNotBlank())
            }
        }
    }

    // ---- fixtures ----

    private class Fixture(
        val contract: KtorfitContract,
        val source: TiebaSource,
    ) : AutoCloseable {
        suspend fun search(
            query: String,
            spec: SearchSpec = SearchSpec(),
            request: PageRequest = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
        ): SearchHitPage = source.searchTopicsPage(query, spec, request).getOrThrow()

        override fun close() = contract.close()
    }

    private fun contract(vararg exchanges: FixtureExchange): Fixture {
        val contract = ktorfitContract(*exchanges)
        val provider = fixtureTiebaParameterProvider()
        val source = TiebaSource(
            officialProtobufTiebaApiV11 = contract.ktorfit.createOfficialProtobufTiebaApi(),
            officialProtobufTiebaApiV12 = contract.ktorfit.createOfficialProtobufTiebaApi(),
            database = TestDb().database,
            tiebaParameterProvider = provider,
            miniTiebaApi = contract.ktorfit.createMiniTiebaApi(),
            hybridSearchApi = { contract.ktorfit.createAppHybridTiebaApi() },
        )
        return Fixture(contract, source)
    }

    @Test
    fun searchRowsKeepTheirMediaAndUserEnrichment() = runBlocking {
        TestDb().use { db ->
            contract(
                searchThread(page = 1, ids = listOf(101), hasMore = 0),
                searchUser(),
                searchForum(),
            ).use { fixture ->
                val page = fixture.search(query = "kotlin")

                // The payload's `media[]` becomes a real thumbnail (search.media); before
                // this it was dropped and the row looked text-only next to the same thread
                // in the feed.
                val image = page.topics.items.single().images.single()
                assertEquals("https://img/big.jpg", image.originalUrl)
                assertEquals("https://img/small.jpg", image.thumbnailUrl)

                // `intro` is what the user endpoint reports; nothing is derived from fans.
                val user = page.users.single()
                assertEquals("签名", user.intro)
                assertNull(user.level)
            }
        }
    }

    @Test
    fun aVideoMediaBecomesAThumbnailWithAVideoExtension() = runBlocking {
        TestDb().use { db ->
            val videoThread = FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/search/thread",
                status = 200,
                body = """
                    {"no":0,"error":"","data":{"has_more":0,"current_page":1,"post_list":[
                    {"tid":"900","pid":"9000","title":"视频主题","content":"内容",
                    "time":"1700000000","modified_time":1700000000,"post_num":"1",
                    "like_num":"0","share_num":"0","forum_id":"42","forum_name":"测试吧",
                    "user":{"user_id":"7","user_name":"u","show_nickname":"作者","portrait":"p7"},
                    "type":0,"forum_info":{"forum_name":"测试吧","avatar":""},
                    "media":[{"type":"2","width":"1280","height":"720",
                    "vsrc":"https://v/play.mp4","vpic":"https://v/cover.jpg"}]}]}}
                """.trimIndent(),
            )
            contract(videoThread, searchUser(), searchForum()).use { fixture ->
                val image = fixture.search(query = "视频").topics.items.single().images.single()

                assertEquals("https://v/play.mp4", image.originalUrl)
                assertEquals("https://v/cover.jpg", image.thumbnailUrl)
                // The extension is what makes the row show a 视频 badge instead of a photo.
                assertEquals("mp4", image.extension)
            }
        }
    }

    private fun searchThread(page: Int, ids: List<Int>, hasMore: Int) = FixtureExchange(
        method = HttpMethod.Get,
        path = "/mo/q/search/thread",
        status = 200,
        body = """
            {"no":0,"error":"","data":{"has_more":$hasMore,"current_page":$page,
            "post_list":[${ids.joinToString(",") { threadJson(it) }}]}}
        """.trimIndent(),
    )

    private fun threadJson(id: Int): String =
        """{"tid":"$id","pid":"${id}00","title":"主题 $id","content":"内容 $id",
        "time":"1700000000","modified_time":1700000000,"post_num":"3","like_num":"1",
        "share_num":"0","forum_id":"42","forum_name":"测试吧",
        "user":{"user_id":"7","user_name":"u","show_nickname":"作者","portrait":"p7"},
        "type":0,"forum_info":{"forum_name":"测试吧","avatar":""},
        "media":[{"type":"3","width":"640","height":"480",
        "small_pic":"https://img/small.jpg","big_pic":"https://img/big.jpg"}]}"""

    private fun searchUser() = FixtureExchange(
        method = HttpMethod.Get,
        path = "/mo/q/search/user",
        status = 200,
        body = """
            {"no":0,"error":"","data":{"pn":1,"has_more":0,
            "exact_match":{"id":"7","name":"u","user_nickname":"u","show_nickname":"作者",
            "portrait":"p7","intro":"签名","fans_num":"9"},"fuzzy_match":[]}}
        """.trimIndent(),
    )

    private fun searchForum() = FixtureExchange(
        method = HttpMethod.Get,
        path = "/mo/q/search/forum",
        status = 200,
        body = """
            {"no":0,"error":"","data":{"has_more":0,
            "exact_match":{"forum_id":42,"forum_name":"测试吧","forum_name_show":"测试吧",
            "avatar":"","post_num":"10","concern_num":"2","intro":"吧简介"},
            "fuzzy_match":[]}}
        """.trimIndent(),
    )

    private companion object {
        const val PAGE_SIZE = 20
    }
}
