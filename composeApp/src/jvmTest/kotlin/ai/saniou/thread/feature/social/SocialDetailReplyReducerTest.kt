package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pure reply-composer transitions.
 *
 * The composer is a small state machine: open with a real target, edit, submit once,
 * then either close on the server's status or stay open with the draft and the
 * server's message. Nothing here is optimistic, so "success" is the only path that
 * appends a row.
 */
class SocialDetailReplyReducerTest {

    private fun readyState(replySupported: Boolean = true): SocialDetailState {
        val loaded = SocialDetailReducer.reduce(
            SocialDetailState(sourceId = SOCIAL_SOURCE_ID, postId = "post-1"),
            SocialDetailEvent.Loaded(
                SocialDetailData(post = testSocialPost(id = "post-1", authorName = "岛民甲")),
            ),
        ).state
        return SocialDetailReducer.reduce(
            loaded,
            SocialDetailEvent.RepliesLoaded(
                listOf(testSocialPost(id = "reply-1", authorName = "回复者")),
            ),
        ).state.let { state ->
            SocialDetailReducer.reduce(
                state,
                SocialDetailEvent.ReplySupportResolved(
                    replySupported = replySupported,
                    contentWarningsSupported = true,
                ),
            ).state
        }
    }

    private fun reduce(
        state: SocialDetailState,
        vararg events: SocialDetailEvent,
    ): SocialDetailReduction = events.fold(SocialDetailReduction(state)) { acc, event ->
        SocialDetailReducer.reduce(acc.state, event)
    }

    @Test
    fun openingBindsTheComposerToTheRequestedTarget() {
        val opened = SocialDetailReducer.reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("reply-1", "回复者"),
        )

        assertTrue(opened.state.composer.isOpen)
        assertEquals("reply-1", opened.state.composer.targetId)
        assertEquals("回复者", opened.state.composer.targetAuthor)
        assertEquals("", opened.state.composer.body)
        assertFalse(opened.state.composer.sending)
        assertTrue(opened.effects.isEmpty(), "opening a composer is not a network effect")
    }

    @Test
    fun openingOnThePostItselfUsesThePostId() {
        val opened = SocialDetailReducer.reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("post-1"),
        )

        assertEquals("post-1", opened.state.composer.targetId)
        assertEquals("岛民甲", opened.state.composer.targetAuthor, "the author is resolved from the row")
    }

    @Test
    fun aSourceThatCannotReplyNeverOpensTheComposer() {
        val opened = SocialDetailReducer.reduce(
            readyState(replySupported = false),
            SocialDetailEvent.ComposeReply("post-1"),
        )

        assertFalse(opened.state.composer.isOpen)
        assertNull(opened.state.composer.targetId)
    }

    @Test
    fun anUnknownTargetOpensNothing() {
        val opened = SocialDetailReducer.reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("not-in-this-pane"),
        )

        assertFalse(opened.state.composer.isOpen)
    }

    @Test
    fun anEmptyOrWhitespaceBodyBlocksSubmitWithoutAnyEffect() {
        val opened = SocialDetailReducer.reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("post-1"),
        ).state
        assertFalse(opened.composer.canSubmit)

        val blank = reduce(
            opened,
            SocialDetailEvent.ReplyBodyChanged("   "),
            SocialDetailEvent.SubmitReply,
        )

        assertFalse(blank.state.composer.sending)
        assertTrue(blank.effects.isEmpty(), "a blank draft must never reach the network")
    }

    @Test
    fun anOverLimitBodyBlocksSubmit() {
        val opened = SocialDetailReducer.reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("post-1"),
        ).state

        val overLimit = reduce(
            opened,
            SocialDetailEvent.ReplyBodyChanged("x".repeat(SocialReplyMaxLength + 1)),
            SocialDetailEvent.SubmitReply,
        )

        assertTrue(overLimit.state.composer.isOverLimit)
        assertFalse(overLimit.state.composer.canSubmit)
        assertTrue(overLimit.effects.isEmpty())
    }

    @Test
    fun submitSendsOneEffectWithTheTrimmedBodyAndWarning() {
        val submitted = reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("reply-1", "回复者"),
            SocialDetailEvent.ReplyBodyChanged("  你好  "),
            SocialDetailEvent.ReplyContentWarningChanged("  剧透  "),
            SocialDetailEvent.SubmitReply,
        )

        val effect = submitted.effects.single() as SocialDetailEffect.SendReply
        assertEquals("reply-1", effect.target.id)
        assertEquals("你好", effect.body)
        assertEquals("剧透", effect.contentWarning)
        assertTrue(submitted.state.composer.sending)
        assertNull(submitted.state.composer.error)
    }

    @Test
    fun aSecondSubmitWhileSendingSendsNothing() {
        val submitted = reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("post-1"),
            SocialDetailEvent.ReplyBodyChanged("你好"),
            SocialDetailEvent.SubmitReply,
        )
        assertEquals(1, submitted.effects.size)

        val again = SocialDetailReducer.reduce(submitted.state, SocialDetailEvent.SubmitReply)
        assertTrue(again.effects.isEmpty(), "an in-flight reply is never sent twice")
    }

    @Test
    fun aWarningIsDroppedWhenTheSourceHasNoContentWarnings() {
        val state = SocialDetailReducer.reduce(
            readyState(),
            SocialDetailEvent.ReplySupportResolved(
                replySupported = true,
                contentWarningsSupported = false,
            ),
        ).state

        val submitted = reduce(
            state,
            SocialDetailEvent.ComposeReply("post-1"),
            SocialDetailEvent.ReplyBodyChanged("你好"),
            SocialDetailEvent.ReplyContentWarningChanged("剧透"),
            SocialDetailEvent.SubmitReply,
        )

        assertNull((submitted.effects.single() as SocialDetailEffect.SendReply).contentWarning)
    }

    @Test
    fun successAppendsTheServerReplyClosesTheComposerAndRaisesOneToast() {
        val submitted = reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("post-1"),
            SocialDetailEvent.ReplyBodyChanged("你好"),
            SocialDetailEvent.SubmitReply,
        )

        val succeeded = SocialDetailReducer.reduce(
            submitted.state,
            SocialDetailEvent.ReplySucceeded(testSocialPost(id = "reply-2", authorName = "我")),
        )

        assertEquals(listOf("reply-1", "reply-2"), succeeded.state.replies.map { it.id })
        assertFalse(succeeded.state.composer.isOpen)
        assertEquals("", succeeded.state.composer.body)
        assertEquals(SocialRepliesPhase.Ready, succeeded.state.repliesPhase)
        assertEquals("回复已发布", succeeded.state.replyToast?.message)
        assertEquals(1L, succeeded.state.replyToast?.id)
    }

    @Test
    fun successNeverDuplicatesARowThatIsAlreadyListed() {
        val submitted = reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("post-1"),
            SocialDetailEvent.ReplyBodyChanged("你好"),
            SocialDetailEvent.SubmitReply,
        )

        val succeeded = SocialDetailReducer.reduce(
            submitted.state,
            SocialDetailEvent.ReplySucceeded(testSocialPost(id = "reply-1")),
        )

        assertEquals(listOf("reply-1"), succeeded.state.replies.map { it.id })
    }

    @Test
    fun twoSuccessesInARowRaiseTwoDistinctToasts() {
        val base = readyState()
        val first = reduce(
            base,
            SocialDetailEvent.ComposeReply("post-1"),
            SocialDetailEvent.ReplyBodyChanged("一"),
            SocialDetailEvent.SubmitReply,
        ).state
        val firstDone = SocialDetailReducer.reduce(
            first,
            SocialDetailEvent.ReplySucceeded(testSocialPost(id = "reply-2")),
        ).state
        val second = reduce(
            firstDone,
            SocialDetailEvent.ComposeReply("post-1"),
            SocialDetailEvent.ReplyBodyChanged("二"),
            SocialDetailEvent.SubmitReply,
        ).state
        val secondDone = SocialDetailReducer.reduce(
            second,
            SocialDetailEvent.ReplySucceeded(testSocialPost(id = "reply-3")),
        )

        assertEquals(1L, firstDone.replyToast?.id)
        assertEquals(2L, secondDone.state.replyToast?.id)
        assertEquals(listOf("reply-1", "reply-2", "reply-3"), secondDone.state.replies.map { it.id })
    }

    @Test
    fun failureKeepsTheDraftAndTheServerMessage() {
        val submitted = reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("reply-1", "回复者"),
            SocialDetailEvent.ReplyBodyChanged("你好"),
            SocialDetailEvent.ReplyContentWarningChanged("剧透"),
            SocialDetailEvent.SubmitReply,
        )

        val failed = SocialDetailReducer.reduce(
            submitted.state,
            SocialDetailEvent.ReplyFailed("Validation failed: Text can't be blank"),
        )

        assertEquals("你好", failed.state.composer.body)
        assertEquals("剧透", failed.state.composer.contentWarning)
        assertEquals("reply-1", failed.state.composer.targetId)
        assertEquals("Validation failed: Text can't be blank", failed.state.composer.error)
        assertFalse(failed.state.composer.sending)
        // No row was invented by the failure.
        assertEquals(listOf("reply-1"), failed.state.replies.map { it.id })
        assertNull(failed.state.replyToast)
    }

    @Test
    fun editingClearsAStaleServerError() {
        val submitted = reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("post-1"),
            SocialDetailEvent.ReplyBodyChanged("你好"),
            SocialDetailEvent.SubmitReply,
        ).state
        val failed = SocialDetailReducer.reduce(
            submitted,
            SocialDetailEvent.ReplyFailed("HTTP 422"),
        ).state

        val edited = SocialDetailReducer.reduce(
            failed,
            SocialDetailEvent.ReplyBodyChanged("你好，改过"),
        )

        assertNull(edited.state.composer.error)
        assertEquals("你好，改过", edited.state.composer.body)
    }

    @Test
    fun closeResetsEverything() {
        val submitted = reduce(
            readyState(),
            SocialDetailEvent.ComposeReply("post-1"),
            SocialDetailEvent.ReplyBodyChanged("你好"),
            SocialDetailEvent.ReplyContentWarningChanged("剧透"),
        ).state

        val closed = SocialDetailReducer.reduce(submitted, SocialDetailEvent.CloseReply)

        assertEquals(SocialReplyComposer(), closed.state.composer)
        assertFalse(closed.state.composer.isOpen)
        assertTrue(closed.effects.isEmpty())
    }

    @Test
    fun theReplySectionReportsTruncationAgainstTheServerCount() {
        val state = SocialDetailReducer.reduce(
            SocialDetailState(sourceId = SOCIAL_SOURCE_ID, postId = "post-1"),
            SocialDetailEvent.Loaded(
                SocialDetailData(
                    post = testSocialPost(
                        id = "post-1",
                        counts = mapOf(SocialInteraction.REPLY to 42L),
                    ),
                ),
            ),
        ).state
        val loaded = SocialDetailReducer.reduce(
            state,
            SocialDetailEvent.RepliesLoaded(listOf(testSocialPost(id = "reply-1"))),
        ).state

        assertTrue(loaded.repliesAreTruncated)
        assertEquals(41L, loaded.missingReplyCount)

        val complete = SocialDetailReducer.reduce(
            state,
            SocialDetailEvent.RepliesLoaded(
                (1..42).map { testSocialPost(id = "reply-$it") },
            ),
        ).state
        assertFalse(complete.repliesAreTruncated)
        assertEquals(0L, complete.missingReplyCount)
    }
}
