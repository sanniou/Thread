package ai.saniou.thread.data.source.nmb

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.mapper.toEntity
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.ktorfitContract
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.manager.CdnManager
import ai.saniou.thread.data.mapper.nmbThreadPageCount
import ai.saniou.thread.data.paging.PageTokenCodec
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.data.repository.SettingsRepositoryImpl
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.nmb.remote.createNmbXdApi
import ai.saniou.thread.data.source.nmb.remote.dto.nmbTimelineChannelId
import ai.saniou.thread.data.source.nmb.remote.dto.parseNmbChannelId
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingKind
import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 2 适配器契约：NMB 一基页码、无 total；空页是唯一肯定结尾，
 * 超范围页返回空页且没有 `next`，绝不钳制。
 */
class NmbPagingAdapterTest {

    @Test
    fun channelPagesWalkThreePagesWithoutSkippingOrDuplicatingIds() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                json("/showf", forumThreads(1..19)),
                json("/showf", forumThreads(20..38)),
                json("/showf", forumThreads(39..57)),
            ).use { contract ->
                val source = contract.source(db)
                val seen = mutableListOf<String>()

                val first = source.getChannelTopicsPage(
                    channelId = "4",
                    request = PageRequest(limit = 19, queryFingerprint = "all"),
                ).getOrThrow()
                assertEquals(1, first.pageIndex)
                assertNull(first.previous)
                assertNull(first.totalPages, "NMB does not expose a page count")
                assertTrue(first.hasMore)
                seen += first.items.map { it.id }

                val second = source.getChannelTopicsPage(
                    channelId = "4",
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.next)),
                        limit = 19,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
                assertEquals(2, second.pageIndex)
                seen += second.items.map { it.id }

                val third = source.getChannelTopicsPage(
                    channelId = "4",
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(second.next)),
                        limit = 19,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
                assertEquals(3, third.pageIndex)
                seen += third.items.map { it.id }

                assertEquals((1..57).map(Int::toString), seen)
                assertEquals(57, seen.toSet().size)

                assertEquals(
                    listOf("1", "2", "3"),
                    contract.harness.requests.map { it.queryParameters()["page"]?.single() },
                )
                contract.harness.assertExhausted()
            }
        }
    }

    @Test
    fun anEmptyPageEndsTheWalkAndCarriesNoNextToken() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                json("/showf", forumThreads(1..19)),
                json("/showf", "[]"),
            ).use { contract ->
                val source = contract.source(db)

                val first = source.getChannelTopicsPage(
                    channelId = "4",
                    request = PageRequest(limit = 19, queryFingerprint = "all"),
                ).getOrThrow()
                val second = source.getChannelTopicsPage(
                    channelId = "4",
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.next)),
                        limit = 19,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()

                assertTrue(second.items.isEmpty())
                assertFalse(second.hasMore)
                assertNull(second.next)
            }
        }
    }

    @Test
    fun poPagesNumberTheirOwnRowsBecauseThePayloadHasNoFloor() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                json("/po", thread(replyCount = 25, replies = 1..19)),
            ).use { contract ->
                val source = contract.source(db)
                val page = source.getTopicCommentsPage(
                    threadId = "1001",
                    isPoOnly = true,
                    isReverse = false,
                    request = PageRequest(limit = 19, queryFingerprint = "po:1;rev:0"),
                ).getOrThrow()

                // `po` 是服务端过滤后的列表，参考客户端同样显示 `No.<id>`。楼层号不是
                // 序号：floor 保持 0（“没有楼层”），post id 走独立的展示引用字段。
                assertEquals((1L..19L).map { 0L }, page.items.map { it.floor })
                assertEquals((1L..19L).map { "No.$it" }, page.items.map { it.postLabel })
                val request = contract.harness.requests.single()
                assertEquals("/po", request.path)
                assertEquals("1001", request.queryParameters()["id"]?.single())
                assertEquals("1", request.queryParameters()["page"]?.single())
            }
        }
    }

    @Test
    fun commentPagesAreOneBasedAndTokenCarriesTheNextPage() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                json("/thread", thread(replyCount = 25, replies = 1..19)),
                json("/thread", thread(replyCount = 25, replies = 20..25)),
            ).use { contract ->
                val source = contract.source(db)

                val first = source.getTopicCommentsPage(
                    threadId = "1001",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 19, queryFingerprint = "po:0;rev:0"),
                ).getOrThrow()
                assertEquals(1, first.pageIndex)
                // 主楼由主题头部渲染，评论页只返回回复：第一页就是 19 条，与 profile 的
                // 页大小一致（旧行为是 PO + 19 = 20 行，导致后续每页的楼层算术错一位）。
                assertEquals(19, first.items.size)
                assertTrue(first.items.none { it.id == "1001" }, "主楼不在评论页里")
                // NMB 没有楼层号：参考客户端显示的是回复 id（`No.<id>`），但那是身份不是
                // 序号；floor 必须是 0，postLabel 才是展示引用。
                assertEquals((1L..19L).map { 0L }, first.items.map { it.floor })
                assertEquals((1L..19L).map { "No.$it" }, first.items.map { it.postLabel })
                assertTrue(
                    first.items.none { it.floor == it.id.toLong() },
                    "post id must never be exposed as an ordinal floor",
                )
                // `ReplyCount` 是服务端声明的回复条数（不含主楼）。
                assertEquals(25L, first.totalItems)
                assertNotEquals("1001", first.totalItems?.toString(), "totalItems is replies, not topic id")
                // 25 条回复 / 每页 19 条 = 2 页；这是由 replyCount/19 得到的真实页数。
                assertEquals(2L, first.totalPages, "25 条回复 = 2 页")
                assertTrue(first.hasMore, "25 条回复 / 每页 19 条 = 2 页")
                val firstRequest = contract.harness.requests.first()
                assertEquals("/thread", firstRequest.path)
                assertEquals("1001", firstRequest.queryParameters()["id"]?.single())
                assertEquals("1", firstRequest.queryParameters()["page"]?.single())

                val second = source.getTopicCommentsPage(
                    threadId = "1001",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.next)),
                        limit = 19,
                        queryFingerprint = "po:0;rev:0",
                    ),
                ).getOrThrow()
                assertEquals(2, second.pageIndex)
                // 第二页只有剩余的 6 条回复，且是最后一页；楼层仍然是“没有序号”。
                assertEquals(6, second.items.size)
                assertEquals((20L..25L).map { 0L }, second.items.map { it.floor })
                assertEquals((20L..25L).map { "No.$it" }, second.items.map { it.postLabel })
                assertEquals(2L, second.totalPages)
                assertFalse(second.hasMore, "第 2 页已经覆盖全部 25 条回复")
                assertNull(second.next)
                assertTrue(first.items.none { it.id in second.items.map { other -> other.id } })

                assertEquals(
                    listOf("1", "2"),
                    contract.harness.requests.map { it.queryParameters()["page"]?.single() },
                )

                val envelope = PageTokenCodec.decode(
                    raw = requireNotNull(first.next).value,
                    expectedSource = NMBSourceId,
                    expectedSurface = PagingSurfaces.COMMENTS,
                    expectedQuery = pagingQueryFingerprint(
                        PageRequest(limit = 19, queryFingerprint = "po:0;rev:0"),
                        "thread" to "1001",
                        "po" to false,
                    ),
                )
                assertEquals(PagingKind.NUMBERED, envelope.kind)
                assertEquals("2", envelope.payload?.get("page").toString())
            }
        }
    }

    @Test
    fun aTipsOnlyTerminalPageEndsTheWalkInsteadOfLoopingForever() = runBlocking {
        TestDb().use { db ->
            // 实测：串的最后一页之后，服务端返回 `Replies:[{id:9999999}]`（只有 Tips 哨兵），
            // `ReplyCount` 仍是真实回复条数。用“列表非空”判断会永远有下一页。
            ktorfitContract(
                json("/thread", thread(replyCount = 1, replies = 1..1)),
                json("/thread", tipsOnlyPage(replyCount = 1)),
            ).use { contract ->
                val source = contract.source(db)

                val first = source.getTopicCommentsPage(
                    threadId = "1001",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 19, queryFingerprint = "all"),
                ).getOrThrow()
                // 评论页只返回回复；主楼来自主题头部，不再算进页行数。
                assertEquals(1, first.items.size, "1 条回复")
                assertEquals(listOf(0L), first.items.map { it.floor })
                assertEquals(listOf("No.1"), first.items.map { it.postLabel })
                assertFalse(first.hasMore, "1 条回复只有 1 页")
                assertNull(first.next)
            }
        }
    }

    @Test
    fun aThreadWithNoRepliesReportsOnePage() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                json("/thread", thread(replyCount = 0, replies = 1..0)),
                json("/thread", thread(replyCount = 0, replies = 1..0)),
            ).use { contract ->
                val source = contract.source(db)

                val page = source.getTopicCommentsPage(
                    threadId = "1001",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 19, queryFingerprint = "all"),
                ).getOrThrow()
                assertTrue(page.items.isEmpty(), "没有回复就是空页；主楼不占评论页行")
                assertFalse(page.hasMore)

                val metadata = source.getTopicMetadata("1001", page = 1).getOrThrow()
                assertEquals(1, metadata.totalPages, "0 条回复也是 1 页，绝不是 0 页")
            }
        }
    }

    @Test
    fun threadPageCountRoundsUpAndNeverReportsZeroPages() {
        assertEquals(1, nmbThreadPageCount(0))
        assertEquals(1, nmbThreadPageCount(1))
        assertEquals(1, nmbThreadPageCount(19))
        assertEquals(2, nmbThreadPageCount(20))
        assertEquals(22, nmbThreadPageCount(418), "整除时不多算一页")
    }

    @Test
    fun aRepeatedShowfPageEndsTheWalkAndIsNotAppended() = runBlocking {
        TestDb().use { db ->
            // 实测：showf 越过末尾后 page=100/101/102 返回 byte-identical 的同一页。
            ktorfitContract(
                json("/showf", forumThreads(1..19)),
                json("/showf", forumThreads(1..19)),
            ).use { contract ->
                val source = contract.source(db)

                val first = source.getChannelTopicsPage(
                    channelId = "4",
                    request = PageRequest(limit = 19, queryFingerprint = "all"),
                ).getOrThrow()
                assertTrue(first.hasMore)

                val second = source.getChannelTopicsPage(
                    channelId = "4",
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(first.next)),
                        limit = 19,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
                assertTrue(second.items.isEmpty(), "重复页不是新数据，不能追加")
                assertFalse(second.hasMore)
                assertNull(second.next)
            }
        }
    }

    @Test
    fun aTimelinePastItsMaxPageReturnsAnEmptyPageWithoutRequesting() = runBlocking {
        TestDb().use { db ->
            db.database.timeLineQueries.insertTimeLine(
                ai.saniou.thread.db.table.forum.TimeLine(
                    id = 77L,
                    name = "timeline-77",
                    displayName = "时间线 77",
                    notice = "",
                    maxPage = 2L,
                ),
            )
            ktorfitContract(
                json("/timeline", forumThreads(1..19)),
                json("/timeline", forumThreads(20..38)),
            ).use { contract ->
                val source = contract.source(db)

                val second = source.getChannelTopicsPage(
                    channelId = "77",
                    request = PageRequest(
                        anchor = PageAnchor.Index(2),
                        limit = 19,
                        queryFingerprint = "all",
                    ),
                    isTimeline = true,
                ).getOrThrow()
                assertEquals(19, second.items.size)

                val third = source.getChannelTopicsPage(
                    channelId = "77",
                    request = PageRequest(
                        anchor = PageAnchor.After(requireNotNull(second.next)),
                        limit = 19,
                        queryFingerprint = "all",
                    ),
                    isTimeline = true,
                ).getOrThrow()
                assertTrue(third.items.isEmpty(), "max_page=2 之外没有数据")
                assertFalse(third.hasMore)
                assertNull(third.next)
                assertEquals(
                    listOf("2"),
                    contract.harness.requests.map { it.queryParameters()["page"]?.single() },
                    "max_page=2 之外的页不能真的发请求",
                )
            }
        }
    }

    @Test
    fun aTokenFromAnotherThreadIsRejectedAsStale() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                json("/thread", thread(replyCount = 25, replies = 1..19)),
            ).use { contract ->
                val source = contract.source(db)
                val first = source.getTopicCommentsPage(
                    threadId = "1001",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 19, queryFingerprint = "all"),
                ).getOrThrow()

                assertFailsWith<StalePageToken> {
                    source.getTopicCommentsPage(
                        threadId = "1002",
                        isPoOnly = false,
                        isReverse = false,
                        request = PageRequest(
                            anchor = PageAnchor.After(requireNotNull(first.next)),
                            limit = 19,
                            queryFingerprint = "all",
                        ),
                    ).getOrThrow()
                }
                assertEquals(1, contract.harness.requests.size)
            }
        }
    }

    @Test
    fun aPagePastTheEndIsEmptyWithNoNextTokenInsteadOfClamping() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                json("/thread", """{"id":1001,"fid":4,"ReplyCount":0,"img":"","ext":"",""" +
                    """"now":"2026-01-02(五)03:04:05","user_hash":"po-hash","name":"无名氏",""" +
                    """"title":"串标题","content":"PO 内容","sage":0,"admin":0,"Hide":0,""" +
                    """"Replies":[]}"""),
            ).use { contract ->
                val source = contract.source(db)

                // page 999 是“跳页”而非续页：请求原样发出，返回空页，不钳制到最后一页。
                val page = source.jump(
                    threadId = "1001",
                    request = JumpRequest(JumpTarget.PAGE, 999),
                ).getOrThrow()

                assertEquals(999, page.pageIndex)
                assertTrue(page.items.isEmpty())
                assertFalse(page.hasMore)
                assertNull(page.next)
                assertNull(page.previous)
                assertEquals(
                    "999",
                    contract.harness.requests.single().queryParameters()["page"]?.single(),
                )
            }
        }
    }

    @Test
    fun aPageJumpRequestsThatPageAndReportsTheRealPageCount() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(json("/thread", thread(replyCount = 60, replies = 39..57)))
                .use { contract ->
                    val source = contract.source(db)

                    val page = source.jump(
                        threadId = "1001",
                        request = JumpRequest(JumpTarget.PAGE, 3),
                    ).getOrThrow()

                    assertEquals(3, page.pageIndex)
                    assertEquals("3", contract.harness.requests.single().queryParameters()["page"]?.single())
                    assertEquals(60L, page.totalItems)
                    // ceil(60/19) = 4 pages: the pill/jump validator reads a page count, not a
                    // post id or floor.
                    assertEquals(4L, page.totalPages)
                    assertEquals((39L..57L).map { 0L }, page.items.map { it.floor })
                    assertEquals((39L..57L).map { "No.$it" }, page.items.map { it.postLabel })
                    // Page 3 of 4 has both neighbours: the footer must offer 上一页, not
                    // claim the end just because the jump replaced the previous append state.
                    assertTrue(page.hasMore)
                    assertNotNull(page.next)
                    assertNotNull(page.previous)
                    Unit
                }
        }
    }

    @Test
    fun thePreviousPageTokenFromAPageJumpLoadsPageTwo() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                json("/thread", thread(replyCount = 60, replies = 39..57)),
                json("/thread", thread(replyCount = 60, replies = 20..38)),
            ).use { contract ->
                    val source = contract.source(db)
                    val jumped = source.jump(
                        threadId = "1001",
                        request = JumpRequest(JumpTarget.PAGE, 3),
                    ).getOrThrow()
                    val previous = requireNotNull(jumped.previous)

                    val second = source.getTopicCommentsPage(
                        threadId = "1001",
                        isPoOnly = false,
                        isReverse = false,
                        request = PageRequest(
                            anchor = PageAnchor.Before(previous),
                            limit = 19,
                            // The production page-slice fingerprint; the jump's token uses
                            // the same query so a previous-page request cannot be stale.
                            queryFingerprint = ai.saniou.thread.domain.paging.pagingQueryFingerprint(
                                "thread" to "1001",
                                "po" to false,
                                "reverse" to false,
                            ),
                        ),
                    ).getOrThrow()

                    assertEquals(2, second.pageIndex)
                    assertEquals(
                        "2",
                        contract.harness.requests.last().queryParameters()["page"]?.single(),
                    )
                    assertTrue(second.hasMore)
                }
        }
    }

    @Test
    fun postNumberJumpIsRejectedBecauseNmbOnlyJumpsToPages() = runBlocking {
        TestDb().use { db ->
            ktorfitContract().use { contract ->
                val source = contract.source(db)

                assertFailsWith<UnsupportedOperationException> {
                    source.jump(
                        threadId = "1001",
                        request = JumpRequest(JumpTarget.POST_NUMBER, 3),
                    ).getOrThrow()
                }
                assertEquals(0, contract.harness.requests.size)
            }
        }
    }

    @Test
    fun declaredJumpCapabilityIsExactPageWithoutTotal() {
        val capability = PagingFamily.of(NMBSourceId, SourceType.NMB)
            .jumpCapability(PagingSurfaces.COMMENTS)

        assertEquals(JumpTarget.PAGE, capability.target)
        assertEquals(JumpAccuracy.EXACT, capability.accuracy)
        assertFalse(capability.requiresTotal)
    }

    // ---- fixtures ----

    private fun KtorfitContract.source(db: TestDb): NmbSource {
        val api = ktorfit.createNmbXdApi()
        return NmbSource(
            nmbXdApi = api,
            db = db.database,
            settingsRepository = SettingsRepositoryImpl(db.database),
            cdnManager = CdnManager(api),
        )
    }

    @Test
    fun timelineChannelIdsCarryTheirNamespaceAndParseBack() {
        assertEquals("timeline:4", nmbTimelineChannelId(4))
        assertEquals(4L to true, parseNmbChannelId("timeline:4"))
        // A bare number stays a board: old caches, deep links and routes use it.
        assertEquals(4L to false, parseNmbChannelId("4"))
        assertNull(parseNmbChannelId("timeline:"))
        assertNull(parseNmbChannelId("board:4"))
    }

    @Test
    fun aTimelineChannelIsRequestedAsATimelineAndKeepsItsNamespaceOnTopics() = runBlocking {
        TestDb().use { db ->
            // 时间线 4 与版块 4 在服务端是同号但不同接口；目录里必须能区分，
            // 否则 Compose 列表出现重复 key，点开时间线还会拉成版块。
            ktorfitContract(json("/timeline", forumThreads(1..19))).use { contract ->
                val source = contract.source(db)

                val page = source.getChannelTopicsPage(
                    channelId = "timeline:4",
                    request = PageRequest(limit = 19, queryFingerprint = "all"),
                ).getOrThrow()

                assertEquals("/timeline", contract.harness.requests.single().path)
                assertEquals(
                    "4",
                    contract.harness.requests.single().queryParameters()["id"]?.single(),
                )
                assertEquals("timeline:4", page.items.first().channelId)
            }
        }
    }

    @Test
    fun aReplyFromTheThreadAuthorIsMarkedAsTheOriginalPoster() = runBlocking {
        // NMB identifies the 楼主 by `user_hash`; without this the desktop badge never shows
        // while the legacy list derived it from the author id.
        TestDb().use { db ->
            val body = """{"id":1001,"fid":4,"ReplyCount":2,"img":"","ext":"",""" +
                """"now":"2026-01-02(五)03:04:05","user_hash":"po-hash","name":"楼主",""" +
                """"title":"串标题","content":"PO 内容","sage":0,"admin":0,"Hide":0,""" +
                """"Replies":[""" +
                """{"id":11,"user_hash":"po-hash","admin":0,"title":"无标题",""" +
                """"now":"2026-01-02(五)03:05:00","content":"楼主的回复","img":"","ext":"","name":"楼主"},""" +
                """{"id":12,"user_hash":"other","admin":0,"title":"无标题",""" +
                """"now":"2026-01-02(五)03:06:00","content":"别人的回复","img":"","ext":"","name":"路人"}]}"""
            ktorfitContract(json("/thread", body)).use { contract ->
                val page = contract.source(db).getTopicCommentsPage(
                    threadId = "1001",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 19, queryFingerprint = "all"),
                ).getOrThrow()

                assertTrue(page.items.first { it.id == "11" }.isPo)
                assertFalse(page.items.first { it.id == "12" }.isPo)
            }
        }
    }

    @Test
    fun aTopicCarriesTheBoardNameFromTheCatalogInsteadOfAnEmptyString() = runBlocking {
        // NMB payloads carry `fid` but no name; the catalog does. Without this join every
        // subscription/search card rendered a dangling `nmb · `.
        TestDb().use { db ->
            db.database.channelQueries.insertChannel(
                ai.saniou.thread.domain.model.forum.Channel(
                    id = "4",
                    name = "综合版1",
                    displayName = "综合版1",
                    description = "",
                    descriptionText = null,
                    groupId = "1",
                    groupName = "综合",
                    sourceName = "nmb",
                    sourceId = "nmb",
                    sort = 0,
                    topicCount = null,
                    postCount = null,
                    autoDelete = null,
                ).toEntity(),
            )
            ktorfitContract(json("/showf", forumThreads(1..19))).use { contract ->
                val page = contract.source(db).getChannelTopicsPage(
                    channelId = "4",
                    request = PageRequest(limit = 19, queryFingerprint = "all"),
                ).getOrThrow()

                assertEquals("综合版1", page.items.first().channelName)
            }
        }
    }

    private fun json(path: String, body: String) =
        FixtureExchange(HttpMethod.Get, path, 200, body = body)

    private fun forumThreads(ids: IntRange): String = ids.joinToString(",", "[", "]") { id ->
        """{"id":$id,"fid":4,"ReplyCount":3,"img":"","ext":"",""" +
            """"now":"2026-01-02(五)03:04:05","user_hash":"hash-$id","name":"无名氏",""" +
            """"title":"串 $id","content":"内容","sage":0,"admin":0,"Hide":0,"Replies":[]}"""
    }

    private fun thread(replyCount: Int, replies: IntRange): String {
        val body = replies.joinToString(",") { id ->
            """{"id":$id,"user_hash":"reply-$id","admin":0,"title":"无标题",""" +
                """"now":"2026-01-02(五)03:05:00","content":"回复 $id","img":"","ext":"",""" +
                """"name":"无名氏"}"""
        }
        return """{"id":1001,"fid":4,"ReplyCount":$replyCount,"img":"","ext":"",""" +
            """"now":"2026-01-02(五)03:04:05","user_hash":"po-hash","name":"无名氏",""" +
            """"title":"串标题","content":"PO 内容","sage":0,"admin":0,"Hide":0,""" +
            """"Replies":[$body]}"""
    }

    /** 越过末尾的页：`Replies` 只有 Tips 哨兵（id 9999999）。 */
    private fun tipsOnlyPage(replyCount: Int): String =
        """{"id":1001,"fid":4,"ReplyCount":$replyCount,"img":"","ext":"",""" +
            """"now":"2026-01-02(五)03:04:05","user_hash":"po-hash","name":"无名氏",""" +
            """"title":"串标题","content":"PO 内容","sage":0,"admin":0,"Hide":0,""" +
            """"Replies":[{"id":9999999,"user_hash":"Tips","admin":0,"title":"无标题",""" +
            """"now":"2026-01-02(五)03:05:00","content":"<font color=\"#789922\">回应有 1 篇被省略</font>",""" +
            """"img":"","ext":"","name":"Tips"}]}"""
}
