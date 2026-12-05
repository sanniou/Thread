package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.cache.SqlDelightSourceCache
import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.discourseKtorfitContract
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.pagingQueryFingerprint
import ai.saniou.thread.data.repository.SettingsRepositoryImpl
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingKind
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ai.saniou.thread.data.paging.PageTokenCodec
import ai.saniou.thread.data.paging.StalePageToken
import io.ktor.http.HttpMethod

/**
 * Wave 2 适配器契约：Discourse 实例在适配器内部完成零基/一基换算，
 * 返回的 `next`/`previous` 是 source 拥有的不透明令牌。
 *
 * 所有断言都跑在 MockEngine 上，请求的 `page` 查询参数被逐页固定，
 * 以证明页码基准没有泄漏到调用方。
 */
class DiscoursePagingAdapterTest {

    @Test
    fun channelPagesWalkThreePagesWithoutSkippingOrDuplicatingIds() = runBlocking {
        val query = "all"
        contract(
            json(HttpMethod.Get, "/c/7.json", topicList((1..30).toList(), more = true)),
            json(HttpMethod.Get, "/c/7.json", topicList((31..60).toList(), more = true)),
            json(HttpMethod.Get, "/c/7.json", topicList((61..90).toList(), more = false)),
        ).use { contract ->
            val source = contract.source()
            val seen = mutableListOf<String>()

            // native page 是零基：第一页不带 `page` 参数（等同于 page=0，但可被 URL 缓存）。
            val first = source.getChannelTopicsPage(
                channelId = CHANNEL_ID,
                request = PageRequest(limit = 30, queryFingerprint = query),
            ).getOrThrow()
            assertEquals(1, first.pageIndex)
            assertEquals(30, first.items.size)
            assertNull(first.previous)
            seen += first.items.map { it.id }

            val second = source.getChannelTopicsPage(
                channelId = CHANNEL_ID,
                request = PageRequest(
                    anchor = PageAnchor.After(requireNotNull(first.next)),
                    limit = 30,
                    queryFingerprint = query,
                ),
            ).getOrThrow()
            assertEquals(2, second.pageIndex)
            assertTrue(second.hasMore)
            seen += second.items.map { it.id }

            val third = source.getChannelTopicsPage(
                channelId = CHANNEL_ID,
                request = PageRequest(
                    anchor = PageAnchor.After(requireNotNull(second.next)),
                    limit = 30,
                    queryFingerprint = query,
                ),
            ).getOrThrow()
            assertEquals(3, third.pageIndex)
            assertFalse(third.hasMore)
            assertNull(third.next)
            seen += third.items.map { it.id }

            assertEquals((1..90).map(Int::toString), seen)
            assertEquals(90, seen.toSet().size)

            // 第一页省略 `page`（零基首页），后续页才带页码。
            val pages = contract.harness.requests.map { it.queryParameters()["page"]?.single() }
            assertEquals(listOf(null, "1", "2"), pages)
            contract.harness.assertExhausted()
        }
    }

    @Test
    fun feedPagesAreZeroBasedAndStopWhenMoreTopicsUrlIsAbsent() = runBlocking {
        contract(
            json(HttpMethod.Get, "/latest.json", topicList((1..30).toList(), more = true)),
            json(HttpMethod.Get, "/latest.json", topicList((31..40).toList(), more = false)),
        ).use { contract ->
            val source = contract.source()

            val first = source.getFeedPageV2(
                PageRequest(limit = 30, queryFingerprint = "all"),
                FeedRequest(),
            ).getOrThrow()
            val second = source.getFeedPageV2(
                PageRequest(
                    anchor = PageAnchor.After(requireNotNull(first.next)),
                    limit = 30,
                    queryFingerprint = "all",
                ),
                FeedRequest(),
            ).getOrThrow()

            assertTrue(first.hasMore)
            assertFalse(second.hasMore)
            assertNull(second.next)

            val pages = contract.harness.requests.map { it.queryParameters()["page"]?.single() }
            assertEquals(listOf(null, "1"), pages)
        }
    }

    @Test
    fun commentsAreOneBasedAndAnExactlyFullLastPageHasNoNextToken() = runBlocking {
        // posts_count = 40，每页 20 楼 => 恰好两页；第二页满页但不是“还有更多”。
        contract(
            json(HttpMethod.Get, "/t/42.json", topicWithPosts(postsCount = 40, floors = 1..20)),
            json(HttpMethod.Get, "/t/42.json", topicWithPosts(postsCount = 40, floors = 21..40)),
        ).use { contract ->
            val source = contract.source()

            val first = source.getTopicCommentsPage(
                threadId = "42",
                isPoOnly = false,
                isReverse = false,
                request = PageRequest(limit = 20, queryFingerprint = "po:0;rev:0"),
            ).getOrThrow()
            assertEquals(1, first.pageIndex)
            // `posts_count` 包含主帖；`items` 不包含，所以回复条数要减 1。
            assertEquals(39L, first.totalItems, "posts_count is a row count and includes the OP")
            assertEquals(2L, first.totalPages)
            assertEquals(19, first.items.size, "floor 1 is the topic header, not a comment")

            val second = source.getTopicCommentsPage(
                threadId = "42",
                isPoOnly = false,
                isReverse = false,
                request = PageRequest(
                    anchor = PageAnchor.After(requireNotNull(first.next)),
                    limit = 20,
                    queryFingerprint = "po:0;rev:0",
                ),
            ).getOrThrow()
            assertEquals(2, second.pageIndex)
            assertEquals(20, second.items.size)
            assertFalse(second.hasMore, "an exactly full last page must not fabricate a next token")
            assertNull(second.next)
            assertEquals(2, contract.harness.requests.size)
        }
    }

    @Test
    fun theLegacyChannelCursorDoesNotTreatAFullPageAsMore() = runBlocking {
        // 旧 Pager 路径与 v2 必须同一口径：满页不是"还有更多"的证据，
        // 只有 `more_topics_url` 才是。否则旧路径会一直续页到空页为止。
        contract(
            json(HttpMethod.Get, "/latest.json", topicList(ids = (1..30).toList(), more = false)),
        ).use { contract ->
            val result = contract.source()
                .getChannelTopics(channelId = "latest", cursor = null, isTimeline = true)
                .getOrThrow()

            assertEquals(30, result.data.size)
            assertNull(result.nextCursor, "a full page without more_topics_url has no next page")
        }
    }

    @Test
    fun theLegacyCommentCursorUsesTheServerReplyTotalNotThePageLength() = runBlocking {
        // posts_count = 20（1 主帖 + 19 回复），页大小 20 => 只有一页。
        // 旧实现只看"这一页非空"，会给出一个指向空页的 nextCursor。
        contract(
            json(HttpMethod.Get, "/t/42.json", topicWithPosts(postsCount = 20, floors = 1..20)),
        ).use { contract ->
            val result = contract.source()
                .getTopicComments(
                    threadId = "42",
                    cursor = null,
                    isPoOnly = false,
                    isReverse = false,
                )
                .getOrThrow()

            assertEquals(19, result.data.size)
            assertNull(result.nextCursor, "19 replies fit in one page; there is no page 2")
        }
    }

    @Test
    fun poOnlyDoesNotClaimAServerTotalBecauseTheFilterIsClientSide() = runBlocking {
        // Discourse 的 `/t/{id}.json` 没有按楼主分页的参数：适配器拉整页后自己过滤，
        // 所以 `posts_count` 不再等于本页实际条数的总体，不能当作 poOnly 的总数。
        contract(
            json(HttpMethod.Get, "/t/42.json", topicWithPosts(postsCount = 40, floors = 1..20)),
        ).use { contract ->
            val source = contract.source()

            val page = source.getTopicCommentsPage(
                threadId = "42",
                isPoOnly = true,
                isReverse = false,
                request = PageRequest(limit = 20, queryFingerprint = "po:1;rev:0"),
            ).getOrThrow()

            // floor 1 是主帖（不从回复列表渲染），其余楼层全是 bob，所以 poOnly 下这页为空。
            assertTrue(page.items.isEmpty())
            assertNull(page.totalItems, "posts_count counts every author, not the OP")
            assertNull(page.totalPages, "a client-side filter cannot declare a page total")
        }
    }

    @Test
    fun commentsRequestTheOneBasedPageNumberOfTheToken() = runBlocking {
        contract(
            json(HttpMethod.Get, "/t/42.json", topicWithPosts(postsCount = 60, floors = 1..20)),
            json(HttpMethod.Get, "/t/42.json", topicWithPosts(postsCount = 60, floors = 21..40)),
        ).use { contract ->
            val source = contract.source()
            val first = source.getTopicCommentsPage(
                threadId = "42",
                isPoOnly = false,
                isReverse = false,
                request = PageRequest(limit = 20, queryFingerprint = "all"),
            ).getOrThrow()
            source.getTopicCommentsPage(
                threadId = "42",
                isPoOnly = false,
                isReverse = false,
                request = PageRequest(
                    anchor = PageAnchor.After(requireNotNull(first.next)),
                    limit = 20,
                    queryFingerprint = "all",
                ),
            ).getOrThrow()

            assertEquals(
                listOf("1", "2"),
                contract.harness.requests.map { it.queryParameters()["page"]?.single() },
            )
        }
    }

    @Test
    fun searchPagesAreOneBasedAndUseTheServerMoreFlag() = runBlocking {
        contract(
            json(HttpMethod.Get, "/search.json", searchResponse((1..30).toList(), more = true)),
            json(HttpMethod.Get, "/search.json", searchResponse((31..35).toList(), more = false)),
        ).use { contract ->
            val source = contract.source()
            val query = pagingQueryFingerprint("kw" to "ktor", "type" to "topic")

            val first = source.getSearchPage(
                query = "ktor",
                typeFilter = ai.saniou.thread.domain.model.search.SearchTypeFilter.TOPIC,
                request = PageRequest(limit = 30, queryFingerprint = query),
            ).getOrThrow()
            val second = source.getSearchPage(
                query = "ktor",
                typeFilter = ai.saniou.thread.domain.model.search.SearchTypeFilter.TOPIC,
                request = PageRequest(
                    anchor = PageAnchor.After(requireNotNull(first.next)),
                    limit = 30,
                    queryFingerprint = query,
                ),
            ).getOrThrow()

            assertTrue(first.hasMore)
            assertFalse(second.hasMore)
            assertEquals(
                listOf("1", "2"),
                contract.harness.requests.map { it.queryParameters()["page"]?.single() },
            )
            assertEquals(
                listOf("topic", "topic"),
                contract.harness.requests.map { it.queryParameters()["type_filter"]?.single() },
            )
        }
    }

    @Test
    fun aTokenFromAnotherQueryIsRejectedAsStale() = runBlocking {
        contract(
            json(HttpMethod.Get, "/c/7.json", topicList((1..30).toList(), more = true)),
        ).use { contract ->
            val source = contract.source()
            val first = source.getChannelTopicsPage(
                channelId = CHANNEL_ID,
                request = PageRequest(limit = 30, queryFingerprint = "sort:latest"),
            ).getOrThrow()
            val token = requireNotNull(first.next)

            val error = assertFailsWith<StalePageToken> {
                source.getChannelTopicsPage(
                    channelId = CHANNEL_ID,
                    request = PageRequest(
                        anchor = PageAnchor.After(token),
                        limit = 30,
                        queryFingerprint = "sort:hot",
                    ),
                ).getOrThrow()
            }
            assertTrue(error.message.orEmpty().contains("query mismatch"))
        }
    }

    @Test
    fun aTokenFromAnotherChannelOfTheSameSourceIsRejectedAsStale() = runBlocking {
        contract(
            json(HttpMethod.Get, "/c/7.json", topicList((1..30).toList(), more = true)),
        ).use { contract ->
            val source = contract.source()
            val first = source.getChannelTopicsPage(
                channelId = CHANNEL_ID,
                request = PageRequest(limit = 30, queryFingerprint = "all"),
            ).getOrThrow()

            // 同一个 source、同一份调用方指纹，只有 channel 不同：令牌不能跨实例复用，
            // 否则 channel 7 的第 2 页会被当成 channel 8 的第 2 页。
            assertFailsWith<StalePageToken> {
                source.getChannelTopicsPage(
                    channelId = "8",
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.next)),
                        limit = 30,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
            }
            assertEquals(1, contract.harness.requests.size)
        }
    }

    @Test
    fun tokensCarryTheInstanceIdSurfaceAndNativePage() = runBlocking {
        contract(
            json(HttpMethod.Get, "/c/7.json", topicList((1..30).toList(), more = true)),
        ).use { contract ->
            val source = contract.source()
            val page = source.getChannelTopicsPage(
                channelId = CHANNEL_ID,
                request = PageRequest(limit = 30, queryFingerprint = "all"),
            ).getOrThrow()

            val expectedQuery = pagingQueryFingerprint(
                PageRequest(limit = 30, queryFingerprint = "all"),
                "channel" to CHANNEL_ID,
            )
            val envelope = PageTokenCodec.decode(
                raw = requireNotNull(page.next).value,
                expectedSource = SOURCE_ID,
                expectedSurface = PagingSurfaces.CHANNEL,
                expectedQuery = expectedQuery,
            )
            assertEquals(PagingKind.NUMBERED, envelope.kind)
            // 令牌里是下一次请求的 native 页码（零基 + 1）。
            assertEquals("1", envelope.payload?.get("page").toString())

            // 实例 id 与家族不同：linuxdo 的令牌不能被另一个 Discourse 实例接受。
            val mismatch = assertFailsWith<ai.saniou.thread.data.paging.InvalidPageToken> {
                PageTokenCodec.decode(
                    raw = requireNotNull(page.next).value,
                    expectedSource = "meta",
                    expectedSurface = PagingSurfaces.CHANNEL,
                    expectedQuery = expectedQuery,
                )
            }
            assertTrue(mismatch.message.orEmpty().contains("source mismatch"))
        }
    }

    @Test
    fun postNumberJumpResolvesTheRequestedPostExactly() = runBlocking {
        contract(
            json(HttpMethod.Get, "/t/42.json", topicWithPosts(postsCount = 50, floors = 41..50)),
        ).use { contract ->
            val source = contract.source()

            val page = source.jump(
                threadId = "42",
                request = JumpRequest(JumpTarget.POST_NUMBER, 45),
            ).getOrThrow()

            val request = contract.harness.requests.single()
            assertEquals("45", request.queryParameters()["post_number"]?.single())
            // 精确跳楼不靠 UI 算页码：只带 post_number，服务端解析楼层。
            assertNull(request.queryParameters()["page"])

            assertTrue(page.items.any { it.floor == 45L }, "the focus post must be in the page")
            assertEquals(3, page.pageIndex, "50 posts / 20 per page => floor 45 is on page 3")
            assertFalse(page.hasMore)
            assertNull(page.next)
            assertEquals(49L, page.totalItems, "posts_count 50 includes the OP")
            assertEquals(3L, page.totalPages)
        }
    }

    @Test
    fun jumpCapabilityIsEnforcedFromTheDeclaredProfile() = runBlocking {
        contract().use { contract ->
            val source = contract.source()

            assertFailsWith<UnsupportedOperationException> {
                source.jump(
                    threadId = "42",
                    request = JumpRequest(JumpTarget.PAGE, 3),
                ).getOrThrow()
            }
            assertEquals(0, contract.harness.requests.size)
        }
    }

    // ---- fixtures ----

    private fun contract(vararg exchanges: FixtureExchange): KtorfitContract =
        discourseKtorfitContract(*exchanges)

    private fun KtorfitContract.source(): DiscourseSource {
        val api: DiscourseApi = ktorfit.createDiscourseApi()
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

    private fun json(method: HttpMethod, path: String, body: String) =
        FixtureExchange(method, path, 200, body = body)

    private fun topicList(ids: List<Int>, more: Boolean): String {
        val topics = ids.joinToString(",") { id ->
            """{"id":$id,"title":"Topic $id","posts_count":3,"reply_count":2,""" +
                """"created_at":"2026-07-16T08:00:00.000Z",""" +
                """"last_posted_at":"2026-07-16T09:00:00.000Z","category_id":7}"""
        }
        val moreTopicsUrl = if (more) ""","more_topics_url":"/latest?page=1"""" else ""
        return """{"users":[],"topic_list":{"can_create_topic":false$moreTopicsUrl,"topics":[$topics]}}"""
    }

    private fun searchResponse(ids: List<Int>, more: Boolean): String {
        val topics = ids.joinToString(",") { id ->
            """{"id":$id,"title":"Hit $id","slug":"hit-$id","category_id":7}"""
        }
        val moreFullPage = if (more) "true" else "false"
        return """{"topics":[$topics],"posts":[],"users":[],"categories":[],"tags":[],""" +
            """"posts_count":0,"more_full_page_results":$moreFullPage}"""
    }

    private fun topicWithPosts(postsCount: Int, floors: IntRange): String {
        val posts = floors.joinToString(",") { floor ->
            val author = if (floor == 1) "alice" else "bob"
            val replyTo = if (floor == 1) "null" else "1"
            """{"id":${100 + floor},"username":"$author","name":"$author",""" +
                """"avatar_template":"/avatar/{size}/9.png","cooked":"<p>post $floor</p>",""" +
                """"created_at":"2026-07-16T08:00:00.000Z","post_number":$floor,""" +
                """"reply_to_post_number":$replyTo,"topic_id":42}"""
        }
        return """{"id":42,"title":"Offline-first topic","slug":"offline-first",""" +
            """"posts_count":$postsCount,"reply_count":${postsCount - 1},""" +
            """"highest_post_number":$postsCount,"category_id":7,""" +
            """"created_at":"2026-07-16T08:00:00.000Z",""" +
            """"last_posted_at":"2026-07-16T12:00:00.000Z",""" +
            """"details":{"created_by":{"id":9,"username":"alice","name":"Alice",""" +
            """"avatar_template":"/avatar/{size}/9.png"}},""" +
            """"post_stream":{"posts":[$posts],"stream":[]}}"""
    }

    private companion object {
        const val SOURCE_ID = "linuxdo"
        const val SOURCE_NAME = "LinuxDo"
        const val BASE_URL = "https://fixture.thread.test"
        const val CHANNEL_ID = "7"
    }
}
