package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.domain.paging.PagingKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * 家族解析：注册表按规范家族（`discourse`）声明档案，而 Discourse 实例 id 由用户配置，
 * 所以必须用 `SourceDescriptor.type` 解析，不能从 id 字符串猜测。
 */
class PagingFamilyTest {

    @Test
    fun customDiscourseInstanceResolvesTheDiscourseProfile() {
        val family = PagingFamily.of("linuxdo", SourceType.DISCOURSE)

        assertEquals("linuxdo", family.sourceId)
        assertEquals("discourse", family.family)

        val profile = family.profile(PagingSurfaces.FEED)
        assertEquals(PagingKind.NUMBERED, profile.kind)
        assertEquals(0, profile.pageBase)
        assertEquals(30, profile.pageSize)

        val topic = family.profile(PagingSurfaces.TOPIC)
        assertEquals(PagingKind.WINDOW, topic.kind)
        assertEquals(JumpTarget.POST_NUMBER, topic.jump?.target)
        assertEquals(JumpAccuracy.EXACT, topic.jump?.accuracy)
    }

    @Test
    fun descriptorTypeDecidesTheFamilyNotTheId() {
        // 实例 id 里含 "tieba" 也不能改变家族：类型才是声明（`SourceDescriptor.type`）。
        val descriptor = SourceDescriptor(
            id = "tieba-mirror",
            type = SourceType.DISCOURSE,
            displayName = "Discourse mirror",
            baseUrl = "https://forum.example",
        )
        val family = PagingFamily.of(descriptor.id, descriptor.type)

        assertEquals("discourse", family.family)
        assertEquals(1, family.profile(PagingSurfaces.SEARCH).pageBase)
    }

    @Test
    fun builtInFamiliesMapToTheirOwnProfiles() {
        assertEquals("tieba", PagingFamily.of("tieba", SourceType.TIEBA).family)
        assertEquals("nmb", PagingFamily.of("nmb", SourceType.NMB).family)

        val tiebaComments = PagingFamily.of("tieba", SourceType.TIEBA)
            .profile(PagingSurfaces.COMMENTS)
        assertEquals(1, tiebaComments.pageBase)
        assertTrue(tiebaComments.supportsTotalPages)
        assertFalse(tiebaComments.supportsTotalItems)
        assertEquals(JumpAccuracy.NEAREST_PAGE, tiebaComments.jump?.accuracy)

        val nmbComments = PagingFamily.of("nmb", SourceType.NMB).profile(PagingSurfaces.COMMENTS)
        assertEquals(19, nmbComments.pageSize)
        assertTrue(nmbComments.supportsTotalItems)
        assertFalse(nmbComments.supportsTotalPages)
    }

    @Test
    fun tokenSourceIdStaysTheInstanceIdWhileTheProfileUsesTheFamily() {
        val a = PagingFamily.of("linuxdo", SourceType.DISCOURSE)
        val b = PagingFamily.of("meta", SourceType.DISCOURSE)

        assertEquals(a.profile(PagingSurfaces.FEED), b.profile(PagingSurfaces.FEED))
        assertNotEquals(a.sourceId, b.sourceId)
    }

    @Test
    fun unknownConnectorTypeFallsBackToTheDeterministicProfile() {
        val family = PagingFamily.of("plugin-x", SourceType("activitypub"))

        assertEquals("activitypub", family.family)
        val profile = family.profile("timeline")
        assertEquals(1, profile.pageBase)
        assertEquals(30, profile.pageSize)
        assertEquals(JumpAccuracy.UNSUPPORTED, family.jumpCapability("feed").accuracy)
    }
}