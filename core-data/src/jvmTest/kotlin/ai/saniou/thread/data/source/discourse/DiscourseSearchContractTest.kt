package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.cache.SqlDelightSourceCache
import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.discourseKtorfitContract
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.repository.SettingsRepositoryImpl
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.model.search.SearchFilters
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Discourse 搜索的线格式契约：排序与过滤是 `q` 里的查询令牌（不是参数），
 * 语义搜索是另一个端点，能力只能由真实探测提升。
 *
 * 参考：`CFluxDo/lib/services/discourse/_search.dart:27-36`（`/discourse-ai/embeddings/
 * semantic-search`）与 `CFluxDo/lib/models/search_filter.dart:145-190`（令牌顺序）。
 */
class DiscourseSearchContractTest {

    @Test
    fun searchSendsQPageAndTypeFilter() = runBlocking {
        contract(json("/search.json", searchResponse(listOf(1), more = true))).use { contract ->
            val source = contract.source()

            source.searchPage(
                query = "kotlin",
                spec = SearchSpec(typeFilter = SearchTypeFilter.POST),
                request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
            ).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("/search.json", request.path)
            val query = request.queryParameters()
            assertEquals(listOf("kotlin"), query["q"])
            assertEquals(listOf("post"), query["type_filter"])
            // Discourse search is 1-based: the first page is `page=1` on the wire.
            assertEquals(listOf("1"), query["page"])
        }
    }

    @Test
    fun sortAndFiltersBecomeQueryTokensInTheReferenceOrder() = runBlocking {
        contract(json("/search.json", searchResponse(listOf(1), more = false))).use { contract ->
            contract.source().searchPage(
                query = "kotlin",
                spec = SearchSpec(
                    sort = SearchSort.Likes,
                    filters = SearchFilters(
                        inTitle = true,
                        author = "sam",
                        categorySlug = "dev",
                        parentCategorySlug = "work",
                        tags = listOf("compose", "ui"),
                        status = "solved",
                        afterDate = "2026-01-02",
                        beforeDate = "2026-03-04",
                    ),
                ),
                request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
            ).getOrThrow()

            assertEquals(
                "kotlin in:title @sam #work:dev tags:compose tags:ui " +
                    "status:solved after:2026-01-02 before:2026-03-04 order:likes",
                contract.harness.requests.single().queryParameters()["q"]?.single(),
            )
        }
    }

    @Test
    fun relevanceSendsNoOrderToken() = runBlocking {
        contract(json("/search.json", searchResponse(listOf(1), more = false))).use { contract ->
            contract.source().searchPage(
                query = "kotlin",
                spec = SearchSpec(sort = SearchSort.Relevance),
                request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
            ).getOrThrow()

            assertEquals("kotlin", contract.harness.requests.single().queryParameters()["q"]?.single())
        }
    }

    @Test
    fun secondPageSendsTheNativePageNumber() = runBlocking {
        contract(
            json("/search.json", searchResponse(listOf(1), more = true)),
            json("/search.json", searchResponse(listOf(2), more = false)),
        ).use { contract ->
            val source = contract.source()
            val first = source.searchPage(
                query = "k",
                spec = SearchSpec(),
                request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
            ).getOrThrow()
            val token = assertNotNull(first.topics.next)

            source.searchPage(
                query = "k",
                spec = SearchSpec(),
                request = PageRequest(
                    anchor = PageAnchor.After(token),
                    limit = PAGE_SIZE,
                    queryFingerprint = "all",
                ),
            ).getOrThrow()

            // Discourse search is 1-based on the wire: page one is implicit, page two is `2`.
            assertEquals(listOf("2"), contract.harness.requests.last().queryParameters()["page"])
        }
    }

    @Test
    fun semanticSearchHitsThePluginEndpointWithTheSameQuery() = runBlocking {
        contract(
            json(
                "/discourse-ai/embeddings/semantic-search",
                searchResponse(listOf(7), more = false),
            ),
        ).use { contract ->
            val page = contract.source().searchPage(
                query = "async rust",
                spec = SearchSpec(
                    mode = SearchMode.Semantic,
                    filters = SearchFilters(tags = listOf("rust")),
                ),
                request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
            ).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("/discourse-ai/embeddings/semantic-search", request.path)
            assertEquals(
                listOf("async rust tags:rust"),
                request.queryParameters()["q"],
            )
            assertEquals(listOf("7"), page.topics.items.map { it.id })
            // Semantic search is single-page: no cursor is fabricated.
            assertNull(page.topics.next)
            assertFalse(page.topics.hasMore)
        }
    }

    @Test
    fun semanticSearchRefusesToPage() = runBlocking {
        contract(
            json(
                "/discourse-ai/embeddings/semantic-search",
                searchResponse(listOf(7), more = false),
            ),
        ).use { contract ->
            val source = contract.source()
            // A page-two request is rejected before any second request goes out.
            val error = assertFailsWith<UnsupportedOperationException> {
                source.searchPage(
                    query = "async",
                    spec = SearchSpec(mode = SearchMode.Semantic),
                    request = PageRequest(
                        anchor = PageAnchor.Index(2),
                        limit = PAGE_SIZE,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
            }

            assertTrue(error.message.orEmpty().contains("语义搜索不支持翻页"))
            assertTrue(contract.harness.requests.isEmpty())
        }
    }

    @Test
    fun semanticProbeReportsAbsenceOn404InsteadOfFailing() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/discourse-ai/embeddings/semantic-search",
                status = 404,
                body = """{"errors":["Not Found"]}""",
            ),
        ).use { contract ->
            val result = contract.source().probeSemanticSearch()

            assertTrue(result.isSuccess)
            assertFalse(result.getOrThrow(), "a 404 means the plugin is absent, not supported")
        }
    }

    @Test
    fun semanticProbeReportsPresenceOnSuccess() = runBlocking {
        contract(
            json("/discourse-ai/embeddings/semantic-search", searchResponse(listOf(1), more = false)),
        ).use { contract ->
            val source = contract.source()

            assertTrue(source.probeSemanticSearch().getOrThrow())
            // Cached: a second probe must not send another request.
            assertTrue(source.probeSemanticSearch().getOrThrow())
            assertEquals(1, contract.harness.requests.size)
        }
    }

    @Test
    fun tagAutocompleteSendsTheRealParameters() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/tags/filter/search",
                status = 200,
                body = """{"results":[{"name":"compose","count":3},{"name":"kotlin","count":1}]}""",
            ),
        ).use { contract ->
            val tags = contract.source()
                .searchTags(query = "co", limit = 5, categoryId = 12)
                .getOrThrow()

            val query = contract.harness.requests.single().queryParameters()
            assertEquals(listOf("co"), query["q"])
            assertEquals(listOf("5"), query["limit"])
            // The panel's category scope reaches the wire as the id, never as a slug.
            assertEquals(listOf("12"), query["categoryId"])
            assertEquals(listOf("compose", "kotlin"), tags)
        }
    }

    @Test
    fun mentionValidationSendsNamesAndMapsTheAnswer() = runBlocking {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/composer/mentions",
                status = 200,
                body = """{"valid":["sam"],"invalid":["nobody"],"groups":["staff"]}""",
            ),
        ).use { contract ->
            val check = contract.source().checkMentions(listOf("sam", "nobody")).getOrThrow()

            val query = contract.harness.requests.single().queryParameters()
            assertEquals(listOf("sam", "nobody"), query["names[]"])
            assertEquals(listOf("sam"), check.valid)
            assertEquals(listOf("nobody"), check.invalid)
        }
    }

    @Test
    fun topicsAreAuthoredByThePayloadUsersInsteadOfAnonymous() = runBlocking {
        // `users[]` rides in the same response; an empty map made every row render
        // `Anonymous` and its author id `Unknown`.
        val body = """
            {"topics":[{"id":11,"title":"Hit","slug":"hit","category_id":7,
              "posters":[{"user_id":42,"description":"Original Poster"}]}],
             "posts":[],"users":[{"id":42,"username":"alice","name":"Alice",
              "avatar_template":"/u/{size}.png"}],
             "categories":[],"tags":[],"posts_count":1,"more_full_page_results":false}
        """.trimIndent()
        contract(json("/search.json", body)).use { contract ->
            val page = contract.source().searchPageV2(
                query = "hit",
                spec = SearchSpec(),
                request = PageRequest(limit = 30, queryFingerprint = "hit"),
            ).getOrThrow()

            val topic = page.topics.items.single()
            assertEquals("alice", topic.author.id)
            assertEquals("Alice", topic.author.name)
        }
    }

    // ---- fixtures ----

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges)

    private fun KtorfitContract.source(): DiscourseSource {
        val api = ktorfit.createDiscourseApi()
        val database = TestDb().database
        val context = DiscourseConnectorContext(
            api = api,
            sourceId = SOURCE_ID,
            sourceName = SOURCE_NAME,
            baseUrl = BASE_URL,
        )
        return DiscourseSource(
            api = api,
            cache = SqlDelightSourceCache(database),
            db = database,
            settingsRepository = SettingsRepositoryImpl(database),
            feedConnector = DiscourseFeedConnector(context),
            connection = DiscourseConnectionConfig(
                sourceId = SOURCE_ID,
                displayName = SOURCE_NAME,
                baseUrl = BASE_URL,
                sourceType = SourceType.DISCOURSE,
            ),
        )
    }

    private fun json(path: String, body: String) =
        FixtureExchange(HttpMethod.Get, path, 200, body = body)

    private fun searchResponse(ids: List<Int>, more: Boolean): String {
        val topics = ids.joinToString(",") { id ->
            """{"id":$id,"title":"Hit $id","slug":"hit-$id","category_id":7}"""
        }
        return """{"topics":[$topics],"posts":[],"users":[],"categories":[],"tags":[],""" +
            """"posts_count":0,"more_full_page_results":$more}"""
    }

    private companion object {
        const val SOURCE_ID = "linuxdo"
        const val SOURCE_NAME = "LinuxDo"
        const val BASE_URL = "https://fixture.thread.test"
        const val PAGE_SIZE = 30
    }
}
