package ai.saniou.thread.v2.compose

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
 * Split from `ComposeReducerV2Test` (catalog, validation, submit lifecycle) so each file
 * stays a readable unit; both drive the same reducer and the shared fixtures.
 */
class ComposeReducerPollV2Test {

    @Test
    fun thePollBuilderIsCapabilityGatedAndOnlyForPollCapableSources() {
        assertFalse(composeReady(sourceId = "tieba").supportsPollCreation)
        assertTrue(composeReady(sourceId = "discourse").supportsPollCreation)

        val tieba = ComposeReducerV2.reduce(composeReady(sourceId = "tieba"), ComposeEventV2.TogglePoll)
        assertNull(tieba.state.poll)
        assertTrue(tieba.effects.isEmpty())

        val discourse = ComposeReducerV2.reduce(
            composeReady(sourceId = "discourse"),
            ComposeEventV2.TogglePoll,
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
            poll = ComposePollV2(question = "", options = listOf("", "")),
        )
        val blankQuestion = ComposeReducerV2.reduce(base, ComposeEventV2.Submit)
        assertEquals("请输入投票问题", blankQuestion.state.validation.poll)
        assertTrue(blankQuestion.effects.isEmpty())

        val blankOption = ComposeReducerV2.reduce(
            base.copy(poll = ComposePollV2(question = "Q", options = listOf("A", " "))),
            ComposeEventV2.Submit,
        )
        assertEquals("选项不能为空", blankOption.state.validation.poll)

        val duplicate = ComposeReducerV2.reduce(
            base.copy(poll = ComposePollV2(question = "Q", options = listOf("A", "A"))),
            ComposeEventV2.Submit,
        )
        assertEquals("选项不能重复", duplicate.state.validation.poll)

        val tooManyDays = ComposeReducerV2.reduce(
            base.copy(
                poll = ComposePollV2(
                    question = "Q",
                    options = listOf("A", "B"),
                    durationDays = PostPollDraft.MAX_DURATION_DAYS + 1,
                ),
            ),
            ComposeEventV2.Submit,
        )
        assertEquals(
            "投票天数需在 ${PostPollDraft.MIN_DURATION_DAYS}–${PostPollDraft.MAX_DURATION_DAYS} 天之间",
            tooManyDays.state.validation.poll,
        )

        val zeroDays = ComposeReducerV2.reduce(
            base.copy(
                poll = ComposePollV2(
                    question = "Q",
                    options = listOf("A", "B"),
                    durationDays = 0,
                ),
            ),
            ComposeEventV2.Submit,
        )
        assertNotNull(zeroDays.state.validation.poll)
    }

    @Test
    fun pollOptionEditingRespectsTheTwoToTwentyBounds() {
        val start = composeReady(sourceId = "discourse")
            .let { ComposeReducerV2.reduce(it, ComposeEventV2.TogglePoll).state }
            .copy(poll = ComposePollV2(question = "Q", options = listOf("A", "B")))

        val removed = ComposeReducerV2.reduce(start, ComposeEventV2.PollOptionRemoved(0))
        assertEquals(listOf("A", "B"), removed.state.poll?.options, "2 options is the floor")

        val full = (3..PostPollDraft.MAX_OPTIONS).fold(start) { state, _ ->
            ComposeReducerV2.reduce(state, ComposeEventV2.PollOptionAdded).state
        }
        assertEquals(PostPollDraft.MAX_OPTIONS, full.poll?.options?.size)

        val extra = ComposeReducerV2.reduce(full, ComposeEventV2.PollOptionAdded)
        assertEquals(PostPollDraft.MAX_OPTIONS, extra.state.poll?.options?.size)

        val edited = ComposeReducerV2.reduce(
            start,
            ComposeEventV2.PollOptionChanged(1, "B2"),
        ).state
        assertEquals("B2", edited.poll?.options?.get(1))
        assertEquals(ComposeDraftStatusV2.Unsaved, edited.draftStatus)
    }

    @Test
    fun aValidSubmitCarriesThePollAndDisablesItForIncapableSources() {
        val poll = ComposePollV2(
            question = "先做哪个？",
            options = listOf("A", "B"),
            multiple = true,
            durationDays = 7,
        )
        val reduction = ComposeReducerV2.reduce(
            composeReady(sourceId = "discourse").copy(title = "标题", body = "正文", poll = poll),
            ComposeEventV2.Submit,
        )

        assertEquals(
            listOf(
                ComposeEffectV2.Submit(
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

        val unsupported = ComposeReducerV2.reduce(
            composeReady(sourceId = "discourse").copy(
                title = "标题",
                body = "正文",
                poll = poll,
                sources = listOf(
                    testComposeSources.first { it.id == "discourse" }
                        .copy(supportsPollCreation = false),
                ),
            ),
            ComposeEventV2.Submit,
        )
        assertEquals("该来源不支持创建投票", unsupported.state.validation.poll)
        assertTrue(unsupported.effects.isEmpty())
    }

    @Test
    fun switchingToASourceThatCannotCreatePollsDropsThePollButKeepsText() {
        val discourse = composeReady(sourceId = "discourse")
            .copy(title = "标题", body = "正文", poll = ComposePollV2(question = "Q", options = listOf("A", "B")))

        val switched = ComposeReducerV2.reduce(discourse, ComposeEventV2.SelectSource("tieba"))

        assertNull(switched.state.poll)
        assertEquals("正文", switched.state.body)
        assertEquals("标题", switched.state.title)
    }

    @Test
    fun uploadProgressIsDeterminateOnlyWhenTheTransportReportsALength() {
        val attachment = PostAttachment("photo.png", ByteArray(2048) { 1 }, "image/png")
        val submitting = ComposeReducerV2.reduce(
            composeReady().copy(
                body = "正文",
                attachments = listOf(ComposeAttachmentV2(attachment)),
            ),
            ComposeEventV2.Submit,
        ).state

        assertTrue(submitting.uploading)
        assertNull(submitting.uploadFraction, "no byte length yet means an honest indeterminate bar")
        assertEquals("上传中…", submitting.uploadLabel)
        assertFalse(submitting.canSubmit)

        val progress = ComposeReducerV2.reduce(
            submitting,
            ComposeEventV2.AttachmentUploadProgress(
                attemptId = submitting.submitAttempt,
                uploadedBytes = 1024,
                totalBytes = 2048,
            ),
        ).state
        assertEquals(0.5f, progress.uploadFraction)
        assertEquals("上传中 50%", progress.uploadLabel)

        val finished = ComposeReducerV2.reduce(
            progress,
            ComposeEventV2.SubmitFailed("网络中断", attemptId = submitting.submitAttempt),
        ).state
        assertFalse(finished.uploading)
        assertNull(finished.uploadFraction)
    }

    @Test
    fun staleProgressAndResultsFromAnOlderAttemptAreIgnored() {
        val attachment = PostAttachment("photo.png", byteArrayOf(1, 2), "image/png")
        val submitting = ComposeReducerV2.reduce(
            composeReady().copy(
                body = "正文",
                attachments = listOf(ComposeAttachmentV2(attachment)),
            ),
            ComposeEventV2.Submit,
        ).state
        val newerAttempt = submitting.copy(submitAttempt = submitting.submitAttempt + 3)

        val staleProgress = ComposeReducerV2.reduce(
            newerAttempt,
            ComposeEventV2.AttachmentUploadProgress(
                attemptId = submitting.submitAttempt,
                uploadedBytes = 1,
                totalBytes = 2,
            ),
        )
        assertEquals(newerAttempt, staleProgress.state)

        val staleFailure = ComposeReducerV2.reduce(
            newerAttempt,
            ComposeEventV2.SubmitFailed("旧错误", attemptId = submitting.submitAttempt),
        )
        assertEquals(newerAttempt, staleFailure.state)

        val staleSuccess = ComposeReducerV2.reduce(
            newerAttempt,
            ComposeEventV2.SubmitSucceeded(
                ComposeResultV2(topicId = "old", sourceId = "tieba"),
                attemptId = submitting.submitAttempt,
            ),
        )
        assertEquals(newerAttempt, staleSuccess.state)
    }

    @Test
    fun aRestoredDraftCarriesItsPoll() {
        val poll = PostPollDraft("Q", listOf("A", "B"), multiple = true, durationDays = 3)
        val offered = ComposeReducerV2.reduce(
            composeReady(sourceId = "discourse"),
            ComposeEventV2.DraftLoaded(
                "discourse",
                "1",
                ComposeDraftV2(title = "标题", body = "正文", poll = poll),
            ),
        ).state
        val restored = ComposeReducerV2.reduce(offered, ComposeEventV2.DraftRestoreAccepted).state

        assertEquals("Q", restored.poll?.question)
        assertEquals(listOf("A", "B"), restored.poll?.options)
        assertEquals(true, restored.poll?.multiple)
        assertEquals(3, restored.poll?.durationDays)
    }
}
