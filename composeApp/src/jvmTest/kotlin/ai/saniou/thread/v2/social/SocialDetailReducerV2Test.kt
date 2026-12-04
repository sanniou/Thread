package ai.saniou.thread.v2.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pure detail reducer: cached read, missing post, interactions and real links. */
class SocialDetailReducerV2Test {

    private fun state(): SocialDetailStateV2 = SocialDetailStateV2(
        sourceId = SOCIAL_SOURCE_ID,
        postId = "post-1",
        link = "https://social.example/@jia/post-1",
    )

    private fun ready(): SocialDetailStateV2 = SocialDetailReducerV2.reduce(
        state(),
        SocialDetailEventV2.Loaded(
            SocialDetailDataV2(
                post = testSocialPostV2(),
                parents = listOf(testSocialPostV2(id = "parent-1")),
            ),
        ),
    ).state

    @Test
    fun retryReadsTheRouteIdentity() {
        val reduction = SocialDetailReducerV2.reduce(state(), SocialDetailEventV2.Retry)

        assertEquals(
            listOf(SocialDetailEffectV2.Load(SOCIAL_SOURCE_ID, "post-1")),
            reduction.effects,
        )
        assertEquals(SocialDetailPhaseV2.Loading, reduction.state.phase)
    }

    @Test
    fun loadedCarriesThePostAndItsCachedParentChain() {
        val state = ready()

        assertEquals(SocialDetailPhaseV2.Ready, state.phase)
        assertEquals("post-1", state.post?.id)
        assertEquals(listOf("parent-1"), state.parents.map { it.id })
        assertTrue(state.canOpenOriginal)
    }

    @Test
    fun aPostThatIsNotCachedIsReportedAsMissingNotFabricated() {
        val state = SocialDetailReducerV2.reduce(state(), SocialDetailEventV2.Missing).state

        assertEquals(SocialDetailPhaseV2.Missing, state.phase)
        assertNull(state.post)
        // The canonical link from the entry still allows a real open action.
        assertEquals("https://social.example/@jia/post-1", state.canonicalUrl)
        assertTrue(state.canOpenOriginal)
    }

    @Test
    fun aFailedReadKeepsTheErrorForTheRetryPane() {
        val state = SocialDetailReducerV2.reduce(
            state(),
            SocialDetailEventV2.LoadFailed("数据库损坏"),
        ).state

        assertEquals(SocialDetailPhaseV2.Missing, state.phase)
        assertEquals("数据库损坏", state.errorMessage)
    }

    @Test
    fun anInteractionTogglesOptimisticallyAndRollsBackOnFailure() {
        val pending = SocialDetailReducerV2.reduce(
            ready(),
            SocialDetailEventV2.ToggleInteraction(SocialInteraction.LIKE),
        )
        val optimistic = pending.state.post!!
        assertTrue(optimistic.active(SocialInteraction.LIKE))
        assertEquals(4, optimistic.count(SocialInteraction.LIKE))
        assertTrue(pending.state.isPending)
        assertEquals(1, pending.effects.size)

        val failed = SocialDetailReducerV2.reduce(
            pending.state,
            SocialDetailEventV2.InteractionFailed(SocialInteraction.LIKE, "服务器拒绝了这次操作"),
        ).state
        assertEquals(3, failed.post!!.count(SocialInteraction.LIKE))
        assertTrue(!failed.post!!.active(SocialInteraction.LIKE))
        assertEquals("服务器拒绝了这次操作", failed.notice)
        assertTrue(!failed.isPending)
    }

    @Test
    fun interactionsThePostDoesNotPermitAreIgnored() {
        val state = SocialDetailReducerV2.reduce(
            state(),
            SocialDetailEventV2.Loaded(
                SocialDetailDataV2(
                    post = testSocialPostV2(
                        permitted = setOf(SocialInteraction.LIKE),
                        counts = mapOf(SocialInteraction.LIKE to 1),
                    ),
                ),
            ),
        ).state

        val reduction = SocialDetailReducerV2.reduce(
            state,
            SocialDetailEventV2.ToggleInteraction(SocialInteraction.BOOKMARK),
        )
        assertTrue(reduction.effects.isEmpty())
        assertEquals(state, reduction.state)
    }

    @Test
    fun succeededInteractionTakesTheServerCounts() {
        val pending = SocialDetailReducerV2.reduce(
            ready(),
            SocialDetailEventV2.ToggleInteraction(SocialInteraction.BOOKMARK),
        ).state

        val succeeded = SocialDetailReducerV2.reduce(
            pending,
            SocialDetailEventV2.InteractionSucceeded(
                testSocialPostV2(
                    counts = mapOf(SocialInteraction.BOOKMARK to 5),
                    active = setOf(SocialInteraction.BOOKMARK),
                ),
            ),
        ).state

        assertEquals(5, succeeded.post!!.count(SocialInteraction.BOOKMARK))
        assertTrue(!succeeded.isPending)
    }

    @Test
    fun parentAndOriginalActionsAreRealRoutes() {
        val parent = SocialDetailReducerV2.reduce(ready(), SocialDetailEventV2.OpenParent("parent-1"))
        val effect = parent.effects.single() as SocialDetailEffectV2.OpenItem
        assertEquals("parent-1", effect.item.id)

        assertEquals(
            listOf(SocialDetailEffectV2.OpenExternal("https://social.example/@jia/post-1")),
            SocialDetailReducerV2.reduce(ready(), SocialDetailEventV2.OpenOriginal).effects,
        )
        assertEquals(
            listOf(SocialDetailEffectV2.CopyToClipboard("https://social.example/@jia/post-1")),
            SocialDetailReducerV2.reduce(ready(), SocialDetailEventV2.CopyLink).effects,
        )
        assertEquals(
            listOf(
                SocialDetailEffectV2.ShareItem("岛民甲", "https://social.example/@jia/post-1"),
            ),
            SocialDetailReducerV2.reduce(ready(), SocialDetailEventV2.Share).effects,
        )
    }

    @Test
    fun anUncachedPostWithoutALinkCannotOpenAnything() {
        val state = SocialDetailStateV2(sourceId = SOCIAL_SOURCE_ID, postId = "post-1")

        val reduction = SocialDetailReducerV2.reduce(state, SocialDetailEventV2.OpenOriginal)
        assertTrue(reduction.effects.isEmpty())
        assertEquals("该动态没有可打开的原文链接", reduction.state.notice)
    }
}
