package ai.saniou.thread.feature.compose

import ai.saniou.thread.domain.model.forum.PollChartType
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The poll builder and upload-progress rules of the Compose reducer.
 *
 * Split from `ComposeReducerTest` (catalog, validation, submit lifecycle) so each file
 * stays a readable unit; both drive the same reducer and the shared fixtures.
 */
class ComposeReducerPollTest {

    @Test
    fun thePollBuilderIsCapabilityGatedAndOnlyForPollCapableSources() {
        assertFalse(composeReady(sourceId = "tieba").supportsPollCreation)
        assertTrue(composeReady(sourceId = "discourse").supportsPollCreation)

        val tieba = ComposeReducer.reduce(composeReady(sourceId = "tieba"), ComposeEvent.TogglePoll)
        assertNull(tieba.state.poll)
        assertTrue(tieba.effects.isEmpty())

        val discourse = ComposeReducer.reduce(
            composeReady(sourceId = "discourse"),
            ComposeEvent.TogglePoll,
        )
        assertNotNull(discourse.state.poll)
        assertEquals(listOf("", ""), discourse.state.poll?.options)
        assertTrue(discourse.state.poll?.canRemoveOption == false)
    }

    @Test
    fun pollValidationRejectsBlankDuplicateAndOutOfRangeInput() {
        val base = composeReady(sourceId = "discourse").copy(
            title = "标题",
            body = "正文",
            poll = ComposePoll(question = "", options = listOf("", "")),
        )
        val blankQuestion = ComposeReducer.reduce(base, ComposeEvent.Submit)
        assertEquals("请输入投票问题", blankQuestion.state.validation.poll)
        assertTrue(blankQuestion.effects.isEmpty())

        val blankOption = ComposeReducer.reduce(
            base.copy(poll = ComposePoll(question = "Q", options = listOf("A", " "))),
            ComposeEvent.Submit,
        )
        assertEquals("选项不能为空", blankOption.state.validation.poll)

        val duplicate = ComposeReducer.reduce(
            base.copy(poll = ComposePoll(question = "Q", options = listOf("A", "A"))),
            ComposeEvent.Submit,
        )
        assertEquals("选项不能重复", duplicate.state.validation.poll)

        val tooManyDays = ComposeReducer.reduce(
            base.copy(
                poll = ComposePoll(
                    question = "Q",
                    options = listOf("A", "B"),
                    durationDays = PostPollDraft.MAX_DURATION_DAYS + 1,
                ),
            ),
            ComposeEvent.Submit,
        )
        assertEquals(
            "投票天数需在 ${PostPollDraft.MIN_DURATION_DAYS}–${PostPollDraft.MAX_DURATION_DAYS} 天之间",
            tooManyDays.state.validation.poll,
        )

        val zeroDays = ComposeReducer.reduce(
            base.copy(
                poll = ComposePoll(
                    question = "Q",
                    options = listOf("A", "B"),
                    durationDays = 0,
                ),
            ),
            ComposeEvent.Submit,
        )
        assertNotNull(zeroDays.state.validation.poll)
    }

    @Test
    fun pollOptionEditingRespectsTheTwoToTwentyBounds() {
        val start = composeReady(sourceId = "discourse")
            .let { ComposeReducer.reduce(it, ComposeEvent.TogglePoll).state }
            .copy(poll = ComposePoll(question = "Q", options = listOf("A", "B")))

        val removed = ComposeReducer.reduce(start, ComposeEvent.PollOptionRemoved(0))
        assertEquals(listOf("A", "B"), removed.state.poll?.options, "2 options is the floor")

        val full = (3..PostPollDraft.MAX_OPTIONS).fold(start) { state, _ ->
            ComposeReducer.reduce(state, ComposeEvent.PollOptionAdded).state
        }
        assertEquals(PostPollDraft.MAX_OPTIONS, full.poll?.options?.size)

        val extra = ComposeReducer.reduce(full, ComposeEvent.PollOptionAdded)
        assertEquals(PostPollDraft.MAX_OPTIONS, extra.state.poll?.options?.size)

        val edited = ComposeReducer.reduce(
            start,
            ComposeEvent.PollOptionChanged(1, "B2"),
        ).state
        assertEquals("B2", edited.poll?.options?.get(1))
        assertEquals(ComposeDraftStatus.Unsaved, edited.draftStatus)
    }

    @Test
    fun aValidSubmitCarriesThePollAndDisablesItForIncapableSources() {
        val poll = ComposePoll(
            question = "先做哪个？",
            options = listOf("A", "B"),
            multiple = true,
            durationDays = 7,
        )
        val reduction = ComposeReducer.reduce(
            composeReady(sourceId = "discourse").copy(title = "标题", body = "正文", poll = poll),
            ComposeEvent.Submit,
        )

        assertEquals(
            listOf(
                ComposeEffect.Submit(
                    sourceId = "discourse",
                    channelId = "1",
                    title = "标题",
                    body = "正文",
                    poll = PostPollDraft("先做哪个？", listOf("A", "B"), multiple = true, durationDays = 7),
                ),
            ),
            reduction.effects,
        )
        assertFalse(reduction.state.canSubmit, "submitting disables a second submit")

        val unsupported = ComposeReducer.reduce(
            composeReady(sourceId = "discourse").copy(
                title = "标题",
                body = "正文",
                poll = poll,
                sources = listOf(
                    testComposeSources.first { it.id == "discourse" }
                        .copy(supportsPollCreation = false),
                ),
            ),
            ComposeEvent.Submit,
        )
        assertEquals("该来源不支持创建投票", unsupported.state.validation.poll)
        assertTrue(unsupported.effects.isEmpty())
    }

    @Test
    fun switchingToASourceThatCannotCreatePollsDropsThePollButKeepsText() {
        val discourse = composeReady(sourceId = "discourse")
            .copy(title = "标题", body = "正文", poll = ComposePoll(question = "Q", options = listOf("A", "B")))

        val switched = ComposeReducer.reduce(discourse, ComposeEvent.SelectSource("tieba"))

        assertNull(switched.state.poll)
        assertEquals("正文", switched.state.body)
        assertEquals("标题", switched.state.title)
    }

    @Test
    fun uploadProgressIsDeterminateOnlyWhenTheTransportReportsALength() {
        val attachment = PostAttachment("photo.png", ByteArray(2048) { 1 }, "image/png")
        val submitting = ComposeReducer.reduce(
            composeReady().copy(
                body = "正文",
                attachments = listOf(ComposeAttachment(attachment)),
            ),
            ComposeEvent.Submit,
        ).state

        assertTrue(submitting.uploading)
        assertNull(submitting.uploadFraction, "no byte length yet means an honest indeterminate bar")
        assertEquals("上传中…", submitting.uploadLabel)
        assertFalse(submitting.canSubmit)

        val progress = ComposeReducer.reduce(
            submitting,
            ComposeEvent.AttachmentUploadProgress(
                attemptId = submitting.submitAttempt,
                uploadedBytes = 1024,
                totalBytes = 2048,
            ),
        ).state
        assertEquals(0.5f, progress.uploadFraction)
        assertEquals("上传中 50%", progress.uploadLabel)

        val finished = ComposeReducer.reduce(
            progress,
            ComposeEvent.SubmitFailed("网络中断", attemptId = submitting.submitAttempt),
        ).state
        assertFalse(finished.uploading)
        assertNull(finished.uploadFraction)
    }

    @Test
    fun staleProgressAndResultsFromAnOlderAttemptAreIgnored() {
        val attachment = PostAttachment("photo.png", byteArrayOf(1, 2), "image/png")
        val submitting = ComposeReducer.reduce(
            composeReady().copy(
                body = "正文",
                attachments = listOf(ComposeAttachment(attachment)),
            ),
            ComposeEvent.Submit,
        ).state
        val newerAttempt = submitting.copy(submitAttempt = submitting.submitAttempt + 3)

        val staleProgress = ComposeReducer.reduce(
            newerAttempt,
            ComposeEvent.AttachmentUploadProgress(
                attemptId = submitting.submitAttempt,
                uploadedBytes = 1,
                totalBytes = 2,
            ),
        )
        assertEquals(newerAttempt, staleProgress.state)

        val staleFailure = ComposeReducer.reduce(
            newerAttempt,
            ComposeEvent.SubmitFailed("旧错误", attemptId = submitting.submitAttempt),
        )
        assertEquals(newerAttempt, staleFailure.state)

        val staleSuccess = ComposeReducer.reduce(
            newerAttempt,
            ComposeEvent.SubmitSucceeded(
                ComposeResult(topicId = "old", sourceId = "tieba"),
                attemptId = submitting.submitAttempt,
            ),
        )
        assertEquals(newerAttempt, staleSuccess.state)
    }

    @Test
    fun aRestoredDraftCarriesItsPoll() {
        val poll = PostPollDraft("Q", listOf("A", "B"), multiple = true, durationDays = 3)
        val offered = ComposeReducer.reduce(
            composeReady(sourceId = "discourse"),
            ComposeEvent.DraftLoaded(
                "discourse",
                "1",
                ComposeDraft(title = "标题", body = "正文", poll = poll),
            ),
        ).state
        val restored = ComposeReducer.reduce(offered, ComposeEvent.DraftRestoreAccepted).state

        assertEquals("Q", restored.poll?.question)
        assertEquals(listOf("A", "B"), restored.poll?.options)
        assertEquals(true, restored.poll?.multiple)
        assertEquals(3, restored.poll?.durationDays)
    }
}
