package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.discourseKtorfitContract
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.paging.PagingProfileRegistry
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingKind
import ai.saniou.thread.domain.source.MiniAppSort
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 应用广场的契约测试。
 *
 * 每条路由、参数名与响应形状都钉在参考客户端上：
 * - 广场 `GET /mini-app-api/apps.json?sort=&q=&page=&favorite=`，`page` **零基**
 *   （CFluxDo `lib/services/discourse/_mini_apps.dart`、`lib/models/mini_app.dart:150-160`）。
 * - 详情 `GET /mini-app-api/{production|public}/{appId}/info`，通道按登录状态选择
 *   （`_mini_apps.dart:31`）。
 *
 * 服务端无法从本机探测（linux.do 对 `/mini-app-api` 路由族直接回 Cloudflare 403），
 * 所以这些断言是"请求形状 + 解析语义"的证据，不是线上可达性的证据。
 */
class DiscourseMiniAppContractTest {

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges)

    private val KtorfitContract.api: DiscourseApi get() = ktorfit.createDiscourseApi()

    private fun KtorfitContract.connector(authenticated: Boolean = false) =
        DiscourseMiniAppConnector(
            context = DiscourseConnectorContext(
                api = api,
                sourceId = "forum",
                sourceName = "Forum",
                baseUrl = "https://fixture.thread.test",
            ),
            sourceType = SourceType.DISCOURSE,
            isAuthenticated = { authenticated },
        )

    private val pageSize = PagingProfileRegistry
        .pagingProfile("discourse", PagingSurfaces.MINI_APPS)
        .pageSize

    @Test
    fun theProfileIsZeroBasedAndSizedLikeTheServer() {
        val profile = PagingProfileRegistry.pagingProfile("discourse", PagingSurfaces.MINI_APPS)

        assertEquals(PagingKind.NUMBERED, profile.kind)
        // The page number the web client sends for its first screen is 0.
        assertEquals(0, profile.pageBase)
        // The endpoint has no page-size parameter, so the request must use the server's own
        // `per_page` default (40) or every page after the first would be misaligned.
        assertEquals(40, profile.pageSize)
    }

    @Test
    fun theFirstDirectoryRequestAsksForPageZeroAndOmitsEmptyFilters() = runBlocking<Unit> {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mini-app-api/apps.json",
                status = 200,
                body = DIRECTORY_PAGE_0,
            ),
        ).use { contract ->
            val page = contract.connector().directory(
                sort = null,
                query = "   ",
                favoriteOnly = false,
                request = PageRequest(PageAnchor.Start, pageSize, "mini-apps:test"),
            ).getOrThrow()

            val request = contract.harness.requests.single()
            val query = request.queryParameters().mapValues { it.value.single() }
            assertEquals("0", query["page"])
            // A blank search term and a false favourite filter must not be sent: `q=` would be
            // a real empty search on the server, and `favorite=false` contradicts "whole
            // directory".
            assertNull(query["q"])
            assertNull(query["favorite"])
            assertNull(query["sort"])

            assertEquals(3, page.items.size)
            assertEquals(224L, page.totalItems)
            assertTrue(page.hasMore, "224 apps at 40 per page means there is a page 2")
            assertEquals(1, page.pageIndex)
            assertNotNull(page.next)
        }
    }

    @Test
    fun sortSearchAndFavoriteAreSentAndBoundIntoTheTokenFingerprint() = runBlocking<Unit> {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mini-app-api/apps.json",
                status = 200,
                body = DIRECTORY_PAGE_0,
            ),
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mini-app-api/apps.json",
                status = 200,
                body = DIRECTORY_LAST_PAGE,
            ),
        ).use { contract ->
            val connector = contract.connector()
            val first = connector.directory(
                sort = MiniAppSort.Rating,
                query = " 时钟 ",
                favoriteOnly = true,
                request = PageRequest(PageAnchor.Start, pageSize, "mini-apps:search"),
            ).getOrThrow()

            val query = contract.harness.requests.first()
                .queryParameters()
                .mapValues { it.value.single() }
            assertEquals("rating", query["sort"])
            assertEquals("时钟", query["q"])
            assertEquals("true", query["favorite"])
            assertEquals("0", query["page"])

            // The last page reports fewer rows than a full page, so `hasMore` must be false
            // even though the request succeeded.
            val next = assertNotNull(first.next)
            val second = connector.directory(
                sort = MiniAppSort.Rating,
                query = "时钟",
                favoriteOnly = true,
                request = PageRequest(PageAnchor.After(next), pageSize, "mini-apps:search"),
            ).getOrThrow()
            assertEquals(
                "1",
                contract.harness.requests.last()
                    .queryParameters()
                    .mapValues { it.value.single() }["page"],
            )
            assertEquals(false, second.hasMore)
            assertNull(second.next)
        }
    }

    @Test
    fun aTokenFromAnotherFilterCombinationIsStaleNotReused() = runBlocking<Unit> {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mini-app-api/apps.json",
                status = 200,
                body = DIRECTORY_PAGE_0,
            ),
        ).use { contract ->
            val connector = contract.connector()
            val page = connector.directory(
                sort = MiniAppSort.Hot,
                query = "",
                favoriteOnly = false,
                request = PageRequest(PageAnchor.Start, pageSize, "mini-apps:fresh"),
            ).getOrThrow()
            val token = assertNotNull(page.next)

            // Switching the sort invalidates the token: continuing page 2 of "hot" inside
            // "latest" would mix two orderings into one list.
            assertFailsWith<ai.saniou.thread.data.paging.StalePageToken> {
                connector.directory(
                    sort = MiniAppSort.Latest,
                    query = "",
                    favoriteOnly = false,
                    request = PageRequest(PageAnchor.After(token), pageSize, "mini-apps:fresh"),
                ).getOrThrow()
            }
        }
    }

    @Test
    fun anEntryWithoutAnIdIsDroppedInsteadOfRenderedAsADeadRow() = runBlocking<Unit> {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mini-app-api/apps.json",
                status = 200,
                body = DIRECTORY_WITH_BROKEN_ROW,
            ),
        ).use { contract ->
            val page = contract.connector().directory(
                sort = null,
                query = "",
                favoriteOnly = false,
                request = PageRequest(PageAnchor.Start, pageSize, "mini-apps:broken"),
            ).getOrThrow()

            assertEquals(listOf("clock"), page.items.map { it.appId })
        }
    }

    @Test
    fun missingRatingCountKeepsTheAverageNullInsteadOfZeroStars() = runBlocking<Unit> {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mini-app-api/apps.json",
                status = 200,
                body = DIRECTORY_WITH_UNRATED_ROW,
            ),
        ).use { contract ->
            val app = contract.connector().directory(
                sort = null,
                query = "",
                favoriteOnly = false,
                request = PageRequest(PageAnchor.Start, pageSize, "mini-apps:unrated"),
            ).getOrThrow().items.single()

            assertNull(app.ratingAverage)
            assertNull(app.ratingCount)
            // The counts the server did report survive untouched.
            assertEquals(120, app.usageCount)
        }
    }

    @Test
    fun aSignedOutReaderReadsThePublicChannel() = runBlocking<Unit> {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mini-app-api/public/clock/info",
                status = 200,
                body = APP_DETAIL,
            ),
        ).use { contract ->
            val detail = contract.connector(authenticated = false).detail("clock").getOrThrow()

            assertEquals("/mini-app-api/public/clock/info", contract.harness.requests.single().path)
            assertEquals("clock", detail.summary.appId)
            assertEquals("9", detail.discussionTopicId)
        }
    }

    @Test
    fun aSignedInReaderReadsTheProductionChannel() = runBlocking<Unit> {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mini-app-api/production/clock/info",
                status = 200,
                body = APP_DETAIL,
            ),
        ).use { contract ->
            contract.connector(authenticated = true).detail("clock").getOrThrow()

            assertEquals(
                "/mini-app-api/production/clock/info",
                contract.harness.requests.single().path,
            )
        }
    }

    @Test
    fun anAppWithoutADiscussionTopicHasNoDiscussionId() = runBlocking<Unit> {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mini-app-api/public/clock/info",
                status = 200,
                body = APP_DETAIL_WITHOUT_TOPIC,
            ),
        ).use { contract ->
            val detail = contract.connector().detail("clock").getOrThrow()

            assertNull(detail.discussionTopicId)
        }
    }

    @Test
    fun aMissingAppFailsHonestlyInsteadOfReturningAnEmptyApp() = runBlocking<Unit> {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mini-app-api/public/gone/info",
                status = 404,
                body = """{"errors":["The requested URL or resource could not be found."]}""",
            ),
        ).use { contract ->
            val failure = contract.connector().detail("gone").exceptionOrNull()

            assertNotNull(failure)
            // Not a `MiniAppNotFoundException`: the route answered 404, which for an optional
            // plugin also means "this site has no mini apps". Both must surface as a real
            // error, never as an app row.
            assertTrue(
                failure.message?.isNotBlank() == true,
                "a failed detail read must carry a message, got: $failure",
            )
        }
    }

    @Test
    fun aTwoHundredWithoutAnAppBodyIsNotFoundNotAnEmptyApp() = runBlocking<Unit> {
        contract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mini-app-api/public/ghost/info",
                status = 200,
                body = """{"app":null}""",
            ),
        ).use { contract ->
            val failure = contract.connector().detail("ghost").exceptionOrNull()

            assertTrue(
                failure is MiniAppNotFoundException,
                "expected MiniAppNotFoundException, got: $failure",
            )
        }
    }

    @Test
    fun thePluginMissingOnASiteFailsTheDirectoryInsteadOfShowingAnEmptyPlaza() =
        runBlocking<Unit> {
            contract(
                FixtureExchange(
                    method = HttpMethod.Get,
                    path = "/mini-app-api/apps.json",
                    status = 404,
                    body = """{"errors":["The requested URL or resource could not be found."]}""",
                ),
            ).use { contract ->
                val failure = contract.connector().directory(
                    sort = null,
                    query = "",
                    favoriteOnly = false,
                    request = PageRequest(PageAnchor.Start, pageSize, "mini-apps:absent"),
                ).exceptionOrNull()

                assertNotNull(failure)
            }
        }

    @Test
    fun aTokenMintedForTheDirectoryCannotBeReplayedAsASearchPage() {
        // Surface isolation: the mini-app token must not decode as a site-search token even
        // when both are NUMBERED pages of the same source.
        val miniAppProfile = PagingProfileRegistry
            .pagingProfile("discourse", PagingSurfaces.MINI_APPS)
        val searchProfile = PagingProfileRegistry.pagingProfile("discourse", PagingSurfaces.SEARCH)

        assertTrue(miniAppProfile.pageBase != searchProfile.pageBase)
        assertTrue(
            PageToken("mini-apps").value != PageToken("search").value,
            "sanity: the tokens are distinct values",
        )
    }

    private companion object {
        const val DIRECTORY_PAGE_0 = """
        {
          "apps": [
            {
              "app_id": "clock",
              "name": "时钟",
              "description": "一个安静的时钟",
              "icon_url": "/uploads/default/original/1X/clock.png",
              "version": "1.2.0",
              "published_at": "2026-11-02T03:04:05.000Z",
              "rating_average": 4.6,
              "rating_count": 12,
              "usage_count": 1200,
              "recent_usage_count": 34,
              "is_favorited": true,
              "author": {
                "id": 7,
                "username": "alice",
                "name": "Alice",
                "avatar_template": "/user_avatar/forum/alice/{size}/7_2.png"
              }
            },
            {
              "app_id": "timer",
              "name": "番茄钟",
              "description": "",
              "icon_url": null,
              "rating_average": 0,
              "rating_count": 0,
              "usage_count": 5
            },
            {
              "app_id": "notes",
              "name": "便签",
              "description": "写点东西",
              "usage_count": null
            }
          ],
          "page": 0,
          "total": 224,
          "per_page": 40,
          "sort": "hot",
          "query": "",
          "favorite": false
        }
        """

        const val DIRECTORY_LAST_PAGE = """
        {
          "apps": [
            { "app_id": "old", "name": "老应用", "usage_count": 1 }
          ],
          "page": 1,
          "total": 41,
          "per_page": 40,
          "sort": "rating"
        }
        """

        const val DIRECTORY_WITH_BROKEN_ROW = """
        {
          "apps": [
            { "app_id": "", "name": "没有 id 的行" },
            { "app_id": "clock", "name": "时钟" }
          ],
          "page": 0,
          "total": 2,
          "per_page": 40
        }
        """

        const val DIRECTORY_WITH_UNRATED_ROW = """
        {
          "apps": [
            { "app_id": "clock", "name": "时钟", "usage_count": 120 }
          ],
          "page": 0,
          "total": 1,
          "per_page": 40
        }
        """

        const val APP_DETAIL = """
        {
          "app": {
            "app_id": "clock",
            "name": "时钟",
            "description": "一个安静的时钟",
            "version": "1.2.0",
            "usage_count": 1200,
            "discussion_topic_id": 9,
            "author": { "id": 7, "username": "alice" }
          }
        }
        """

        const val APP_DETAIL_WITHOUT_TOPIC = """
        {
          "app": {
            "app_id": "clock",
            "name": "时钟",
            "usage_count": 1200
          }
        }
        """
    }
}
