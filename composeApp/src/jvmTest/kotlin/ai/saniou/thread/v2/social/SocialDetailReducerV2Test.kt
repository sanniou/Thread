package ai.saniou.thread.v2.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    /** The post and conversation are both loaded, which is the steady detail state. */
    private fun withReplies(vararg replies: SocialPostV2): SocialDetailStateV2 =
        SocialDetailReducerV2.reduce(
            ready(),
            SocialDetailEventV2.RepliesLoaded(replies.toList()),
        ).state

    @Test
    fun loadedAsksForTheRealConversationAndKeepsCachedRepliesVisible() {
        val reduction = SocialDetailReducerV2.reduce(
            state(),
            SocialDetailEventV2.Loaded(
                SocialDetailDataV2(
                    post = testSocialPostV2(),
                    parents = listOf(testSocialPostV2(id = "parent-1")),
                    replies = listOf(
                        testSocialPostV2(id = "reply-1"),
                        // The post itself and a parent must never be listed as replies.
                        testSocialPostV2(id = "post-1"),
                        testSocialPostV2(id = "parent-1"),
                    ),
                ),
            ),
        )

        assertEquals(SocialDetailPhaseV2.Ready, reduction.state.phase)
        assertEquals(listOf("reply-1"), reduction.state.replies.map { it.id })
        assertEquals(SocialRepliesPhaseV2.Loading, reduction.state.repliesPhase)
        assertEquals(
            listOf(SocialDetailEffectV2.LoadReplies(SOCIAL_SOURCE_ID, "post-1")),
            reduction.effects,
        )
    }

    @Test
    fun aConversationFailureKeepsCachedRepliesAndOffersARetry() {
        val withError = SocialDetailReducerV2.reduce(
            withReplies(testSocialPostV2(id = "reply-1")),
            SocialDetailEventV2.RepliesFailed("HTTP 500"),
        ).state

        assertEquals(SocialRepliesPhaseV2.Failed, withError.repliesPhase)
        assertEquals("HTTP 500", withError.repliesError)
        // The cached reply row survives the failure instead of blanking the section.
        assertEquals(listOf("reply-1"), withError.replies.map { it.id })
        assertFalse(withError.repliesAreEmpty)

        val retry = SocialDetailReducerV2.reduce(withError, SocialDetailEventV2.RetryReplies)
        assertEquals(SocialRepliesPhaseV2.Loading, retry.state.repliesPhase)
        assertNull(retry.state.repliesError)
        assertEquals(
            listOf(SocialDetailEffectV2.LoadReplies(SOCIAL_SOURCE_ID, "post-1")),
            retry.effects,
        )
    }

    @Test
    fun anEmptyConversationIsReadyAndEmptyNotFailed() {
        val state = withReplies()

        assertEquals(SocialRepliesPhaseV2.Ready, state.repliesPhase)
        assertTrue(state.repliesAreEmpty)
        assertNull(state.repliesError)
    }

    @Test
    fun conversationRowsDeduplicateAgainstThePostAndItsParents() {
        val state = SocialDetailReducerV2.reduce(
            ready(),
            SocialDetailEventV2.RepliesLoaded(
                listOf(
                    testSocialPostV2(id = "reply-1"),
                    testSocialPostV2(id = "reply-1"),
                    testSocialPostV2(id = "post-1"),
                    testSocialPostV2(id = "parent-1"),
                ),
            ),
        ).state

        assertEquals(listOf("reply-1"), state.replies.map { it.id })
    }

    @Test
    fun aReplyRowOpensItsOwnRoute() {
        val state = withReplies(testSocialPostV2(id = "reply-1"))

        val reduction = SocialDetailReducerV2.reduce(
            state,
            SocialDetailEventV2.OpenReply("reply-1"),
        )

        val effect = reduction.effects.single() as SocialDetailEffectV2.OpenItem
        assertEquals("reply-1", effect.item.id)
        assertTrue(
            SocialDetailReducerV2.reduce(state, SocialDetailEventV2.OpenReply("ghost")).effects.isEmpty(),
        )
    }

    @Test
    fun retryResetsTheConversationPhaseToo() {
        val failed = SocialDetailReducerV2.reduce(
            ready(),
            SocialDetailEventV2.RepliesFailed("超时"),
        ).state

        val reduction = SocialDetailReducerV2.reduce(failed, SocialDetailEventV2.Retry)

        assertEquals(SocialRepliesPhaseV2.Loading, reduction.state.repliesPhase)
        assertNull(reduction.state.repliesError)
    }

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
