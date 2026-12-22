package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.fixtureTiebaParameterProvider
import ai.saniou.thread.data.contract.ktorfitContract
import ai.saniou.thread.data.contract.multipartProto
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.tieba.remote.createMiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createOfficialProtobufTiebaApi
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import com.huanchengfly.tieba.post.api.models.protos.Error
import com.huanchengfly.tieba.post.api.models.protos.Page
import com.huanchengfly.tieba.post.api.models.protos.PbContent
import com.huanchengfly.tieba.post.api.models.protos.Post
import com.huanchengfly.tieba.post.api.models.protos.SubPost
import com.huanchengfly.tieba.post.api.models.protos.SubPostList
import com.huanchengfly.tieba.post.api.models.protos.ThreadInfo
import com.huanchengfly.tieba.post.api.models.protos.User
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageRequest
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageResponse
import com.huanchengfly.tieba.post.api.models.protos.frsPage.FrsPageResponseData
import com.huanchengfly.tieba.post.api.models.protos.pbPage.PbPageRequest
import com.huanchengfly.tieba.post.api.models.protos.pbPage.PbPageResponse
import com.huanchengfly.tieba.post.api.models.protos.pbPage.PbPageResponseData
import io.ktor.http.ContentType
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
 * Wave 2 适配器契约：Tieba 官方 pbPage 的 `pn` 零基、`rn=30`，页码基准只在适配器内换算；
 * 楼层跳页按适配器页大小 30 计算并声明 NEAREST_PAGE。
 */
class TiebaPagingAdapterTest {

    @Test
    fun channelPagesWalkThreePagesWithoutSkippingOrDuplicatingIds() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf("/c/f/frs/page", frsPage((1..30).toList(), hasMore = 1)),
                protobuf("/c/f/frs/page", frsPage((31..60).toList(), hasMore = 1)),
                protobuf("/c/f/frs/page", frsPage((61..90).toList(), hasMore = 0)),
            ).use { contract ->
                val source = contract.source(db)
                val seen = mutableListOf<String>()

                val first = source.getChannelTopicsPage(
                    channelId = "42",
                    request = PageRequest(limit = 30, queryFingerprint = "all"),
                ).getOrThrow()
                assertEquals(1, first.pageIndex)
                assertNull(first.previous)
                assertTrue(first.hasMore)
                assertNull(first.totalItems, "frsPage exposes has_more, not total_page")
                assertNull(first.totalPages, "frsPage exposes has_more, not total_page")
                seen += first.items.map { it.id }

                val second = source.getChannelTopicsPage(
                    channelId = "42",
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.next)),
                        limit = 30,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
                assertEquals(2, second.pageIndex)
                seen += second.items.map { it.id }

                val third = source.getChannelTopicsPage(
                    channelId = "42",
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(second.next)),
                        limit = 30,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
                assertEquals(3, third.pageIndex)
                assertFalse(third.hasMore)
                assertNull(third.next)
                seen += third.items.map { it.id }

                assertEquals((1..90).map(Int::toString), seen)
                assertEquals(90, seen.toSet().size)

                // native `pn` 是一基，从 1 开始。
                assertEquals(
                    listOf(1, 2, 3),
                    contract.harness.requests.map {
                        it.multipartProto(FrsPageRequest.ADAPTER).data_?.pn
                    },
                )
                contract.harness.assertExhausted()
            }
        }
    }

    @Test
    fun aTokenFromAnotherThreadOrPoModeIsRejectedAsStale() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf("/c/f/pb/page", pbPage(floors = (1..30).toList(), totalPage = 3)),
            ).use { contract ->
                val source = contract.source(db)
                val first = source.getTopicCommentsPage(
                    threadId = "777",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 30, queryFingerprint = "all"),
                ).getOrThrow()
                val token = requireNotNull(first.next)

                // 另一个帖子的令牌
                assertFailsWith<StalePageToken> {
                    source.getTopicCommentsPage(
                        threadId = "888",
                        isPoOnly = false,
                        isReverse = false,
                        request = PageRequest(
                            anchor = PageAnchor.After(token),
                            limit = 30,
                            queryFingerprint = "all",
                        ),
                    ).getOrThrow()
                }
                // 同一帖子、同一调用方指纹，但切到 poOnly：楼层含义变了，令牌必须过期
                assertFailsWith<StalePageToken> {
                    source.getTopicCommentsPage(
                        threadId = "777",
                        isPoOnly = true,
                        isReverse = false,
                        request = PageRequest(
                            anchor = PageAnchor.After(token),
                            limit = 30,
                            queryFingerprint = "all",
                        ),
                    ).getOrThrow()
                }
                assertEquals(1, contract.harness.requests.size)
            }
        }
    }

    @Test
    fun commentsUseTotalPageAndAnExactlyFullLastPageHasNoNextToken() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf("/c/f/pb/page", pbPage(floors = (1..30).toList(), totalPage = 2)),
                protobuf(
                    "/c/f/pb/page",
                    pbPage(floors = (31..60).toList(), totalPage = 2, hasMore = 0),
                ),
            ).use { contract ->
                val source = contract.source(db)

                val first = source.getTopicCommentsPage(
                    threadId = "777",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 30, queryFingerprint = "po:0;rev:0"),
                ).getOrThrow()
                assertEquals(1, first.pageIndex)
                assertEquals(2L, first.totalPages, "total_page is a page count")
                assertNull(first.totalItems, "Tieba declares pages, not rows")
                assertEquals(30, first.items.size)

                val second = source.getTopicCommentsPage(
                    threadId = "777",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.next)),
                        limit = 30,
                        queryFingerprint = "po:0;rev:0",
                    ),
                ).getOrThrow()
                assertEquals(2, second.pageIndex)
                assertEquals(30, second.items.size)
                assertFalse(
                    second.hasMore,
                    "page 2 of total_page 2 is the last page even though it is full",
                )
                assertNull(second.next)
            }
        }
    }

    @Test
    fun commentTokensCarryTheNextZeroBasedNativePage() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf("/c/f/pb/page", pbPage(floors = (1..30).toList(), totalPage = 3)),
                protobuf("/c/f/pb/page", pbPage(floors = (31..60).toList(), totalPage = 3)),
            ).use { contract ->
                val source = contract.source(db)
                val first = source.getTopicCommentsPage(
                    threadId = "777",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 30, queryFingerprint = "all"),
                ).getOrThrow()
                source.getTopicCommentsPage(
                    threadId = "777",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.next)),
                        limit = 30,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()

                assertEquals(
                    listOf(0, 1),
                    contract.harness.requests.map {
                        it.multipartProto(PbPageRequest.ADAPTER).data_?.pn
                    },
                )
                assertEquals(
                    listOf(1, 1),
                    contract.harness.requests.map {
                        it.multipartProto(PbPageRequest.ADAPTER).data_?.with_floor
                    },
                )
                assertEquals(
                    listOf(4, 4),
                    contract.harness.requests.map {
                        it.multipartProto(PbPageRequest.ADAPTER).data_?.floor_rn
                    },
                )
            }
        }
    }

    @Test
    fun floorJumpUsesTheAdapterPageSizeOfThirtyAndReportsNearestPage() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf("/c/f/pb/page", pbPage(floors = (61..90).toList(), totalPage = 4)),
            ).use { contract ->
                val source = contract.source(db)

                val page = source.jump(
                    threadId = "777",
                    request = JumpRequest(JumpTarget.POST_NUMBER, 75),
                ).getOrThrow()

                // floor 75 => zero-based pn 2, display page 3
                assertEquals(3, page.pageIndex)
                assertEquals(
                    2,
                    contract.harness.requests.single()
                        .multipartProto(PbPageRequest.ADAPTER).data_?.pn,
                )
                assertEquals(4L, page.totalPages)
                assertNull(page.totalItems)
                assertFalse(page.hasMore)
                assertNull(page.next)

                val capability = PagingFamily.of("tieba", SourceType.TIEBA)
                    .jumpCapability(PagingSurfaces.TOPIC)
                assertEquals(JumpTarget.POST_NUMBER, capability.target)
                assertEquals(JumpAccuracy.NEAREST_PAGE, capability.accuracy)
            }
        }
    }

    @Test
    fun poOnlyFloorJumpIsHonestAboutNotFindingTheFloorInTheComputedPage() = runBlocking {
        TestDb().use { db ->
            // poOnly 楼层不连续：服务器按自己的 pn 语义返回，估算页可能不含目标楼。
            ktorfitContract(
                protobuf(
                    "/c/f/pb/page",
                    pbPage(floors = listOf(301, 302, 305), totalPage = 4, poOnly = true),
                ),
            ).use { contract ->
                val source = contract.source(db)

                val page = source.jump(
                    threadId = "777",
                    request = JumpRequest(JumpTarget.POST_NUMBER, 75),
                    isPoOnly = true,
                ).getOrThrow()

                // 按页大小 30 算出的“应包含该楼”的 native 页是 2（显示第 3 页），
                // 但 poOnly 页内没有 floor 75；适配器不假装精确，只声明 NEAREST_PAGE。
                assertEquals(3, page.pageIndex)
                assertTrue(page.items.none { it.floor == 75L })
                assertEquals(
                    2,
                    contract.harness.requests.single()
                        .multipartProto(PbPageRequest.ADAPTER).data_?.pn,
                )
                assertEquals(
                    1,
                    contract.harness.requests.single()
                        .multipartProto(PbPageRequest.ADAPTER).data_?.lz,
                )
                assertEquals(
                    JumpAccuracy.NEAREST_PAGE,
                    PagingFamily.of("tieba", SourceType.TIEBA)
                        .jumpCapability(PagingSurfaces.TOPIC).accuracy,
                )
            }
        }
    }

    @Test
    fun topicDetailMapsTheFirstDisplayPageToOneBasedRequestZero() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf("/c/f/pb/page", pbPage(floors = listOf(1), totalPage = 1)),
            ).use { contract ->
                val source = contract.source(db)

                // The repository asks for display page 1; the official pbPage
                // request must still be pn=0.
                source.getTopicDetail("777", page = 1)

                assertEquals(
                    0,
                    contract.harness.requests.single()
                        .multipartProto(PbPageRequest.ADAPTER).data_?.pn,
                )
            }
        }
    }

    @Test
    fun mapperKeepsNestedRepliesUnderTheirParentFloor() {
        val response = PbPageResponse(
            error = Error(error_code = 0),
            data_ = PbPageResponseData(
                page = Page(page_size = 30, current_page = 0, total_page = 1),
                post_list = listOf(
                    Post(
                        id = 101,
                        floor = 2,
                        time = 1_700_000_000,
                        author_id = 8,
                        content = listOf(PbContent(type = 0, text = "parent")),
                        sub_post_number = 2,
                        sub_post_list = SubPost(
                            pid = 101,
                            sub_post_list = listOf(
                                SubPostList(
                                    id = 201,
                                    floor = 101,
                                    time = 1_700_000_001,
                                    author_id = 9,
                                    content = listOf(PbContent(type = 0, text = "child a")),
                                ),
                                SubPostList(
                                    id = 202,
                                    floor = 102,
                                    time = 1_700_000_002,
                                    author_id = 10,
                                    content = listOf(PbContent(type = 0, text = "child b")),
                                ),
                            ),
                        ),
                    ),
                ),
                user_list = listOf(
                    User(id = 8, name = "u8", nameShow = "Parent", portrait = "p8"),
                    User(id = 9, name = "u9", nameShow = "Child A", portrait = "p9"),
                    User(id = 10, name = "u10", nameShow = "Child B", portrait = "p10"),
                ),
            ),
        )

        val comments = TiebaMapper.mapPbPageResponseToComments(response, topicId = "777")

        assertEquals(1, comments.size)
        val parent = comments.single()
        assertEquals(2L, parent.floor)
        assertEquals(2, parent.subCommentCount)
        assertEquals(listOf("201", "202"), parent.subCommentsPreview.map { it.id })
        assertTrue(parent.subCommentsPreview.all { it.replyToId == "101" })
        assertEquals(listOf("child a", "child b"), parent.subCommentsPreview.map { it.content })
    }

    @Test
    fun aTruncatedPreviewWithoutAServerTotalDoesNotInventACount() {
        val comments = TiebaMapper.mapPbPageResponseToComments(
            responseWithPreview(subPostNumber = 0, previewSize = 4),
            topicId = "777",
        )

        // Four rows is the `floor_rn` cap, so the preview may be missing replies. The server
        // withheld the total; claiming "4 条回复" would be a fabricated count.
        assertEquals(0, comments.single().subCommentCount)
        assertEquals(4, comments.single().subCommentsPreview.size)
    }

    @Test
    fun aShortPreviewWithoutAServerTotalIsItsOwnCount() {
        val comments = TiebaMapper.mapPbPageResponseToComments(
            responseWithPreview(subPostNumber = 0, previewSize = 2),
            topicId = "777",
        )

        // Fewer rows than the cap means the preview is complete, so its length is the total.
        assertEquals(2, comments.single().subCommentCount)
    }

    private fun responseWithPreview(subPostNumber: Int, previewSize: Int): PbPageResponse =
        PbPageResponse(
            error = Error(error_code = 0),
            data_ = PbPageResponseData(
                page = Page(page_size = 30, current_page = 0, total_page = 1),
                post_list = listOf(
                    Post(
                        id = 101,
                        floor = 2,
                        time = 1_700_000_000,
                        author_id = 8,
                        content = listOf(PbContent(type = 0, text = "parent")),
                        sub_post_number = subPostNumber,
                        sub_post_list = SubPost(
                            pid = 101,
                            sub_post_list = List(previewSize) { index ->
                                SubPostList(
                                    id = 200L + index,
                                    floor = 100 + index,
                                    time = 1_700_000_000 + index,
                                    author_id = 8,
                                    content = listOf(PbContent(type = 0, text = "reply $index")),
                                )
                            },
                        ),
                    ),
                ),
                user_list = listOf(User(id = 8, name = "u8", nameShow = "Parent")),
            ),
        )

    @Test
    fun jumpRejectsAPageTargetTheSourceCannotResolve() = runBlocking {
        TestDb().use { db ->
            ktorfitContract().use { contract ->
                val source = contract.source(db)

                assertFailsWith<UnsupportedOperationException> {
                    source.jump(
                        threadId = "777",
                        request = JumpRequest(JumpTarget.PAGE, 2),
                    ).getOrThrow()
                }
                assertEquals(0, contract.harness.requests.size)
            }
        }
    }

    @Test
    fun channelPreviousTokenFollowsTheServersHasPrev() = runBlocking {
        TestDb().use { db ->
            // Page 2 with `has_prev=0` is what a filtered/po-only forum window answers: the
            // ordinal says "not the first page", the server says "there is nothing before it".
            ktorfitContract(
                protobuf("/c/f/frs/page", frsPage((1..30).toList(), hasMore = 1, hasPrev = 0)),
                protobuf("/c/f/frs/page", frsPage((31..60).toList(), hasMore = 1, hasPrev = 0)),
                protobuf("/c/f/frs/page", frsPage((61..90).toList(), hasMore = 0, hasPrev = 1)),
            ).use { contract ->
                val source = contract.source(db)
                val first = source.getChannelTopicsPage(
                    channelId = "42",
                    request = PageRequest(limit = 30, queryFingerprint = "all"),
                ).getOrThrow()

                val second = source.getChannelTopicsPage(
                    channelId = "42",
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.next)),
                        limit = 30,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
                assertEquals(2, second.pageIndex)
                assertNull(
                    second.previous,
                    "has_prev=0 must not be turned into a 上一页 the server would refuse",
                )

                val third = source.getChannelTopicsPage(
                    channelId = "42",
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(second.next)),
                        limit = 30,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
                assertEquals(3, third.pageIndex)
                assertTrue(third.previous != null, "has_prev=1 offers the previous page")
            }
        }
    }

    @Test
    fun commentsUseTheServersHasMoreWhenNoTotalPageIsSent() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                // A full page with `has_more=0`: the old "page looks full" fallback would
                // have asked for another page forever.
                protobuf("/c/f/pb/page", pbPage(floors = (1..30).toList(), totalPage = 0, hasMore = 0)),
            ).use { contract ->
                val source = contract.source(db)
                val page = source.getTopicCommentsPage(
                    threadId = "777",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 30, queryFingerprint = "all"),
                ).getOrThrow()

                assertEquals(30, page.items.size)
                assertFalse(page.hasMore, "has_more=0 ends the list even when the page is full")
                assertNull(page.next)
            }
        }
    }

    @Test
    fun commentPreviousTokenFollowsTheServersHasPrev() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                protobuf("/c/f/pb/page", pbPage(floors = (1..30).toList(), totalPage = 3)),
                protobuf("/c/f/pb/page", pbPage(floors = (31..60).toList(), totalPage = 3, hasPrev = 0)),
            ).use { contract ->
                val source = contract.source(db)
                val first = source.getTopicCommentsPage(
                    threadId = "777",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 30, queryFingerprint = "all"),
                ).getOrThrow()

                val second = source.getTopicCommentsPage(
                    threadId = "777",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.next)),
                        limit = 30,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
                assertEquals(2, second.pageIndex)
                assertNull(second.previous, "has_prev=0 wins over the page ordinal")
            }
        }
    }

    @Test
    fun commentsTrustNewTotalPageAndHasMoreFromPbPage() = runBlocking {
        TestDb().use { db ->
            // Live pbPage shape: the legacy total_page is not the page count, while
            // new_total_page/has_more say there are hundreds of pages.
            ktorfitContract(
                protobuf(
                    "/c/f/pb/page",
                    pbPage(
                        floors = (1..30).toList(),
                        totalPage = 1,
                        newTotalPage = 200,
                        hasMore = 1,
                    ),
                ),
                protobuf(
                    "/c/f/pb/page",
                    pbPage(
                        floors = (31..60).toList(),
                        totalPage = 1,
                        newTotalPage = 200,
                        hasMore = 1,
                    ),
                ),
            ).use { contract ->
                val source = contract.source(db)
                val first = source.getTopicCommentsPage(
                    threadId = "777",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 30, queryFingerprint = "all"),
                ).getOrThrow()
                assertEquals(200L, first.totalPages)
                assertNotNull(first.next, "has_more=1 must keep the next page reachable")

                val second = source.getTopicCommentsPage(
                    threadId = "777",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.next)),
                        limit = 30,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
                assertEquals(2, second.pageIndex)
                assertNotNull(second.next, "page 2 of 200 must still have a next token")
                Unit
            }
        }
    }

    // ---- fixtures ----

    private fun KtorfitContract.source(db: TestDb): TiebaSource = TiebaSource(
        officialProtobufTiebaApiV11 = ktorfit.createOfficialProtobufTiebaApi(),
        officialProtobufTiebaApiV12 = ktorfit.createOfficialProtobufTiebaApi(),
        database = db.database,
        tiebaParameterProvider = fixtureTiebaParameterProvider(),
        miniTiebaApi = ktorfit.createMiniTiebaApi(),
    )

    private fun protobuf(path: String, message: com.squareup.wire.Message<*, *>) =
        FixtureExchange(
            method = HttpMethod.Post,
            path = path,
            status = 200,
            bodyBytes = message.encode(),
            contentType = ContentType.Application.ProtoBuf,
        )

    private fun frsPage(ids: List<Int>, hasMore: Int, hasPrev: Int = 0): FrsPageResponse = FrsPageResponse(
        error = Error(error_code = 0),
        data_ = FrsPageResponseData(
            forum = com.huanchengfly.tieba.post.api.models.protos.frsPage.ForumInfo(
                id = 42,
                name = "测试吧",
            ),
            page = Page(
                page_size = 30,
                current_page = 1,
                has_more = hasMore,
                has_prev = hasPrev,
            ),
            thread_list = ids.map { id ->
                ThreadInfo(
                    id = id.toLong(),
                    title = "Topic $id",
                    replyNum = 3,
                    createTime = 1_700_000_000,
                    authorId = 7,
                    _abstract = listOf(
                        com.huanchengfly.tieba.post.api.models.protos.Abstract(text = "body"),
                    ),
                )
            },
            user_list = listOf(User(id = 7, name = "u", nameShow = "Author", portrait = "p7")),
        ),
    )

    @Test
    fun aBawuAuthorIsMarkedAdminAndAnOrdinaryAuthorIsNot() {
        // `User.is_bawu` (User.proto:25) is in the same `c/f/pb/page` payload, so a 吧务 badge
        // is knowable on every floor. It used to be hardcoded false, which hid it forever.
        val response = PbPageResponse(
            error = Error(error_code = 0),
            data_ = PbPageResponseData(
                page = Page(page_size = 30, current_page = 1, total_page = 1),
                post_list = listOf(
                    Post(
                        id = 1001,
                        floor = 2,
                        time = 1_700_000_000,
                        author_id = 8L,
                        content = listOf(PbContent(type = 0, text = "官方回复")),
                    ),
                    Post(
                        id = 1002,
                        floor = 3,
                        time = 1_700_000_001,
                        author_id = 9L,
                        content = listOf(PbContent(type = 0, text = "路人回复")),
                    ),
                ),
                user_list = listOf(
                    User(id = 8, name = "bawu", nameShow = "吧务", is_bawu = 1),
                    User(id = 9, name = "user", nameShow = "路人", is_bawu = 0),
                ),
            ),
        )

        val comments = TiebaMapper.mapPbPageResponseToComments(response, "42")

        assertTrue(comments[0].isAdmin, "a 吧务 floor must carry the admin badge")
        assertFalse(comments[1].isAdmin, "an ordinary floor must not")
    }

    private fun pbPage(
        floors: List<Int>,
        totalPage: Int,
        newTotalPage: Int = 0,
        poOnly: Boolean = false,
        hasMore: Int = 1,
        hasPrev: Int = 1,
    ): PbPageResponse = PbPageResponse(
        error = Error(error_code = 0),
        data_ = PbPageResponseData(
            page = Page(
                page_size = 30,
                current_page = 1,
                total_page = totalPage,
                new_total_page = newTotalPage,
                has_more = hasMore,
                has_prev = hasPrev,
            ),
            post_list = floors.map { floor ->
                Post(
                    id = (1000 + floor).toLong(),
                    floor = floor,
                    time = 1_700_000_000,
                    author_id = if (poOnly || floor % 7 == 0) 7L else 8L,
                    content = listOf(PbContent(type = 0, text = "floor $floor")),
                )
            },            user_list = listOf(
                User(id = 7, name = "u7", nameShow = "OP", portrait = "p7"),
                User(id = 8, name = "u8", nameShow = "Replier", portrait = "p8"),
            ),
        ),
    )
}
