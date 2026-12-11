package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingKind
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ai.saniou.thread.domain.paging.LocalPagingQueries

/**
 * 连接器令牌助手的契约测试：页码 0/1/2 的换算、满页不伪造 next、过期查询的
 * 重开信号，以及“只有真实 more 信号才产生令牌”的规则。
 */
class ConnectorPageTokensTest {

    private fun topicsTokens(
        sourceId: String = "discourse",
        userId: String = "alice",
    ): ConnectorPageTokens = ConnectorPageTokens(
        family = PagingFamily(sourceId = sourceId, family = PROFILE_CONNECTOR_FAMILY),
        surface = PagingSurfaces.PROFILE_TOPICS,
        query = LocalPagingQueries.profileTopics(sourceId, userId),
    )

    @Test
    fun pageZeroOneTwoMapToTheConnectorsOwnPageNumbers() {
        val tokens = topicsTokens()

        assertEquals(0, tokens.nativePageOf(tokens.request(PageAnchor.Start)))
        assertEquals(1, tokens.nativePageOf(tokens.request(PageAnchor.After(tokens.encode(1)))))
        assertEquals(2, tokens.nativePageOf(tokens.request(PageAnchor.After(tokens.encode(2)))))

        assertEquals(0, tokens.decode(tokens.encode(0)))
        assertEquals(2, tokens.decode(tokens.encode(2)))
        assertEquals(0, tokens.pageBase)
        assertEquals(30, tokens.pageSize)
    }

    @Test
    fun aPageWithoutMoreHasNoNextTokenEvenWhenItIsFull() {
        val tokens = topicsTokens()
        val fullPage = List(30) { "t$it" }

        val page = tokens.page(fullPage, nativePage = 0, hasMore = false)

        assertEquals(30, page.items.size)
        assertNull(page.next)
        assertFalse(page.hasMore)
        // 连接器表面仅向前：不伪造反向游标。
        assertNull(page.previous)
        assertEquals(1, page.pageIndex)
    }

    @Test
    fun anEmptyPageNeverProducesATokenEvenIfTheAdapterClaimsMore() {
        val tokens = topicsTokens()

        val page = tokens.page(emptyList<String>(), nativePage = 1, hasMore = true)

        assertNull(page.next)
        assertFalse(page.hasMore)
    }

    @Test
    fun aPageWithARealMoreSignalPointsAtTheFollowingNativePage() {
        val tokens = topicsTokens()

        val page = tokens.page(listOf("t1"), nativePage = 1, hasMore = true)

        assertTrue(page.hasMore)
        assertEquals(2, tokens.decode(checkNotNull(page.next)))
        assertEquals(2, page.pageIndex)
    }

    @Test
    fun anotherQueryIsStaleAndRestartsTheSurface() {
        val alice = topicsTokens(userId = "alice")
        val bob = topicsTokens(userId = "bob")

        assertFailsWith<StalePageToken> {
            alice.nativePageOf(PageRequest(anchor = PageAnchor.After(bob.encode(1)), limit = 30, queryFingerprint = LocalPagingQueries.profileTopics("discourse", "alice")))
        }
    }

    @Test
    fun aPagePayloadWearingAnotherKindIsInvalid() {
        val tokens = topicsTokens()
        val wrongKind = PageToken(
            PageTokenCodec.encode(
                source = "discourse",
                surface = PagingSurfaces.PROFILE_TOPICS,
                query = LocalPagingQueries.profileTopics("discourse", "alice"),
                kind = PagingKind.CURSOR,
                payload = buildJsonObject { put("page", 1) },
            )
        )

        assertFailsWith<InvalidPageToken> { tokens.decode(wrongKind) }
        // 锚点路径同样走带 kind 校验的解码，而不是绕过它。
        assertFailsWith<InvalidPageToken> {
            tokens.nativePageOf(
                PageRequest(
                    anchor = PageAnchor.After(wrongKind),
                    limit = 30,
                    queryFingerprint = LocalPagingQueries.profileTopics("discourse", "alice"),
                ),
            )
        }
    }

    @Test
    fun anotherSourceOrSurfaceIsInvalid() {
        val otherSource = ConnectorPageTokens(
            family = PagingFamily(sourceId = "nmb", family = PROFILE_CONNECTOR_FAMILY),
            surface = PagingSurfaces.PROFILE_TOPICS,
            query = LocalPagingQueries.profileTopics("nmb", "alice"),
        )
        val tokens = topicsTokens()
        val otherSurface = ConnectorPageTokens(
            family = PagingFamily(sourceId = "discourse", family = PROFILE_CONNECTOR_FAMILY),
            surface = PagingSurfaces.PROFILE_ACTIONS,
            query = LocalPagingQueries.profileActions("discourse", "alice", "Activity", null),
        )

        assertFailsWith<InvalidPageToken> { tokens.decode(otherSource.encode(0)) }
        assertFailsWith<InvalidPageToken> { tokens.decode(otherSurface.encode(0)) }
    }

    @Test
    fun backwardAndJumpAnchorsAreRejectedInsteadOfFaked() {
        val tokens = topicsTokens()

        assertFailsWith<IllegalArgumentException> {
            tokens.nativePageOf(
                PageRequest(
                    anchor = PageAnchor.Before(tokens.encode(1)),
                    limit = 30,
                    queryFingerprint = LocalPagingQueries.profileTopics("discourse", "alice"),
                ),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            tokens.nativePageOf(
                PageRequest(
                    anchor = PageAnchor.Index(page = 2),
                    limit = 30,
                    queryFingerprint = LocalPagingQueries.profileTopics("discourse", "alice"),
                ),
            )
        }
    }

    @Test
    fun theFingerprintAndTheRequestLimitAreTheOnlyOnesTheSurfaceAccepts() {
        val tokens = topicsTokens()
        val canonical = LocalPagingQueries.profileTopics("discourse", "alice")

        assertFailsWith<IllegalArgumentException> {
            tokens.nativePageOf(PageRequest(PageAnchor.Start, limit = 10, queryFingerprint = canonical))
        }
        assertFailsWith<StalePageToken> {
            tokens.nativePageOf(PageRequest(PageAnchor.Start, limit = 30, queryFingerprint = "other"))
        }
    }

    @Test
    fun connectorFingerprintsBindTheInstanceAndTheScope() {
        // Adapter 与任何仓库都必须得到逐字节相同的指纹，否则令牌会被判过期。
        assertEquals(
            LocalPagingQueries.profileTopics("discourse", "alice"),
            LocalPagingQueries.profileTopics(" discourse ", " alice "),
        )
        assertTrue(
            LocalPagingQueries.profileTopics("discourse", "alice") !=
                LocalPagingQueries.profileTopics("discourse", "bob"),
        )
        assertTrue(
            LocalPagingQueries.profileTopics("discourse", "alice") !=
                LocalPagingQueries.profileTopics("nmb", "alice"),
        )
        assertTrue(
            LocalPagingQueries.profileActions("discourse", "alice", "Activity", "1") !=
                LocalPagingQueries.profileActions("discourse", "alice", "Activity", "15"),
        )
        assertTrue(
            LocalPagingQueries.profileActions("discourse", "alice", "Replies", "5") !=
                LocalPagingQueries.profileActions("discourse", "alice", "Activity", "5"),
        )
        assertTrue(
            LocalPagingQueries.profileFollowers("discourse", "alice", "Followers") !=
                LocalPagingQueries.profileFollowers("discourse", "alice", "Following"),
        )
        assertTrue(
            LocalPagingQueries.chatPm("discourse", "Inbox") !=
                LocalPagingQueries.chatPm("discourse", "Archive"),
        )
    }

    @Test
    fun pmTokensUseTheChatFamilyAndMapZeroBasePages() {
        val tokens = ConnectorPageTokens(
            family = PagingFamily(sourceId = "discourse", family = CHAT_CONNECTOR_FAMILY),
            surface = PagingSurfaces.CHAT_PM,
            query = LocalPagingQueries.chatPm("discourse", "Inbox"),
        )

        assertEquals(0, tokens.nativePageOf(tokens.request(PageAnchor.Start)))
        assertEquals(3, tokens.nativePageOf(tokens.request(PageAnchor.After(tokens.encode(3)))))
        val token: PageToken = tokens.encode(1)
        assertTrue(token.value.contains("\"surface\":\"pm\""))
    }
}
