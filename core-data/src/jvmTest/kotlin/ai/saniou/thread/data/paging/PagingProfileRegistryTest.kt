package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PagingKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Wave 1 分页档案注册表一致性测试：逐 source 家族 × surface 断言
 * 页码基准、页大小、总数支持与跳页能力，并覆盖未知 source/surface
 * 的确定性回退。
 */
class PagingProfileRegistryTest {

    // ---- Discourse ----

    @Test
    fun discourseFeedAndChannelAreZeroBasedNumberedWithExactPageJump() {
        for (surface in listOf("feed", "channel")) {
            val profile = PagingProfileRegistry.pagingProfile("discourse", surface)

            assertEquals(PagingKind.NUMBERED, profile.kind)
            assertEquals(30, profile.pageSize)
            assertEquals(0, profile.pageBase)
            assertTrue(profile.supportsBackward)
            assertFalse(profile.supportsTotalItems)
            assertFalse(profile.supportsTotalPages)
            assertEquals(JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT), profile.jump)
        }
    }

    @Test
    fun discourseSearchIsOneBasedNumberedWithExactPageJump() {
        val profile = PagingProfileRegistry.pagingProfile("discourse", "search")

        assertEquals(PagingKind.NUMBERED, profile.kind)
        assertEquals(30, profile.pageSize)
        assertEquals(1, profile.pageBase)
        assertEquals(JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT), profile.jump)
    }

    @Test
    fun discourseTopicIsWindowWithExactPostNumberJump() {
        val profile = PagingProfileRegistry.pagingProfile("discourse", "topic")

        assertEquals(PagingKind.WINDOW, profile.kind)
        assertEquals(20, profile.pageSize)
        assertNull(profile.pageBase)
        assertTrue(profile.supportsBackward)
        assertEquals(JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.EXACT), profile.jump)
    }

    @Test
    fun discourseCommentsIsOneBasedNumberedWithoutJump() {
        val profile = PagingProfileRegistry.pagingProfile("discourse", "comments")

        assertEquals(PagingKind.NUMBERED, profile.kind)
        assertEquals(20, profile.pageSize)
        assertEquals(1, profile.pageBase)
        assertFalse(profile.supportsJump)
    }

    // ---- Tieba ----

    @Test
    fun tiebaFeedAndChannelAreOneBasedNumberedWithExactPageJump() {
        for (surface in listOf("feed", "channel")) {
            val profile = PagingProfileRegistry.pagingProfile("tieba", surface)

            assertEquals(PagingKind.NUMBERED, profile.kind)
            assertEquals(30, profile.pageSize)
            assertEquals(1, profile.pageBase)
            assertEquals(JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT), profile.jump)
        }
    }

    @Test
    fun tiebaTopicAndCommentsAreZeroBasedWithNearestPageFloorJump() {
        for (surface in listOf("topic", "comments")) {
            val profile = PagingProfileRegistry.pagingProfile("tieba", surface)

            assertEquals(PagingKind.NUMBERED, profile.kind)
            assertEquals(30, profile.pageSize)
            // Official pbPage `pn` starts at 0 (TiebaLite `LoadFirstPage`).
            assertEquals(0, profile.pageBase)
            // `total_page` 是页数，不是条数：只声明 supportsTotalPages。
            assertTrue(profile.supportsTotalPages)
            assertFalse(profile.supportsTotalItems)
            assertEquals(
                JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.NEAREST_PAGE),
                profile.jump,
            )
        }
    }

    @Test
    fun tiebaSearchIsOneBasedNumberedWithPageJump() {
        val profile = PagingProfileRegistry.pagingProfile("tieba", "search")

        assertEquals(PagingKind.NUMBERED, profile.kind)
        // `mo/q/search/thread` sends `pn` starting at 1 with `rn` = page size.
        assertEquals(20, profile.pageSize)
        assertEquals(1, profile.pageBase)
        assertTrue(profile.supportsBackward)
        // `has_more` is the only continuation signal: no totals are declared.
        assertFalse(profile.supportsTotalItems)
        assertFalse(profile.supportsTotalPages)
        assertEquals(JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT), profile.jump)
    }

    // ---- NMB ----

    @Test
    fun nmbFeedChannelAndTopicAreOneBasedNumberedWithExactPageJump() {
        for (surface in listOf("feed", "channel", "topic")) {
            val profile = PagingProfileRegistry.pagingProfile("nmb", surface)

            assertEquals(PagingKind.NUMBERED, profile.kind)
            assertEquals(19, profile.pageSize)
            assertEquals(1, profile.pageBase)
            assertFalse(profile.supportsTotalItems)
            assertFalse(profile.supportsTotalPages)
            assertEquals(JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT), profile.jump)
        }
    }

    @Test
    fun nmbCommentsDeclareExactPageJumpWithDerivedPageTotal() {
        val profile = PagingProfileRegistry.pagingProfile("nmb", "comments")

        assertEquals(PagingKind.NUMBERED, profile.kind)
        assertEquals(19, profile.pageSize)
        assertEquals(1, profile.pageBase)
        // 串载荷带 `ReplyCount`（条数）；固定 19 条/页，页数由 ceil(replyCount/19) 得到。
        assertTrue(profile.supportsTotalItems)
        assertTrue(profile.supportsTotalPages)
        assertEquals(
            JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT, requiresTotal = false),
            profile.jump,
        )
    }

    @Test
    fun nmbSearchIsTheLocalCacheAndStillPages() {
        val profile = PagingProfileRegistry.pagingProfile("nmb", "search")

        assertEquals(PagingKind.NUMBERED, profile.kind)
        // The cache adapter pages with LIMIT/OFFSET and a real count.
        assertEquals(20, profile.pageSize)
        assertEquals(1, profile.pageBase)
        assertEquals(JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT), profile.jump)
    }

    // ---- Social ----

    @Test
    fun socialTimelineIsCursorWithoutJump() {
        val profile = PagingProfileRegistry.pagingProfile("social", "timeline")

        assertEquals(PagingKind.CURSOR, profile.kind)
        assertEquals(40, profile.pageSize)
        assertNull(profile.pageBase)
        assertFalse(profile.supportsBackward)
        assertFalse(profile.supportsJump)
    }

    // ---- Local ----

    @Test
    fun localSurfacesAreKeysetWithTotalAndNoJump() {
        val pageSizes = mapOf(
            "library" to 30,
            "inbox" to 50,
            "reader" to 40,
            // History and read-later are the two Wave 4 local surfaces.
            "history" to 30,
            "read-later" to 30,
        )
        for ((surface, pageSize) in pageSizes) {
            val profile = PagingProfileRegistry.pagingProfile("local", surface)

            assertEquals(PagingKind.LOCAL_KEYSET, profile.kind)
            assertEquals(pageSize, profile.pageSize)
            assertNull(profile.pageBase)
            assertTrue(profile.supportsTotalItems)
            assertFalse(profile.supportsTotalPages)
            assertFalse(profile.supportsJump)
            assertFalse(profile.supportsBackward)
        }
    }

    // ---- Connector surfaces (profile / chat) ----

    @Test
    fun connectorSurfacesAreZeroBasedNumberedWithoutMoreOrJumpPromises() {
        val profileSurfaces = listOf(
            PagingSurfaces.PROFILE_TOPICS,
            PagingSurfaces.PROFILE_ACTIONS,
            PagingSurfaces.PROFILE_FOLLOWERS,
        )
        for (surface in profileSurfaces) {
            val profile = PagingProfileRegistry.pagingProfile(PROFILE_CONNECTOR_FAMILY, surface)

            assertEquals(PagingKind.NUMBERED, profile.kind)
            assertEquals(30, profile.pageSize)
            assertEquals(0, profile.pageBase)
            // 连接器没有声明条数/页数，适配器不得从满页推断“还有”。
            assertFalse(profile.supportsTotalItems)
            assertFalse(profile.supportsTotalPages)
            assertFalse(profile.supportsBackward)
            assertFalse(profile.supportsJump)
        }

        val pm = PagingProfileRegistry.pagingProfile(CHAT_CONNECTOR_FAMILY, PagingSurfaces.CHAT_PM)
        assertEquals(PagingKind.NUMBERED, pm.kind)
        assertEquals(0, pm.pageBase)
        assertFalse(pm.supportsTotalItems)
        assertFalse(pm.supportsJump)
    }

    // ---- Fallbacks ----

    @Test
    fun unknownSourceFallsBackDeterministically() {
        val first = PagingProfileRegistry.pagingProfile("unknown-source", "feed")
        val second = PagingProfileRegistry.pagingProfile("unknown-source", "feed")

        assertEquals(first, second)
        assertEquals(PagingKind.NUMBERED, first.kind)
        assertEquals(30, first.pageSize)
        assertEquals(1, first.pageBase)
        assertFalse(first.supportsJump)

        assertEquals(
            JumpCapability(JumpTarget.PAGE, JumpAccuracy.UNSUPPORTED),
            PagingProfileRegistry.jumpCapability("unknown-source", "feed"),
        )
    }

    @Test
    fun knownFamilyUnknownSurfaceFallsBackToFamilyDefault() {
        val profile = PagingProfileRegistry.pagingProfile("tieba", "not-a-surface")

        assertEquals(PagingKind.NUMBERED, profile.kind)
        assertEquals(30, profile.pageSize)
        assertEquals(1, profile.pageBase)
        assertFalse(profile.supportsJump)

        assertEquals(
            JumpCapability(JumpTarget.PAGE, JumpAccuracy.UNSUPPORTED),
            PagingProfileRegistry.jumpCapability("tieba", "not-a-surface"),
        )
    }

    @Test
    fun jumpCapabilityMirrorsDeclaredProfile() {
        assertEquals(
            JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.EXACT),
            PagingProfileRegistry.jumpCapability("discourse", "topic"),
        )
        assertEquals(
            JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT),
            PagingProfileRegistry.jumpCapability("nmb", "channel"),
        )
        assertEquals(
            JumpCapability(JumpTarget.PAGE, JumpAccuracy.UNSUPPORTED),
            PagingProfileRegistry.jumpCapability("social", "timeline"),
        )
    }
}
