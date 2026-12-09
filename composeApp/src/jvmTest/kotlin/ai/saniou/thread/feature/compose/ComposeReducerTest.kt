package ai.saniou.thread.feature.compose

import ai.saniou.thread.domain.model.ComposerMarkup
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
 * Pure reducer coverage for the Compose surface:
 * source/channel selection, title visibility, validation, submit lifecycle,
 * the dirty guard and duplicate-submit protection.
 */
class ComposeReducerTest {

    private fun loaded(): ComposeState =
        ComposeReducer.reduce(
            ComposeState(),
            ComposeEvent.SourcesLoaded(sources = testComposeSources),
        ).state

    private fun ready(
        sourceId: String = "tieba",
        channelId: String = "1",
    ): ComposeState {
        val loaded = ComposeReducer.reduce(
            ComposeState(),
            ComposeEvent.SourcesLoaded(
                sources = testComposeSources,
                preferredSourceId = sourceId,
                preferredChannelId = channelId,
            ),
        ).state
        return ComposeReducer.reduce(
            loaded,
            ComposeEvent.ChannelsLoaded(sourceId, testComposeChannelGroups),
        ).state
    }

    @Test
    fun sourcesLoadSelectsThePreferredSourceAndRequestsItsChannels() {
        val reduction = ComposeReducer.reduce(
            ComposeState(),
            ComposeEvent.SourcesLoaded(
                sources = testComposeSources,
                preferredSourceId = "discourse",
            ),
        )

        assertEquals("discourse", reduction.state.selectedSourceId)
        assertEquals(ComposeChannelsPhase.Loading, reduction.state.channelsPhase)
        assertEquals(listOf(ComposeEffect.LoadChannels("discourse")), reduction.effects)
    }

    @Test
    fun anUnknownPreferredSourceFallsBackToTheCatalogHead() {
        val state = ComposeReducer.reduce(
            ComposeState(),
            ComposeEvent.SourcesLoaded(
                sources = testComposeSources,
                preferredSourceId = "gone",
            ),
        ).state

        assertEquals("tieba", state.selectedSourceId)
    }

    @Test
    fun selectingASourceResetsChannelsButKeepsTypedText() {
        val before = ready()
            .let { ComposeReducer.reduce(it, ComposeEvent.BodyChanged("写了一半的正文")).state }
            .let { ComposeReducer.reduce(it, ComposeEvent.TitleChanged("标题")).state }

        val reduction = ComposeReducer.reduce(
            before,
            ComposeEvent.SelectSource("discourse"),
        )

        assertEquals("discourse", reduction.state.selectedSourceId)
        assertTrue(reduction.state.channelGroups.isEmpty())
        assertNull(reduction.state.selectedChannelId)
        assertEquals("写了一半的正文", reduction.state.body)
        assertEquals("标题", reduction.state.title)
        assertEquals(
            listOf(ComposeEffect.LoadChannels("discourse")),
            reduction.effects,
        )
    }

    @Test
    fun anUnknownSourceSelectionIsIgnored() {
        val before = ready()
        val reduction = ComposeReducer.reduce(before, ComposeEvent.SelectSource("gone"))

        assertEquals(before, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun channelsLoadConsumesThePreferredChannelAndDropsReadOnlyChannels() {
        val state = ComposeReducer.reduce(
            ComposeReducer.reduce(
                ComposeState(),
                ComposeEvent.SourcesLoaded(
                    sources = testComposeSources,
                    preferredChannelId = "2",
                ),
            ).state,
            ComposeEvent.ChannelsLoaded("tieba", testComposeChannelGroups),
        ).state

        assertEquals("2", state.selectedChannelId)
        assertNull(state.preferredChannelId)
        assertEquals(ComposeChannelsPhase.Ready, state.channelsPhase)
        assertNull(state.channel("2-1"), "a channel with canCreateTopic = false must not be selectable")
        assertNotNull(state.channel("1"))
    }

    @Test
    fun channelsFromAnotherSourceNeverLandInTheCurrentSelection() {
        val before = ComposeReducer.reduce(
            ComposeState(),
            ComposeEvent.SourcesLoaded(sources = testComposeSources, preferredSourceId = "discourse"),
        ).state

        val after = ComposeReducer.reduce(
            before,
            ComposeEvent.ChannelsLoaded("tieba", testComposeChannelGroups),
        ).state

        assertEquals(before, after)
    }

    @Test
    fun theTitleFieldOnlyShowsForSourcesThatWantATitle() {
        val tieba = ready(sourceId = "tieba")
        val discourse = ready(sourceId = "discourse", channelId = "1")

        assertFalse(tieba.requiresTitle)
        assertFalse(tieba.showsTitleField)
        assertTrue(discourse.requiresTitle)
        assertTrue(discourse.showsTitleField)
    }

    @Test
    fun submitWithoutABodyFailsValidationAndNeverCallsThePort() {
        val before = ready()
        val reduction = ComposeReducer.reduce(before, ComposeEvent.Submit)

        assertEquals("请输入正文", reduction.state.validation.body)
        assertFalse(reduction.state.submitting)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aSourceThatNeedsATitleRejectsABlankTitle() {
        val before = ready(sourceId = "discourse")
        val reduction = ComposeReducer.reduce(
            ComposeReducer.reduce(before, ComposeEvent.BodyChanged("正文")).state,
            ComposeEvent.Submit,
        )

        assertEquals("请输入标题", reduction.state.validation.title)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun tooLongTitleAndBodyAreRejectedWithTheSourcesDeclaredLimits() {
        val longTitle = "标".repeat(ComposeLimits.TITLE_MAX_LENGTH + 1)
        // The body ceiling is the source's declaration, not a page constant: a source that
        // publishes 100 rejects 101 and a source that publishes none is left to the server.
        val before = ready(sourceId = "discourse").let { state ->
            state.copy(
                sources = state.sources.map {
                    if (it.id == "discourse") it.copy(maxPostLength = 100) else it
                },
            )
        }
        val reduction = ComposeReducer.reduce(
            before.copy(title = longTitle, body = "文".repeat(101)),
            ComposeEvent.Submit,
        )

        assertEquals(
            "标题超出 ${ComposeLimits.TITLE_MAX_LENGTH} 字",
            reduction.state.validation.title,
        )
        assertEquals("正文超出 100 字", reduction.state.validation.body)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aSourceWithoutADeclaredLengthCountsWithoutInventingACeiling() {
        val before = ready(sourceId = "discourse")
        assertEquals("2 字", before.copy(body = "正文").characterCountLabel)
        assertFalse(before.copy(body = "文".repeat(5_000)).overLimit)
    }

    @Test
    fun aValidSubmitEmitsOneTrimmedRequestAndMarksTheDraftAsSubmitting() {
        val before = ready()
            .copy(title = " 标题 ", body = "正文")
        val reduction = ComposeReducer.reduce(before, ComposeEvent.Submit)

        assertTrue(reduction.state.submitting)
        assertEquals(ComposeDraftStatus.Submitting, reduction.state.draftStatus)
        assertTrue(reduction.state.validation.isValid)
        assertEquals(
            listOf(ComposeEffect.Submit("tieba", "1", "标题", "正文")),
            reduction.effects,
        )
    }

    @Test
    fun aSecondSubmitWhileSubmittingIsIgnored() {
        val submitting = ComposeReducer.reduce(
            ready().copy(body = "正文"),
            ComposeEvent.Submit,
        ).state

        val second = ComposeReducer.reduce(submitting, ComposeEvent.Submit)

        assertEquals(submitting, second.state)
        assertTrue(second.effects.isEmpty())
    }

    @Test
    fun submitCannotFireAfterSuccess() {
        val success = ComposeResult(topicId = "t1", sourceId = "tieba")
        val done = ComposeReducer.reduce(
            ComposeReducer.reduce(
                ready().copy(body = "正文"),
                ComposeEvent.Submit,
            ).state,
            ComposeEvent.SubmitSucceeded(success),
        ).state

        val again = ComposeReducer.reduce(done, ComposeEvent.Submit)

        assertEquals(done, again.state)
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun successCarriesTheResultAndEmitsTheNavigationEffect() {
        val result = ComposeResult(topicId = "t9", postId = "p9", sourceId = "tieba")
        val submitting = ready().copy(body = "正文").let {
            ComposeReducer.reduce(it, ComposeEvent.Submit).state
        }

        val reduction = ComposeReducer.reduce(
            submitting,
            ComposeEvent.SubmitSucceeded(result),
        )

        assertFalse(reduction.state.submitting)
        assertEquals(result, reduction.state.success)
        assertEquals(ComposeDraftStatus.Submitted, reduction.state.draftStatus)
        assertEquals(listOf(ComposeEffect.Finished(result)), reduction.effects)
    }

    @Test
    fun aFailedSubmitKeepsEveryCharacterAndShowsTheRealError() {
        val submitting = ready().copy(title = "标题", body = "正文").let {
            ComposeReducer.reduce(it, ComposeEvent.Submit).state
        }

        val state = ComposeReducer.reduce(
            submitting,
            ComposeEvent.SubmitFailed("网络超时"),
        ).state

        assertFalse(state.submitting)
        assertEquals("网络超时", state.error)
        assertEquals("正文", state.body)
        assertEquals("标题", state.title)
        assertNull(state.success)
        assertEquals(ComposeDraftStatus.Unsaved, state.draftStatus)
    }

    @Test
    fun cancelWithTypedTextOpensTheDiscardConfirmAndEmitsNothing() {
        val dirty = ComposeReducer.reduce(
            ready(),
            ComposeEvent.BodyChanged("未保存"),
        ).state

        val reduction = ComposeReducer.reduce(dirty, ComposeEvent.CancelRequested)

        assertTrue(reduction.state.confirmDiscard)
        assertTrue(reduction.effects.isEmpty())

        val confirmed = ComposeReducer.reduce(reduction.state, ComposeEvent.DiscardConfirmed)
        assertFalse(confirmed.state.confirmDiscard)
        assertEquals(listOf(ComposeEffect.Cancelled), confirmed.effects)
    }

    @Test
    fun cancelOnACleanDraftLeavesImmediately() {
        val reduction = ComposeReducer.reduce(ready(), ComposeEvent.CancelRequested)

        assertFalse(reduction.state.confirmDiscard)
        assertEquals(listOf(ComposeEffect.Cancelled), reduction.effects)
    }

    @Test
    fun dismissingTheDiscardConfirmKeepsTheDraftEditable() {
        val dirty = ready().copy(body = "未保存")
        val confirming = ComposeReducer.reduce(dirty, ComposeEvent.CancelRequested).state

        val dismissed = ComposeReducer.reduce(confirming, ComposeEvent.DiscardDismissed)

        assertFalse(dismissed.state.confirmDiscard)
        assertEquals("未保存", dismissed.state.body)
        assertTrue(dismissed.effects.isEmpty())
    }

    @Test
    fun backIsBlockedWhileASubmitIsInFlight() {
        val submitting = ComposeReducer.reduce(
            ready().copy(body = "正文"),
            ComposeEvent.Submit,
        ).state

        val reduction = ComposeReducer.reduce(submitting, ComposeEvent.CancelRequested)

        assertEquals(submitting, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun editingClearsTheFieldErrorAndLeavesTheOthersAlone() {
        val invalid = ComposeReducer.reduce(ready(), ComposeEvent.Submit).state
        assertEquals("请输入正文", invalid.validation.body)

        val edited = ComposeReducer.reduce(
            invalid,
            ComposeEvent.BodyChanged("正文"),
        ).state

        assertNull(edited.validation.body)
        assertEquals(ComposeDraftStatus.Unsaved, edited.draftStatus)
    }

    @Test
    fun aNonPostingSourceIsRejectedByTheCapabilityGate() {
        val state = ready().copy(
            sources = listOf(testComposeSources.first().copy(supportsTopicCreation = false)),
        )

        val reduction = ComposeReducer.reduce(state, ComposeEvent.Submit)

        assertEquals("该来源不支持发帖", reduction.state.validation.source)
        assertFalse(reduction.state.canSubmit)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun retryReloadsSourcesWhenTheCatalogIsEmptyAndChannelsOtherwise() {
        val empty = ComposeReducer.reduce(
            ComposeState(),
            ComposeEvent.SourcesFailed("来源读取失败"),
        ).state
        val fromCatalog = ComposeReducer.reduce(empty, ComposeEvent.Retry)
        assertEquals(listOf(ComposeEffect.LoadSources), fromCatalog.effects)

        val fromChannels = ComposeReducer.reduce(ready(), ComposeEvent.Retry)
        assertEquals(listOf(ComposeEffect.RefreshChannels("tieba")), fromChannels.effects)
    }

    @Test
    fun aFailedChannelRefreshKeepsTheCachedGroups() {
        val before = ready()
        val failed = ComposeReducer.reduce(
            ComposeReducer.reduce(before, ComposeEvent.RefreshChannels).state,
            ComposeEvent.ChannelsFailed("tieba", "刷新失败"),
        ).state

        assertEquals(ComposeChannelsPhase.Ready, failed.channelsPhase)
        assertEquals("刷新失败", failed.channelsError)
        assertEquals(before.channelGroups, failed.channelGroups)
    }

    @Test
    fun aStoredDraftIsOfferedAsAPromptAndOnlyAppliedAfterTheUserRestoresIt() {
        val draft = ComposeDraft(title = "旧标题", body = "旧正文")
        val blank = ready()
        val offered = ComposeReducer.reduce(
            blank,
            ComposeEvent.DraftLoaded("tieba", "1", draft),
        ).state

        // Nothing is restored silently: the form is untouched and the prompt is pending.
        assertEquals("", offered.body)
        assertEquals("", offered.title)
        assertEquals(draft, offered.pendingDraft)
        assertEquals(ComposeDraftDecision.Pending, offered.draftDecision)
        assertNull(offered.draftStatusLabel.ifBlank { null })

        val restored = ComposeReducer.reduce(offered, ComposeEvent.DraftRestoreAccepted).state
        assertEquals("旧正文", restored.body)
        assertEquals("旧标题", restored.title)
        assertEquals(ComposeDraftStatus.Saved, restored.draftStatus)
        assertEquals(ComposeDraftDecision.Restored, restored.draftDecision)
        assertNull(restored.pendingDraft)

        val typed = blank.copy(body = "我正在写")
        val untouched = ComposeReducer.reduce(
            typed,
            ComposeEvent.DraftLoaded("tieba", "1", draft),
        ).state
        assertEquals("我正在写", untouched.body)
        assertNull(untouched.pendingDraft)
        assertEquals(ComposeDraftDecision.KeptCurrentInput, untouched.draftDecision)
    }

    @Test
    fun decliningAStoredDraftKeepsTheFormEmptyAndDeletesTheStoredCopy() {
        val declined = ComposeReducer.reduce(
            ready().copy(
                pendingDraft = ComposeDraft(body = "旧正文"),
                draftDecision = ComposeDraftDecision.Pending,
            ),
            ComposeEvent.DraftRestoreDeclined,
        )

        assertEquals("", declined.state.body)
        assertNull(declined.state.pendingDraft)
        assertEquals(ComposeDraftDecision.Discarded, declined.state.draftDecision)
        assertEquals(listOf(ComposeEffect.DiscardDraft("tieba", "1")), declined.effects)
    }

    @Test
    fun typingBeforeAnsweringThePromptKeepsTheTypedTextAndSupersedesTheDraft() {
        val offered = ComposeReducer.reduce(
            ready(),
            ComposeEvent.DraftLoaded("tieba", "1", ComposeDraft(body = "旧正文")),
        ).state

        val typed = ComposeReducer.reduce(offered, ComposeEvent.BodyChanged("新正文")).state

        assertEquals("新正文", typed.body)
        assertNull(typed.pendingDraft)
        assertEquals(ComposeDraftDecision.SupersededByEdit, typed.draftDecision)

        // A late restore action cannot resurrect the superseded draft.
        val lateAccept = ComposeReducer.reduce(typed, ComposeEvent.DraftRestoreAccepted).state
        assertEquals("新正文", lateAccept.body)
    }

    @Test
    fun aDraftForAnotherChannelIsIgnored() {
        val before = ready()
        val reduction = ComposeReducer.reduce(
            before,
            ComposeEvent.DraftLoaded("tieba", "2", ComposeDraft(body = "别处的草稿")),
        )

        assertEquals(before, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun pickingAnAttachmentPersistsItAndRemovingItPersistsTheRemoval() {
        val attachment = PostAttachment("photo.png", byteArrayOf(1, 2, 3), "image/png")
        val picked = ComposeReducer.reduce(
            ready(),
            ComposeEvent.AttachmentPicked(attachment),
        )

        assertEquals(listOf(attachment), picked.state.attachments.map { it.attachment })
        assertEquals(ComposeDraftStatus.Unsaved, picked.state.draftStatus)
        assertEquals(
            listOf(
                ComposeEffect.PersistDraft(
                    "tieba",
                    "1",
                    ComposeDraft(attachments = listOf(attachment)),
                ),
            ),
            picked.effects,
        )

        val removed = ComposeReducer.reduce(picked.state, ComposeEvent.AttachmentRemoved(0))
        assertTrue(removed.state.attachments.isEmpty())
        assertEquals(ComposeDraftStatus.Untouched, removed.state.draftStatus)
        assertTrue(removed.effects.filterIsInstance<ComposeEffect.PersistDraft>().isNotEmpty())
    }

    @Test
    fun aSingleFileSourceRefusesASecondPickWithAVisibleNotice() {
        val first = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val second = PostAttachment("b.png", byteArrayOf(2), "image/png")
        val picked = ComposeReducer.reduce(
            ready(sourceId = "tieba"),
            ComposeEvent.AttachmentPicked(first),
        ).state

        val blocked = ComposeReducer.reduce(picked, ComposeEvent.AttachmentPicked(second))

        assertEquals(listOf(first), blocked.state.attachments.map { it.attachment })
        assertEquals("贴吧 每条内容只能附加 1 个文件", blocked.state.attachmentNotice)
        assertTrue(blocked.effects.none { it is ComposeEffect.PersistDraft })
        assertEquals(1, blocked.state.attachmentLimit)
        assertFalse(blocked.state.canAddAttachment)
    }

    @Test
    fun aMultiFileSourceAppendsUntilItsDeclaredLimit() {
        val files = (1..10).map { PostAttachment("$it.png", byteArrayOf(it.toByte()), "image/png") }
        var state = ready(sourceId = "discourse")
        files.forEach { file ->
            state = ComposeReducer.reduce(state, ComposeEvent.AttachmentPicked(file)).state
        }

        assertEquals(10, state.attachments.size)
        assertEquals(10, state.attachmentLimit)
        assertFalse(state.canAddAttachment)

        val overflow = ComposeReducer.reduce(
            state,
            ComposeEvent.AttachmentPicked(PostAttachment("11.png", byteArrayOf(11), "image/png")),
        )
        assertEquals(10, overflow.state.attachments.size)
        assertEquals("Linux.do 每条内容最多附加 10 个文件", overflow.state.attachmentNotice)
    }

    @Test
    fun aDuplicatePickIsRefusedInsteadOfUploadingTheSameFileTwice() {
        val file = PostAttachment("same.png", byteArrayOf(4, 5, 6), "image/png")
        val picked = ComposeReducer.reduce(
            ready(sourceId = "discourse"),
            ComposeEvent.AttachmentPicked(file),
        ).state

        val duplicate = ComposeReducer.reduce(
            picked,
            ComposeEvent.AttachmentPicked(PostAttachment("same.png", byteArrayOf(4, 5, 6))),
        )

        assertEquals(1, duplicate.state.attachments.size)
        assertEquals("「same.png」已在附件列表里", duplicate.state.attachmentNotice)
        assertTrue(duplicate.effects.none { it is ComposeEffect.PersistDraft })
    }

    @Test
    fun switchingToASingleFileSourceClampsTheListWithAVisibleNotice() {
        val a = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val b = PostAttachment("b.png", byteArrayOf(2), "image/png")
        val discourse = ready(sourceId = "discourse").copy(
            body = "正文",
            attachments = listOf(ComposeAttachment(a), ComposeAttachment(b)),
        )

        val switched = ComposeReducer.reduce(discourse, ComposeEvent.SelectSource("tieba")).state

        assertEquals(listOf(a), switched.attachments.map { it.attachment })
        assertEquals("「贴吧」最多附加 1 个文件，已移除 1 个附件", switched.attachmentNotice)
        assertEquals("正文", switched.body)
    }

    @Test
    fun thePickerOnlyOpensForSourcesThatSupportAttachments() {
        val reduction = ComposeReducer.reduce(ready(), ComposeEvent.PickAttachment)
        assertEquals(listOf(ComposeEffect.PickAttachment), reduction.effects)

        val readOnly = ready().copy(
            sources = listOf(testComposeSources.first().copy(supportsAttachments = false)),
        )
        val blocked = ComposeReducer.reduce(readOnly, ComposeEvent.PickAttachment)
        assertTrue(blocked.effects.isEmpty())
    }

    @Test
    fun clearingTheDraftResetsTheFormAndDiscardsTheStoredCopy() {
        val dirty = ready().copy(
            title = "标题",
            body = "正文",
            attachments = listOf(ComposeAttachment(PostAttachment("a.pdf", byteArrayOf(9)))),
        )

        val cleared = ComposeReducer.reduce(dirty, ComposeEvent.ClearDraft)

        assertEquals("", cleared.state.title)
        assertEquals("", cleared.state.body)
        assertTrue(cleared.state.attachments.isEmpty())
        assertEquals(ComposeDraftStatus.Untouched, cleared.state.draftStatus)
        assertEquals(listOf(ComposeEffect.DiscardDraft("tieba", "1")), cleared.effects)
    }

    @Test
    fun aSubmitCarriesTheAttachmentListInOrder() {
        val first = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val second = PostAttachment("b.pdf", byteArrayOf(2), "application/pdf")
        val reduction = ComposeReducer.reduce(
            ready().copy(
                body = "正文",
                attachments = listOf(ComposeAttachment(first), ComposeAttachment(second)),
            ),
            ComposeEvent.Submit,
        )

        assertEquals(
            listOf(ComposeEffect.Submit("tieba", "1", "", "正文", listOf(first, second))),
            reduction.effects,
        )
    }

    @Test
    fun aFailedChipBlocksSubmitUntilItIsRetriedOrRemoved() {
        val first = PostAttachment("a.png", ByteArray(10) { 1 }, "image/png")
        val second = PostAttachment("b.png", ByteArray(10) { 2 }, "image/png")
        val submitting = ComposeReducer.reduce(
            ready(sourceId = "discourse").copy(
                title = "标题",
                body = "正文",
                attachments = listOf(ComposeAttachment(first), ComposeAttachment(second)),
            ),
            ComposeEvent.Submit,
        ).state
        assertEquals(
            listOf(ComposeAttachmentStatus.Uploading, ComposeAttachmentStatus.Uploading),
            submitting.attachmentStatuses,
            "no byte counter yet means an honest indeterminate state for every chip",
        )

        val midway = ComposeReducer.reduce(
            submitting,
            ComposeEvent.AttachmentUploadProgress(
                attemptId = submitting.submitAttempt,
                uploadedBytes = 10,
                totalBytes = 20,
            ),
        ).state
        assertEquals(
            listOf(ComposeAttachmentStatus.Uploaded, ComposeAttachmentStatus.Uploading),
            midway.attachmentStatuses,
        )
        assertEquals(0.5f, midway.uploadFraction)

        val failed = ComposeReducer.reduce(
            midway,
            ComposeEvent.SubmitFailed(
                "附件「b.png」上传失败：网络中断",
                attemptId = submitting.submitAttempt,
            ),
        ).state

        assertTrue(failed.attachments[1].failed)
        assertFalse(failed.attachments[0].failed)
        assertEquals(1, failed.failedAttachmentCount)
        assertFalse(failed.canSubmit, "a failed file keeps its chip and blocks submit")

        val retried = ComposeReducer.reduce(failed, ComposeEvent.AttachmentRetried(1)).state
        assertFalse(retried.attachments[1].failed)
        assertTrue(retried.canSubmit)

        val removed = ComposeReducer.reduce(failed, ComposeEvent.AttachmentRemoved(1)).state
        assertEquals(1, removed.attachments.size)
        assertTrue(removed.canSubmit)
    }

    @Test
    fun draftSaveFailuresAreSurfacedWithoutLosingInput() {
        val saved = ComposeReducer.reduce(
            ready().copy(body = "正文"),
            ComposeEvent.DraftSaved,
        ).state
        assertEquals(ComposeDraftStatus.Saved, saved.draftStatus)

        val failed = ComposeReducer.reduce(saved, ComposeEvent.DraftSaveFailed("磁盘已满")).state
        assertEquals(ComposeDraftStatus.Error, failed.draftStatus)
        assertEquals("磁盘已满", failed.draftError)
        assertEquals("正文", failed.body)
    }

    @Test
    fun previewTogglesWithoutTouchingTheDraftAndNeverSubmits() {
        val attachment = PostAttachment("photo.png", byteArrayOf(1), "image/png")
        val poll = ComposePoll(question = "Q", options = listOf("A", "B"))
        val draft = ready(sourceId = "discourse").copy(
            title = "标题",
            body = "**加粗** 正文",
            attachments = listOf(ComposeAttachment(attachment)),
            poll = poll,
        )

        val preview = ComposeReducer.reduce(draft, ComposeEvent.TogglePreview)

        assertTrue(preview.state.previewMode)
        assertEquals(draft.body, preview.state.body)
        assertEquals(draft.title, preview.state.title)
        assertEquals(listOf(attachment), preview.state.attachments.map { it.attachment })
        assertEquals(poll, preview.state.poll)
        assertTrue(preview.effects.isEmpty())

        val blocked = ComposeReducer.reduce(preview.state, ComposeEvent.Submit)
        assertEquals(preview.state, blocked.state)
        assertTrue(blocked.effects.isEmpty(), "a submit from preview must never reach the port")

        val backToEdit = ComposeReducer.reduce(preview.state, ComposeEvent.TogglePreview)
        assertFalse(backToEdit.state.previewMode)
        assertEquals(draft.body, backToEdit.state.body)
    }
}
