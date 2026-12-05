package ai.saniou.thread.data.contract

import ai.saniou.thread.data.repository.InboxRepositoryImpl
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.tieba.TiebaForumRuleService
import ai.saniou.thread.data.source.tieba.TiebaInboxSync
import ai.saniou.thread.data.source.tieba.TiebaMapper
import ai.saniou.thread.data.source.tieba.TiebaSearchConnector
import ai.saniou.thread.data.source.tieba.TiebaSource
import ai.saniou.thread.data.source.tieba.TiebaTrendSource
import ai.saniou.thread.data.source.tieba.remote.createAppHybridTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createMiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createNewTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createOfficialProtobufTiebaApi
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendTab
import com.huanchengfly.tieba.post.api.models.protos.Error
import com.huanchengfly.tieba.post.api.models.protos.Page
import com.huanchengfly.tieba.post.api.models.protos.PbContent
import com.huanchengfly.tieba.post.api.models.protos.SubPostList
import com.huanchengfly.tieba.post.api.models.protos.ThreadInfo
import com.huanchengfly.tieba.post.api.models.protos.User
import com.huanchengfly.tieba.post.api.models.protos.forumRecommend.ForumRecommendRequest
import com.huanchengfly.tieba.post.api.models.protos.forumRecommend.ForumRecommendResponse
import com.huanchengfly.tieba.post.api.models.protos.forumRecommend.ForumRecommendResponseData
import com.huanchengfly.tieba.post.api.models.protos.forumRecommend.LikeForum
import com.huanchengfly.tieba.post.api.models.protos.forumRuleDetail.ForumRuleDetailRequest
import com.huanchengfly.tieba.post.api.models.protos.forumRuleDetail.ForumRuleDetailResponse
import com.huanchengfly.tieba.post.api.models.protos.forumRuleDetail.ForumRuleDetailResponseData
import com.huanchengfly.tieba.post.api.models.protos.hotThreadList.HotThreadListRequest
import com.huanchengfly.tieba.post.api.models.protos.hotThreadList.HotThreadListResponse
import com.huanchengfly.tieba.post.api.models.protos.pbFloor.PbFloorRequest
import com.huanchengfly.tieba.post.api.models.protos.pbFloor.PbFloorResponse
import com.huanchengfly.tieba.post.api.models.protos.pbFloor.PbFloorResponseData
import com.huanchengfly.tieba.post.api.models.protos.pbPage.PbPageRequest
import com.huanchengfly.tieba.post.api.models.protos.pbPage.PbPageResponse
import com.huanchengfly.tieba.post.api.models.protos.pbPage.PbPageResponseData
import com.huanchengfly.tieba.post.api.models.protos.personalized.PersonalizedRequest
import com.huanchengfly.tieba.post.api.models.protos.personalized.PersonalizedResponse
import com.huanchengfly.tieba.post.api.models.protos.personalized.PersonalizedResponseData
import com.huanchengfly.tieba.post.api.models.protos.topicList.TopicListRequest
import com.huanchengfly.tieba.post.api.models.protos.topicList.TopicListResponse
import com.huanchengfly.tieba.post.api.models.protos.userLike.ConcernData
import com.huanchengfly.tieba.post.api.models.protos.userLike.UserLikeRequest
import com.huanchengfly.tieba.post.api.models.protos.userLike.UserLikeResponse
import com.huanchengfly.tieba.post.api.models.protos.userLike.UserLikeResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Request-shape contract for the endpoints fixed by `docs/reference/api-audit-tieba.md`
 * (§3.1, §3.3, §3.4, §3.6, §3.7, §3.9, §3.10). Each test asserts the exact protobuf/query
 * field the reference client sends, so a future refactor cannot silently regress to the
 * all-zero or V11 shape that made these calls ineffective.
 */
class TiebaRequestShapeContractTest {

    // ---- §3.1 forumRecommend: the four flags must be explicit ----

    @Test
    fun fetchChannelsSendsLikeForumRecommendSortAndTopicFlags() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf(
                    "/c/f/forum/forumrecommend",
                    ForumRecommendResponse(
                        error = Error(error_code = 0),
                        data_ = ForumRecommendResponseData(
                            is_login = 1,
                            like_forum = listOf(
                                LikeForum(forum_id = 42, forum_name = "测试吧", avatar = "a"),
                            ),
                        ),
                    ),
                ),
            ).use { contract ->
                val source = contract.source(db)

                assertTrue(source.fetchChannels().isSuccess)
                assertEquals(1, db.database.channelQueries.getChannelsBySource("tieba").executeAsList().size)

                val recorded = contract.harness.requests.single()
                assertEquals("POST", recorded.method)
                assertEquals("/c/f/forum/forumrecommend", recorded.path)
                assertEquals("cmd=303011", recorded.query)

                val proto = recorded.multipartProto(ForumRecommendRequest.ADAPTER).data_
                assertNotNull(proto)
                // proto3 的默认值 0 会被服务端当作“不返回关注列表”，所以四个值必须显式发。
                assertEquals(1, proto.like_forum)
                assertEquals(1, proto.recommend)
                assertEquals(1, proto.sort_type)
                assertEquals(0, proto.topic)
                assertNotNull(proto.common, "forumRecommend must carry `common`")
                assertEquals("fixture-bduss", proto.common.BDUSS)

                contract.harness.assertExhausted()
            }
        }
    }

    // ---- §3.7 forumRuleDetail: V12 client + `common` ----

    @Test
    fun forumRuleDetailRunsOnV12WithCommonRequest() = runBlocking {
        val provider = fixtureTiebaParameterProvider()
        ktorfitContract(
            protobuf(
                "/c/f/forum/forumRuleDetail",
                ForumRuleDetailResponse(
                    error = Error(error_code = 0),
                    data_ = ForumRuleDetailResponseData(title = "吧规", preface = "前言"),
                ),
            ),
        ).use { contract ->
            val service = TiebaForumRuleService(
                protobufApi = contract.ktorfit.createOfficialProtobufTiebaApi(),
                parameterProvider = provider,
            )

            val detail = service.load("42")
            assertEquals("吧规", detail.title)

            val recorded = contract.harness.requests.single()
            assertEquals("/c/f/forum/forumRuleDetail", recorded.path)
            assertEquals("cmd=309690&format=protobuf", recorded.query)
            // cmd=309690 只在 V12 客户端上被参考客户端调用。
            assertEquals("12.60.1.0", recorded.multipartField("_client_version"))
            assertEquals("fixture-bduss", recorded.multipartField("BDUSS"))

            val proto = recorded.multipartProto(ForumRuleDetailRequest.ADAPTER).data_
            assertNotNull(proto)
            assertEquals(42L, proto.forum_id)
            assertNotNull(proto.common, "forumRuleDetail must carry `common` (it used to be null)")
            assertEquals("fixture-bduss", proto.common.BDUSS)
            assertEquals("12.60.1.0", proto.common._client_version)

            contract.harness.assertExhausted()
        }
    }

    // ---- §3.3 pbPage: forum_id / source_type / floor_sort_type (+ topic-detail with_floor) ----

    @Test
    fun commentsPageSendsForumIdSourceTypeAndFloorSortType() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf("/c/f/pb/page", pbPage(totalPage = 2, currentPage = 0)),
            ).use { contract ->
                val source = contract.source(db)
                cacheTopic(db, id = "777", channelId = "42")

                source.getTopicCommentsPage(
                    threadId = "777",
                    isPoOnly = false,
                    isReverse = false,
                    request = ai.saniou.thread.domain.paging.PageRequest(
                        limit = 30,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()

                val proto = contract.harness.requests.single()
                    .multipartProto(PbPageRequest.ADAPTER).data_
                assertNotNull(proto)
                assertEquals(42L, proto.forum_id)
                assertEquals(2, proto.source_type)
                assertEquals(1, proto.floor_sort_type)
                // 既有契约不变：pn 零基、rn=30。
                assertEquals(0, proto.pn)
                assertEquals(30, proto.rn)

                contract.harness.assertExhausted()
            }
        }
    }

    @Test
    fun topicDetailSendsForumShapeAndFloorPreviewFields() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf("/c/f/pb/page", pbPage(totalPage = 1, currentPage = 0)),
            ).use { contract ->
                val source = contract.source(db)
                cacheTopic(db, id = "777", channelId = "42")

                source.getTopicDetail("777", page = 1)

                val proto = contract.harness.requests.single()
                    .multipartProto(PbPageRequest.ADAPTER).data_
                assertNotNull(proto)
                assertEquals(42L, proto.forum_id)
                assertEquals(2, proto.source_type)
                assertEquals(1, proto.floor_sort_type)
                // 楼中楼预览：没有这两个字段，首楼不返回嵌套回复。
                assertEquals(1, proto.with_floor)
                assertEquals(4, proto.floor_rn)

                contract.harness.assertExhausted()
            }
        }
    }

    @Test
    fun unresolvableForumIdIsSentAsZeroInsteadOfAGuess() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf("/c/f/pb/page", pbPage(totalPage = 1, currentPage = 0)),
            ).use { contract ->
                val source = contract.source(db)
                // 没有任何已缓存的帖子行：forum_id 只能是 0（“未指定”），不是猜出来的值。
                source.getTopicDetail("999", page = 1)

                val proto = contract.harness.requests.single()
                    .multipartProto(PbPageRequest.ADAPTER).data_
                assertEquals(0L, proto?.forum_id)

                contract.harness.assertExhausted()
            }
        }
    }

    // ---- §3.4 pbFloor: forum_id / spid / needSToken=false + data.page-driven hasMore ----

    @Test
    fun subCommentsSendForumIdSpidAndOmitSToken() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf("/c/f/pb/floor", pbFloor(currentPage = 0, totalPage = 2)),
            ).use { contract ->
                val source = contract.source(db)
                cacheTopic(db, id = "777", channelId = "42")

                val page = source.getSubComments("777", "101", 1).getOrThrow()
                assertEquals(2, page.comments.size)
                assertTrue(page.hasMore, "current_page 0 < total_page 2 → more sub-posts")

                val recorded = contract.harness.requests.single()
                assertEquals("/c/f/pb/floor", recorded.path)
                assertEquals("cmd=302002&format=protobuf", recorded.query)
                // 参考客户端 pbFloorFlow 固定 needSToken=false：带 stoken 会被服务端拒。
                assertNull(recorded.multipartField("stoken"))

                val proto = recorded.multipartProto(PbFloorRequest.ADAPTER).data_
                assertNotNull(proto)
                assertEquals(42L, proto.forum_id)
                // 列表调用没有子帖上下文：spid 显式发 0，而不是留空。
                assertEquals(0L, proto.spid)
                assertEquals(101L, proto.pid)

                contract.harness.assertExhausted()
            }
        }
    }

    @Test
    fun subCommentsLastPageReportsNoMoreEvenWhenThePageIsFull() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                // 满页（10 条）但已经是最后一页：旧启发式（size >= 10）会误报“还有更多”。
                protobuf("/c/f/pb/floor", pbFloor(currentPage = 3, totalPage = 3, floors = 10)),
            ).use { contract ->
                val source = contract.source(db)
                cacheTopic(db, id = "777", channelId = "42")

                val page = source.getSubComments("777", "101", 3).getOrThrow()

                assertEquals(10, page.comments.size)
                assertFalse(page.hasMore, "current_page == total_page means the list ends here")
                assertEquals(3, page.currentPage)
                assertEquals(3, page.totalPages)
            }
        }
    }

    @Test
    fun subCommentsWithoutServerPageFallsBackToTheFullPageHeuristic() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                // 响应完全不带 `data.page`：只有这种情况才允许回退到满页启发式。
                protobuf(
                    "/c/f/pb/floor",
                    PbFloorResponse(
                        error = Error(error_code = 0),
                        data_ = PbFloorResponseData(
                            post = com.huanchengfly.tieba.post.api.models.protos.Post(id = 101, floor = 2),
                            subpost_list = (1..10).map { index ->
                                SubPostList(
                                    id = 200L + index,
                                    content = listOf(PbContent(type = 0, text = "sub $index")),
                                    time = 1_700_000_000,
                                    author_id = 8,
                                    floor = index,
                                    author = User(id = 8, name = "u8", nameShow = "Replier"),
                                )
                            },
                        ),
                    ),
                ),
            ).use { contract ->
                val source = contract.source(db)
                cacheTopic(db, id = "777", channelId = "42")

                val page = source.getSubComments("777", "101", 1).getOrThrow()

                assertEquals(10, page.comments.size)
                // 没有 `data.page` 时只能回退到旧启发式（满页即可能还有）——记录在报告里。
                assertTrue(page.hasMore)
                assertNull(page.currentPage)
                assertNull(page.totalPages)
            }
        }
    }

    // ---- §3.6 concern cursor: refresh then load-more replays the server cursor ----

    @Test
    fun concernFeedRefreshesWithEmptyCursorThenReplaysTheReturnedPageTag() = runBlocking {
        val provider = fixtureTiebaParameterProvider()
        ktorfitContract(
            protobuf(
                "/c/f/concern/userlike",
                userLike(pageTag = "tag-a", requestUnix = 1_700_000_123),
            ),
            protobuf(
                "/c/f/concern/userlike",
                userLike(pageTag = "tag-b", requestUnix = 1_700_000_456),
            ),
        ).use { contract ->
            val trendSource = TiebaTrendSource(
                officialProtobufTiebaApiV11 = contract.ktorfit.createOfficialProtobufTiebaApi(),
                tiebaParameterProvider = provider,
            )
            val concernTab = TrendTab(id = "tieba_concern", name = "关注")

            val first = trendSource.fetchTrendPage(concernTab, TrendParams(), cursor = null).getOrThrow()
            assertEquals(1, first.items.size)
            val cursor = assertNotNull(first.nextCursor, "the concern feed must expose a cursor")

            val second = trendSource.fetchTrendPage(concernTab, TrendParams(), cursor = cursor).getOrThrow()
            assertEquals(1, second.items.size)

            val requests = contract.harness.requests
            val refresh = requests[0].multipartProto(UserLikeRequest.ADAPTER).data_
            assertNotNull(refresh)
            // 刷新：空 pageTag、0 unix、loadType=1、followType=1。
            assertEquals("", refresh.pageTag)
            assertEquals(0L, refresh.lastRequestUnix)
            assertEquals(1, refresh.loadType)
            assertEquals(1, refresh.followType)

            val more = requests[1].multipartProto(UserLikeRequest.ADAPTER).data_
            assertNotNull(more)
            // 加载更多：回放上一次响应给出的 (pageTag, requestUnix)，loadType=2。
            assertEquals("tag-a", more.pageTag)
            assertEquals(1_700_000_123L, more.lastRequestUnix)
            assertEquals(2, more.loadType)
            assertEquals(1, more.followType)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun concernFeedEndsWhenTheServerSaysThereIsNoMore() = runBlocking {
        val provider = fixtureTiebaParameterProvider()
        ktorfitContract(
            // `hasMore = 0`：服务端明确说没有下一页，即使给了 pageTag 也不能再发。
            protobuf(
                "/c/f/concern/userlike",
                userLike(pageTag = "tag-a", requestUnix = 7).let { response ->
                    response.copy(data_ = response.data_?.copy(hasMore = 0))
                },
            ),
        ).use { contract ->
            val trendSource = TiebaTrendSource(
                officialProtobufTiebaApiV11 = contract.ktorfit.createOfficialProtobufTiebaApi(),
                tiebaParameterProvider = provider,
            )

            val page = trendSource.fetchTrendPage(
                TrendTab(id = "tieba_concern", name = "关注"),
                TrendParams(),
                cursor = null,
            ).getOrThrow()

            assertEquals(1, page.items.size)
            assertNull(page.nextCursor, "hasMore = 0 must end the concern feed")

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun aMalformedConcernCursorRestartsFromRefreshInsteadOfGuessingAPage() = runBlocking {
        val provider = fixtureTiebaParameterProvider()
        ktorfitContract(
            protobuf("/c/f/concern/userlike", userLike(pageTag = "tag-a", requestUnix = 7)),
        ).use { contract ->
            val trendSource = TiebaTrendSource(
                officialProtobufTiebaApiV11 = contract.ktorfit.createOfficialProtobufTiebaApi(),
                tiebaParameterProvider = provider,
            )

            trendSource.fetchTrendPage(
                TrendTab(id = "tieba_concern", name = "关注"),
                TrendParams(),
                cursor = "not-a-cursor",
            ).getOrThrow()

            val proto = contract.harness.requests.single()
                .multipartProto(UserLikeRequest.ADAPTER).data_
            assertEquals("", proto?.pageTag)
            assertEquals(0L, proto?.lastRequestUnix)
            assertEquals(1, proto?.loadType)

            contract.harness.assertExhausted()
        }
    }

    // ---- §3.10 trend constants ----

    @Test
    fun hotThreadListSendsAllTabCodeAndTabId() = runBlocking {
        val provider = fixtureTiebaParameterProvider()
        ktorfitContract(
            protobuf(
                "/c/f/forum/hotThreadList",
                HotThreadListResponse(error = Error(error_code = 0)),
            ),
        ).use { contract ->
            val trendSource = TiebaTrendSource(
                officialProtobufTiebaApiV11 = contract.ktorfit.createOfficialProtobufTiebaApi(),
                tiebaParameterProvider = provider,
            )

            trendSource.fetchTrendData(TrendTab(id = "tieba_hot", name = "热议"), TrendParams(), null)

            val proto = contract.harness.requests.single()
                .multipartProto(HotThreadListRequest.ADAPTER).data_
            assertEquals("all", proto?.tabCode)
            assertEquals("1", proto?.tabId)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun topicListSendsNewbangAllAndNoTabList() = runBlocking {
        val provider = fixtureTiebaParameterProvider()
        ktorfitContract(
            protobuf(
                "/c/f/recommend/topicList",
                TopicListResponse(error = Error(error_code = 0)),
            ),
        ).use { contract ->
            val trendSource = TiebaTrendSource(
                officialProtobufTiebaApiV11 = contract.ktorfit.createOfficialProtobufTiebaApi(),
                tiebaParameterProvider = provider,
            )

            trendSource.fetchTrendData(TrendTab(id = "tieba_topic", name = "话题"), TrendParams(), null)

            val proto = contract.harness.requests.single()
                .multipartProto(TopicListRequest.ADAPTER).data_
            assertEquals("newbang", proto?.call_from)
            assertEquals("all", proto?.list_type)
            assertEquals("0", proto?.need_tab_list)
            assertEquals(0L, proto?.fid)

            contract.harness.assertExhausted()
        }
    }

    @Test
    fun personalizedSendsPageThreadCountAndQType() = runBlocking {
        val provider = fixtureTiebaParameterProvider()
        ktorfitContract(
            protobuf(
                "/c/f/excellent/personalized",
                PersonalizedResponse(
                    error = Error(error_code = 0),
                    data_ = PersonalizedResponseData(),
                ),
            ),
        ).use { contract ->
            val trendSource = TiebaTrendSource(
                officialProtobufTiebaApiV11 = contract.ktorfit.createOfficialProtobufTiebaApi(),
                tiebaParameterProvider = provider,
            )

            trendSource.fetchTrendData(
                TrendTab(id = "tieba_recommend", name = "推荐"),
                TrendParams(),
                null,
            )

            val proto = contract.harness.requests.single()
                .multipartProto(PersonalizedRequest.ADAPTER).data_
            // 参考客户端固定 page_thread_count=11、q_type=1；发 0 会拿到空列表。
            assertEquals(11, proto?.page_thread_count)
            assertEquals(1, proto?.q_type)
            assertEquals(1, proto?.load_type)
            assertEquals(1, proto?.pn)

            contract.harness.assertExhausted()
        }
    }

    // ---- §3.9 search sort/filter codes ----

    @Test
    fun threadSearchSendsRelevanceSortAndOnlyThreadFilter() = runBlocking {
        TestDb().use { db ->
            searchFixture(db).use { fixture ->
                fixture.connector.searchTopicsPage("kotlin", page = 1)

                val query = fixture.contract.harness.requests.single().queryParameters()
                // st=2 是“相关度”；以前发 1（“最新”）。
                assertEquals(listOf("2"), query["st"])
                assertEquals(listOf("1"), query["tt"])
                assertEquals(listOf("kotlin"), query["word"])

                fixture.contract.harness.assertExhausted()
            }
        }
    }

    @Test
    fun commentSearchSendsAllRepliesFilter() = runBlocking {
        TestDb().use { db ->
            searchFixture(db).use { fixture ->
                fixture.connector.searchCommentsPage("kotlin", page = 1)

                val query = fixture.contract.harness.requests.single().queryParameters()
                assertEquals(listOf("2"), query["st"])
                // tt=2 = 主题 + 回复；复用 tt=1 只会返回主题首楼。
                assertEquals(listOf("2"), query["tt"])

                fixture.contract.harness.assertExhausted()
            }
        }
    }

    // ---- §3.11 inbox `pn` base: first page is 0, the next is current + 1 ----

    @Test
    fun inboxSyncStartsAtPageZeroAndContinuesAtCurrentPlusOne() = runBlocking {
        TestDb().use { db ->
            val empty = """{"error_code":"0","reply_list":[],"at_list":[]}"""
            fun feed(path: String) = FixtureExchange(
                method = HttpMethod.Post,
                path = path,
                status = 200,
                body = empty,
            )
            ktorfitContract(
                feed("/c/u/feed/replyme"),
                feed("/c/u/feed/atme"),
                feed("/c/u/feed/agreeme"),
                feed("/c/u/feed/replyme"),
                feed("/c/u/feed/atme"),
                feed("/c/u/feed/agreeme"),
            ).use { contract ->
                val sync = TiebaInboxSync(
                    api = contract.ktorfit.createNewTiebaApi(),
                    inboxRepository = InboxRepositoryImpl(db.database),
                    parameterProvider = fixtureTiebaParameterProvider(),
                )

                sync.refresh(maxPages = 2)

                val pages = contract.harness.requests.map { it.formFields()["pn"] }
                // 第 1 轮三路都是 pn=0（刷新），第 2 轮都是 pn=1（current + 1）。
                assertEquals(listOf("0", "0", "0", "1", "1", "1"), pages)
                contract.harness.assertExhausted()
            }
        }
    }

    // ---- fixtures ----

    private class SearchFixture(
        val contract: KtorfitContract,
        val connector: TiebaSearchConnector,
    ) : AutoCloseable {
        override fun close() = contract.close()
    }

    private fun searchFixture(db: TestDb): SearchFixture {
        val contract = ktorfitContract(
            FixtureExchange(
                method = HttpMethod.Get,
                path = "/mo/q/search/thread",
                status = 200,
                body = """
                    {"no":0,"error":"","data":{"has_more":0,"current_page":1,"post_list":[]}}
                """.trimIndent(),
            ),
        )
        val provider = fixtureTiebaParameterProvider()
        val source = TiebaSource(
            officialProtobufTiebaApiV11 = contract.ktorfit.createOfficialProtobufTiebaApi(),
            officialProtobufTiebaApiV12 = contract.ktorfit.createOfficialProtobufTiebaApi(),
            database = db.database,
            tiebaParameterProvider = provider,
            miniTiebaApi = contract.ktorfit.createMiniTiebaApi(),
        )
        val connector = TiebaSearchConnector(
            source = source,
            api = contract.ktorfit.createAppHybridTiebaApi(),
            miniApi = contract.ktorfit.createMiniTiebaApi(),
            protobufApi = contract.ktorfit.createOfficialProtobufTiebaApi(),
            parameterProvider = provider,
        )
        return SearchFixture(contract, connector)
    }

    private fun KtorfitContract.source(db: TestDb): TiebaSource = TiebaSource(
        officialProtobufTiebaApiV11 = ktorfit.createOfficialProtobufTiebaApi(),
        officialProtobufTiebaApiV12 = ktorfit.createOfficialProtobufTiebaApi(),
        database = db.database,
        tiebaParameterProvider = fixtureTiebaParameterProvider(),
        miniTiebaApi = ktorfit.createMiniTiebaApi(),
    )

    /** Seeds the cached topic row that `resolveForumId` reads the channel id from. */
    private suspend fun cacheTopic(db: TestDb, id: String, channelId: String) {
        db.database.topicQueries.upsertTopic(
            ai.saniou.thread.db.table.forum.Topic(
                id = id,
                sourceId = TiebaMapper.SOURCE_ID,
                channelId = channelId,
                commentCount = 0,
                authorId = "7",
                authorName = "author",
                title = "title",
                content = null,
                summary = null,
                agreeCount = null,
                disagreeCount = null,
                isCollected = null,
                createdAt = 0,
                lastReplyAt = 0,
                lastVisitedAt = null,
                lastViewedCommentId = null,
            ),
        )
    }

    private fun protobuf(path: String, message: com.squareup.wire.Message<*, *>) =
        FixtureExchange(
            method = HttpMethod.Post,
            path = path,
            status = 200,
            bodyBytes = message.encode(),
            contentType = ContentType.Application.ProtoBuf,
        )

    private fun pbPage(totalPage: Int, currentPage: Int): PbPageResponse = PbPageResponse(
        error = Error(error_code = 0),
        data_ = PbPageResponseData(
            page = Page(page_size = 30, current_page = currentPage, total_page = totalPage),
            post_list = listOf(
                com.huanchengfly.tieba.post.api.models.protos.Post(
                    id = 1001,
                    floor = 1,
                    time = 1_700_000_000,
                    author_id = 7,
                    content = listOf(PbContent(type = 0, text = "floor 1")),
                ),
            ),
            user_list = listOf(User(id = 7, name = "u", nameShow = "OP", portrait = "p7")),
        ),
    )

    private fun pbFloor(
        currentPage: Int = 0,
        totalPage: Int = 1,
        floors: Int = 2,
    ): PbFloorResponse = PbFloorResponse(
        error = Error(error_code = 0),
        data_ = PbFloorResponseData(
            page = Page(page_size = 10, current_page = currentPage, total_page = totalPage),
            post = com.huanchengfly.tieba.post.api.models.protos.Post(id = 101, floor = 2),
            subpost_list = (1..floors).map { index ->
                SubPostList(
                    id = 200L + index,
                    content = listOf(PbContent(type = 0, text = "sub $index")),
                    time = 1_700_000_000,
                    author_id = 8,
                    floor = index,
                    author = User(id = 8, name = "u8", nameShow = "Replier"),
                )
            },
        ),
    )

    private fun userLike(pageTag: String, requestUnix: Long): UserLikeResponse = UserLikeResponse(
        error = Error(error_code = 0),
        data_ = UserLikeResponseData(
            threadInfo = listOf(
                ConcernData(
                    threadList = ThreadInfo(
                        id = 900,
                        title = "关注流帖子",
                        authorId = 7,
                        forumId = 42,
                        forumName = "测试吧",
                        author = User(id = 7, name = "u", nameShow = "作者"),
                    ),
                ),
            ),
            pageTag = pageTag,
            requestUnix = requestUnix,
            hasMore = 1,
        ),
    )
}
