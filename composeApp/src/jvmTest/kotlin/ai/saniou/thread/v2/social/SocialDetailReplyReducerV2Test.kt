package ai.saniou.thread.v2.social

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
class SocialDetailReplyReducerV2Test {

    private fun readyState(replySupported: Boolean = true): SocialDetailStateV2 {
        val loaded = SocialDetailReducerV2.reduce(
            SocialDetailStateV2(sourceId = SOCIAL_SOURCE_ID, postId = "post-1"),
            SocialDetailEventV2.Loaded(
                SocialDetailDataV2(post = testSocialPostV2(id = "post-1", authorName = "岛民甲")),
            ),
        ).state
        return SocialDetailReducerV2.reduce(
            loaded,
            SocialDetailEventV2.RepliesLoaded(
                listOf(testSocialPostV2(id = "reply-1", authorName = "回复者")),
            ),
        ).state.let { state ->
            SocialDetailReducerV2.reduce(
                state,
                SocialDetailEventV2.ReplySupportResolved(
                    replySupported = replySupported,
                    contentWarningsSupported = true,
                ),
            ).state
        }
    }

    private fun reduce(
        state: SocialDetailStateV2,
        vararg events: SocialDetailEventV2,
    ): SocialDetailReductionV2 = events.fold(SocialDetailReductionV2(state)) { acc, event ->
        SocialDetailReducerV2.reduce(acc.state, event)
    }

    @Test
    fun openingBindsTheComposerToTheRequestedTarget() {
        val opened = SocialDetailReducerV2.reduce(
            readyState(),
            SocialDetailEventV2.ComposeReply("reply-1", "回复者"),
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
        val opened = SocialDetailReducerV2.reduce(
            readyState(),
            SocialDetailEventV2.ComposeReply("post-1"),
        )

        assertEquals("post-1", opened.state.composer.targetId)
        assertEquals("岛民甲", opened.state.composer.targetAuthor, "the author is resolved from the row")
    }

    @Test
    fun aSourceThatCannotReplyNeverOpensTheComposer() {
        val opened = SocialDetailReducerV2.reduce(
            readyState(replySupported = false),
            SocialDetailEventV2.ComposeReply("post-1"),
        )

        assertFalse(opened.state.composer.isOpen)
        assertNull(opened.state.composer.targetId)
    }

    @Test
    fun anUnknownTargetOpensNothing() {
        val opened = SocialDetailReducerV2.reduce(
            readyState(),
            SocialDetailEventV2.ComposeReply("not-in-this-pane"),
        )

        assertFalse(opened.state.composer.isOpen)
    }

    @Test
    fun anEmptyOrWhitespaceBodyBlocksSubmitWithoutAnyEffect() {
        val opened = SocialDetailReducerV2.reduce(
            readyState(),
            SocialDetailEventV2.ComposeReply("post-1"),
        ).state
        assertFalse(opened.composer.canSubmit)

        val blank = reduce(
            opened,
            SocialDetailEventV2.ReplyBodyChanged("   "),
            SocialDetailEventV2.SubmitReply,
        )

        assertFalse(blank.state.composer.sending)
        assertTrue(blank.effects.isEmpty(), "a blank draft must never reach the network")
    }

    @Test
    fun anOverLimitBodyBlocksSubmit() {
        val opened = SocialDetailReducerV2.reduce(
            readyState(),
            SocialDetailEventV2.ComposeReply("post-1"),
        ).state

        val overLimit = reduce(
            opened,
            SocialDetailEventV2.ReplyBodyChanged("x".repeat(SocialReplyMaxLengthV2 + 1)),
            SocialDetailEventV2.SubmitReply,
        )

        assertTrue(overLimit.state.composer.isOverLimit)
        assertFalse(overLimit.state.composer.canSubmit)
        assertTrue(overLimit.effects.isEmpty())
    }

    @Test
    fun submitSendsOneEffectWithTheTrimmedBodyAndWarning() {
        val submitted = reduce(
            readyState(),
            SocialDetailEventV2.ComposeReply("reply-1", "回复者"),
            SocialDetailEventV2.ReplyBodyChanged("  你好  "),
            SocialDetailEventV2.ReplyContentWarningChanged("  剧透  "),
            SocialDetailEventV2.SubmitReply,
        )

        val effect = submitted.effects.single() as SocialDetailEffectV2.SendReply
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
            SocialDetailEventV2.ComposeReply("post-1"),
            SocialDetailEventV2.ReplyBodyChanged("你好"),
            SocialDetailEventV2.SubmitReply,
        )
        assertEquals(1, submitted.effects.size)

        val again = SocialDetailReducerV2.reduce(submitted.state, SocialDetailEventV2.SubmitReply)
        assertTrue(again.effects.isEmpty(), "an in-flight reply is never sent twice")
    }

    @Test
    fun aWarningIsDroppedWhenTheSourceHasNoContentWarnings() {
        val state = SocialDetailReducerV2.reduce(
            readyState(),
            SocialDetailEventV2.ReplySupportResolved(
                replySupported = true,
                contentWarningsSupported = false,
            ),
        ).state

        val submitted = reduce(
            state,
            SocialDetailEventV2.ComposeReply("post-1"),
            SocialDetailEventV2.ReplyBodyChanged("你好"),
            SocialDetailEventV2.ReplyContentWarningChanged("剧透"),
            SocialDetailEventV2.SubmitReply,
        )

        assertNull((submitted.effects.single() as SocialDetailEffectV2.SendReply).contentWarning)
    }

    @Test
    fun successAppendsTheServerReplyClosesTheComposerAndRaisesOneToast() {
        val submitted = reduce(
            readyState(),
            SocialDetailEventV2.ComposeReply("post-1"),
            SocialDetailEventV2.ReplyBodyChanged("你好"),
            SocialDetailEventV2.SubmitReply,
        )

        val succeeded = SocialDetailReducerV2.reduce(
            submitted.state,
            SocialDetailEventV2.ReplySucceeded(testSocialPostV2(id = "reply-2", authorName = "我")),
        )

        assertEquals(listOf("reply-1", "reply-2"), succeeded.state.replies.map { it.id })
        assertFalse(succeeded.state.composer.isOpen)
        assertEquals("", succeeded.state.composer.body)
        assertEquals(SocialRepliesPhaseV2.Ready, succeeded.state.repliesPhase)
        assertEquals("回复已发布", succeeded.state.replyToast?.message)
        assertEquals(1L, succeeded.state.replyToast?.id)
    }

    @Test
    fun successNeverDuplicatesARowThatIsAlreadyListed() {
        val submitted = reduce(
            readyState(),
            SocialDetailEventV2.ComposeReply("post-1"),
            SocialDetailEventV2.ReplyBodyChanged("你好"),
            SocialDetailEventV2.SubmitReply,
        )

        val succeeded = SocialDetailReducerV2.reduce(
            submitted.state,
            SocialDetailEventV2.ReplySucceeded(testSocialPostV2(id = "reply-1")),
        )

        assertEquals(listOf("reply-1"), succeeded.state.replies.map { it.id })
    }

    @Test
    fun twoSuccessesInARowRaiseTwoDistinctToasts() {
        val base = readyState()
        val first = reduce(
            base,
            SocialDetailEventV2.ComposeReply("post-1"),
            SocialDetailEventV2.ReplyBodyChanged("一"),
            SocialDetailEventV2.SubmitReply,
        ).state
        val firstDone = SocialDetailReducerV2.reduce(
            first,
            SocialDetailEventV2.ReplySucceeded(testSocialPostV2(id = "reply-2")),
        ).state
        val second = reduce(
            firstDone,
            SocialDetailEventV2.ComposeReply("post-1"),
            SocialDetailEventV2.ReplyBodyChanged("二"),
            SocialDetailEventV2.SubmitReply,
        ).state
        val secondDone = SocialDetailReducerV2.reduce(
            second,
            SocialDetailEventV2.ReplySucceeded(testSocialPostV2(id = "reply-3")),
        )

        assertEquals(1L, firstDone.replyToast?.id)
        assertEquals(2L, secondDone.state.replyToast?.id)
        assertEquals(listOf("reply-1", "reply-2", "reply-3"), secondDone.state.replies.map { it.id })
    }

    @Test
    fun failureKeepsTheDraftAndTheServerMessage() {
        val submitted = reduce(
            readyState(),
            SocialDetailEventV2.ComposeReply("reply-1", "回复者"),
            SocialDetailEventV2.ReplyBodyChanged("你好"),
            SocialDetailEventV2.ReplyContentWarningChanged("剧透"),
            SocialDetailEventV2.SubmitReply,
        )

        val failed = SocialDetailReducerV2.reduce(
            submitted.state,
            SocialDetailEventV2.ReplyFailed("Validation failed: Text can't be blank"),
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
            SocialDetailEventV2.ComposeReply("post-1"),
            SocialDetailEventV2.ReplyBodyChanged("你好"),
            SocialDetailEventV2.SubmitReply,
        ).state
        val failed = SocialDetailReducerV2.reduce(
            submitted,
            SocialDetailEventV2.ReplyFailed("HTTP 422"),
        ).state

        val edited = SocialDetailReducerV2.reduce(
            failed,
            SocialDetailEventV2.ReplyBodyChanged("你好，改过"),
        )

        assertNull(edited.state.composer.error)
        assertEquals("你好，改过", edited.state.composer.body)
    }

    @Test
    fun closeResetsEverything() {
        val submitted = reduce(
            readyState(),
            SocialDetailEventV2.ComposeReply("post-1"),
            SocialDetailEventV2.ReplyBodyChanged("你好"),
            SocialDetailEventV2.ReplyContentWarningChanged("剧透"),
        ).state

        val closed = SocialDetailReducerV2.reduce(submitted, SocialDetailEventV2.CloseReply)

        assertEquals(SocialReplyComposerV2(), closed.state.composer)
        assertFalse(closed.state.composer.isOpen)
        assertTrue(closed.effects.isEmpty())
    }

    @Test
    fun theReplySectionReportsTruncationAgainstTheServerCount() {
        val state = SocialDetailReducerV2.reduce(
            SocialDetailStateV2(sourceId = SOCIAL_SOURCE_ID, postId = "post-1"),
            SocialDetailEventV2.Loaded(
                SocialDetailDataV2(
                    post = testSocialPostV2(
                        id = "post-1",
                        counts = mapOf(SocialInteraction.REPLY to 42L),
                    ),
                ),
            ),
        ).state
        val loaded = SocialDetailReducerV2.reduce(
            state,
            SocialDetailEventV2.RepliesLoaded(listOf(testSocialPostV2(id = "reply-1"))),
        ).state

        assertTrue(loaded.repliesAreTruncated)
        assertEquals(41L, loaded.missingReplyCount)

        val complete = SocialDetailReducerV2.reduce(
            state,
            SocialDetailEventV2.RepliesLoaded(
                (1..42).map { testSocialPostV2(id = "reply-$it") },
            ),
        ).state
        assertFalse(complete.repliesAreTruncated)
        assertEquals(0L, complete.missingReplyCount)
    }
}
