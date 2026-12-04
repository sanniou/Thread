package ai.saniou.thread.data.source.nmb

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.ktorfitContract
import ai.saniou.thread.data.contract.queryParameters
import ai.saniou.thread.data.manager.CdnManager
import ai.saniou.thread.data.paging.PageTokenCodec
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.data.paging.pagingQueryFingerprint
import ai.saniou.thread.data.repository.SettingsRepositoryImpl
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.nmb.remote.createNmbXdApi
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
    fun commentPagesAreOneBasedAndTokenCarriesTheNextPage() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                json("/thread", thread(replies = 1..5)),
                json("/thread", thread(replies = 6..10)),
            ).use { contract ->
                val source = contract.source(db)

                val first = source.getTopicCommentsPage(
                    threadId = "1001",
                    isPoOnly = false,
                    isReverse = false,
                    request = PageRequest(limit = 19, queryFingerprint = "po:0;rev:0"),
                ).getOrThrow()
                assertEquals(1, first.pageIndex)
                // 第一页包含主楼（1 条）+ 5 条回复。
                assertEquals(6, first.items.size)
                // `ReplyCount` 是服务端声明的回复条数（不含主楼）。
                assertEquals(5L, first.totalItems)
                assertNull(first.totalPages, "NMB has no server page count")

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
                // 第二页没有主楼，只有 5 条回复。
                assertEquals(5, second.items.size)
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
    fun aTokenFromAnotherThreadIsRejectedAsStale() = runBlocking {
        TestDb().use { db ->
            ktorfitContract(
                json("/thread", thread(replies = 1..5)),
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

    private fun json(path: String, body: String) =
        FixtureExchange(HttpMethod.Get, path, 200, body = body)

    private fun forumThreads(ids: IntRange): String = ids.joinToString(",", "[", "]") { id ->
        """{"id":$id,"fid":4,"ReplyCount":3,"img":"","ext":"",""" +
            """"now":"2026-01-02(五)03:04:05","user_hash":"hash-$id","name":"无名氏",""" +
            """"title":"串 $id","content":"内容","sage":0,"admin":0,"Hide":0,"Replies":[]}"""
    }

    private fun thread(replies: IntRange): String {
        val body = replies.joinToString(",") { id ->
            """{"id":$id,"user_hash":"reply-$id","admin":0,"title":"无标题",""" +
                """"now":"2026-01-02(五)03:05:00","content":"回复 $id","img":"","ext":"",""" +
                """"name":"无名氏"}"""
        }
        return """{"id":1001,"fid":4,"ReplyCount":${replies.last()},"img":"","ext":"",""" +
            """"now":"2026-01-02(五)03:04:05","user_hash":"po-hash","name":"无名氏",""" +
            """"title":"串标题","content":"PO 内容","sage":0,"admin":0,"Hide":0,""" +
            """"Replies":[$body]}"""
    }
}
