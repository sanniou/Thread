package ai.saniou.thread.v2.compose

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
class ComposeReducerV2Test {

    private fun loaded(): ComposeStateV2 =
        ComposeReducerV2.reduce(
            ComposeStateV2(),
            ComposeEventV2.SourcesLoaded(sources = testComposeSources),
        ).state

    private fun ready(
        sourceId: String = "tieba",
        channelId: String = "1",
    ): ComposeStateV2 {
        val loaded = ComposeReducerV2.reduce(
            ComposeStateV2(),
            ComposeEventV2.SourcesLoaded(
                sources = testComposeSources,
                preferredSourceId = sourceId,
                preferredChannelId = channelId,
            ),
        ).state
        return ComposeReducerV2.reduce(
            loaded,
            ComposeEventV2.ChannelsLoaded(sourceId, testComposeChannelGroups),
        ).state
    }

    @Test
    fun sourcesLoadSelectsThePreferredSourceAndRequestsItsChannels() {
        val reduction = ComposeReducerV2.reduce(
            ComposeStateV2(),
            ComposeEventV2.SourcesLoaded(
                sources = testComposeSources,
                preferredSourceId = "discourse",
            ),
        )

        assertEquals("discourse", reduction.state.selectedSourceId)
        assertEquals(ComposeChannelsPhaseV2.Loading, reduction.state.channelsPhase)
        assertEquals(listOf(ComposeEffectV2.LoadChannels("discourse")), reduction.effects)
    }

    @Test
    fun anUnknownPreferredSourceFallsBackToTheCatalogHead() {
        val state = ComposeReducerV2.reduce(
            ComposeStateV2(),
            ComposeEventV2.SourcesLoaded(
                sources = testComposeSources,
                preferredSourceId = "gone",
            ),
        ).state

        assertEquals("tieba", state.selectedSourceId)
    }

    @Test
    fun selectingASourceResetsChannelsButKeepsTypedText() {
        val before = ready()
            .let { ComposeReducerV2.reduce(it, ComposeEventV2.BodyChanged("写了一半的正文")).state }
            .let { ComposeReducerV2.reduce(it, ComposeEventV2.TitleChanged("标题")).state }

        val reduction = ComposeReducerV2.reduce(
            before,
            ComposeEventV2.SelectSource("discourse"),
        )

        assertEquals("discourse", reduction.state.selectedSourceId)
        assertTrue(reduction.state.channelGroups.isEmpty())
        assertNull(reduction.state.selectedChannelId)
        assertEquals("写了一半的正文", reduction.state.body)
        assertEquals("标题", reduction.state.title)
        assertEquals(
            listOf(ComposeEffectV2.LoadChannels("discourse")),
            reduction.effects,
        )
    }

    @Test
    fun anUnknownSourceSelectionIsIgnored() {
        val before = ready()
        val reduction = ComposeReducerV2.reduce(before, ComposeEventV2.SelectSource("gone"))

        assertEquals(before, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun channelsLoadConsumesThePreferredChannelAndDropsReadOnlyChannels() {
        val state = ComposeReducerV2.reduce(
            ComposeReducerV2.reduce(
                ComposeStateV2(),
                ComposeEventV2.SourcesLoaded(
                    sources = testComposeSources,
                    preferredChannelId = "2",
                ),
            ).state,
            ComposeEventV2.ChannelsLoaded("tieba", testComposeChannelGroups),
        ).state

        assertEquals("2", state.selectedChannelId)
        assertNull(state.preferredChannelId)
        assertEquals(ComposeChannelsPhaseV2.Ready, state.channelsPhase)
        assertNull(state.channel("2-1"), "a channel with canCreateTopic = false must not be selectable")
        assertNotNull(state.channel("1"))
    }

    @Test
    fun channelsFromAnotherSourceNeverLandInTheCurrentSelection() {
        val before = ComposeReducerV2.reduce(
            ComposeStateV2(),
            ComposeEventV2.SourcesLoaded(sources = testComposeSources, preferredSourceId = "discourse"),
        ).state

        val after = ComposeReducerV2.reduce(
            before,
            ComposeEventV2.ChannelsLoaded("tieba", testComposeChannelGroups),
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
        val reduction = ComposeReducerV2.reduce(before, ComposeEventV2.Submit)

        assertEquals("请输入正文", reduction.state.validation.body)
        assertFalse(reduction.state.submitting)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun aSourceThatNeedsATitleRejectsABlankTitle() {
        val before = ready(sourceId = "discourse")
        val reduction = ComposeReducerV2.reduce(
            ComposeReducerV2.reduce(before, ComposeEventV2.BodyChanged("正文")).state,
            ComposeEventV2.Submit,
        )

        assertEquals("请输入标题", reduction.state.validation.title)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun tooLongTitleAndBodyAreRejectedWithTheSourcesDeclaredLimits() {
        val longTitle = "标".repeat(ComposeLimitsV2.TITLE_MAX_LENGTH + 1)
        // The body ceiling is the source's declaration, not a page constant: a source that
        // publishes 100 rejects 101 and a source that publishes none is left to the server.
        val before = ready(sourceId = "discourse").let { state ->
            state.copy(
                sources = state.sources.map {
                    if (it.id == "discourse") it.copy(maxPostLength = 100) else it
                },
            )
        }
        val reduction = ComposeReducerV2.reduce(
            before.copy(title = longTitle, body = "文".repeat(101)),
            ComposeEventV2.Submit,
        )

        assertEquals(
            "标题超出 ${ComposeLimitsV2.TITLE_MAX_LENGTH} 字",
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
        val reduction = ComposeReducerV2.reduce(before, ComposeEventV2.Submit)

        assertTrue(reduction.state.submitting)
        assertEquals(ComposeDraftStatusV2.Submitting, reduction.state.draftStatus)
        assertTrue(reduction.state.validation.isValid)
        assertEquals(
            listOf(ComposeEffectV2.Submit("tieba", "1", "标题", "正文")),
            reduction.effects,
        )
    }

    @Test
    fun aSecondSubmitWhileSubmittingIsIgnored() {
        val submitting = ComposeReducerV2.reduce(
            ready().copy(body = "正文"),
            ComposeEventV2.Submit,
        ).state

        val second = ComposeReducerV2.reduce(submitting, ComposeEventV2.Submit)

        assertEquals(submitting, second.state)
        assertTrue(second.effects.isEmpty())
    }

    @Test
    fun submitCannotFireAfterSuccess() {
        val success = ComposeResultV2(topicId = "t1", sourceId = "tieba")
        val done = ComposeReducerV2.reduce(
            ComposeReducerV2.reduce(
                ready().copy(body = "正文"),
                ComposeEventV2.Submit,
            ).state,
            ComposeEventV2.SubmitSucceeded(success),
        ).state

        val again = ComposeReducerV2.reduce(done, ComposeEventV2.Submit)

        assertEquals(done, again.state)
        assertTrue(again.effects.isEmpty())
    }

    @Test
    fun successCarriesTheResultAndEmitsTheNavigationEffect() {
        val result = ComposeResultV2(topicId = "t9", postId = "p9", sourceId = "tieba")
        val submitting = ready().copy(body = "正文").let {
            ComposeReducerV2.reduce(it, ComposeEventV2.Submit).state
        }

        val reduction = ComposeReducerV2.reduce(
            submitting,
            ComposeEventV2.SubmitSucceeded(result),
        )

        assertFalse(reduction.state.submitting)
        assertEquals(result, reduction.state.success)
        assertEquals(ComposeDraftStatusV2.Submitted, reduction.state.draftStatus)
        assertEquals(listOf(ComposeEffectV2.Finished(result)), reduction.effects)
    }

    @Test
    fun aFailedSubmitKeepsEveryCharacterAndShowsTheRealError() {
        val submitting = ready().copy(title = "标题", body = "正文").let {
            ComposeReducerV2.reduce(it, ComposeEventV2.Submit).state
        }

        val state = ComposeReducerV2.reduce(
            submitting,
            ComposeEventV2.SubmitFailed("网络超时"),
        ).state

        assertFalse(state.submitting)
        assertEquals("网络超时", state.error)
        assertEquals("正文", state.body)
        assertEquals("标题", state.title)
        assertNull(state.success)
        assertEquals(ComposeDraftStatusV2.Unsaved, state.draftStatus)
    }

    @Test
    fun cancelWithTypedTextOpensTheDiscardConfirmAndEmitsNothing() {
        val dirty = ComposeReducerV2.reduce(
            ready(),
            ComposeEventV2.BodyChanged("未保存"),
        ).state

        val reduction = ComposeReducerV2.reduce(dirty, ComposeEventV2.CancelRequested)

        assertTrue(reduction.state.confirmDiscard)
        assertTrue(reduction.effects.isEmpty())

        val confirmed = ComposeReducerV2.reduce(reduction.state, ComposeEventV2.DiscardConfirmed)
        assertFalse(confirmed.state.confirmDiscard)
        assertEquals(listOf(ComposeEffectV2.Cancelled), confirmed.effects)
    }

    @Test
    fun cancelOnACleanDraftLeavesImmediately() {
        val reduction = ComposeReducerV2.reduce(ready(), ComposeEventV2.CancelRequested)

        assertFalse(reduction.state.confirmDiscard)
        assertEquals(listOf(ComposeEffectV2.Cancelled), reduction.effects)
    }

    @Test
    fun dismissingTheDiscardConfirmKeepsTheDraftEditable() {
        val dirty = ready().copy(body = "未保存")
        val confirming = ComposeReducerV2.reduce(dirty, ComposeEventV2.CancelRequested).state

        val dismissed = ComposeReducerV2.reduce(confirming, ComposeEventV2.DiscardDismissed)

        assertFalse(dismissed.state.confirmDiscard)
        assertEquals("未保存", dismissed.state.body)
        assertTrue(dismissed.effects.isEmpty())
    }

    @Test
    fun backIsBlockedWhileASubmitIsInFlight() {
        val submitting = ComposeReducerV2.reduce(
            ready().copy(body = "正文"),
            ComposeEventV2.Submit,
        ).state

        val reduction = ComposeReducerV2.reduce(submitting, ComposeEventV2.CancelRequested)

        assertEquals(submitting, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun editingClearsTheFieldErrorAndLeavesTheOthersAlone() {
        val invalid = ComposeReducerV2.reduce(ready(), ComposeEventV2.Submit).state
        assertEquals("请输入正文", invalid.validation.body)

        val edited = ComposeReducerV2.reduce(
            invalid,
            ComposeEventV2.BodyChanged("正文"),
        ).state

        assertNull(edited.validation.body)
        assertEquals(ComposeDraftStatusV2.Unsaved, edited.draftStatus)
    }

    @Test
    fun aNonPostingSourceIsRejectedByTheCapabilityGate() {
        val state = ready().copy(
            sources = listOf(testComposeSources.first().copy(supportsTopicCreation = false)),
        )

        val reduction = ComposeReducerV2.reduce(state, ComposeEventV2.Submit)

        assertEquals("该来源不支持发帖", reduction.state.validation.source)
        assertFalse(reduction.state.canSubmit)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun retryReloadsSourcesWhenTheCatalogIsEmptyAndChannelsOtherwise() {
        val empty = ComposeReducerV2.reduce(
            ComposeStateV2(),
            ComposeEventV2.SourcesFailed("来源读取失败"),
        ).state
        val fromCatalog = ComposeReducerV2.reduce(empty, ComposeEventV2.Retry)
        assertEquals(listOf(ComposeEffectV2.LoadSources), fromCatalog.effects)

        val fromChannels = ComposeReducerV2.reduce(ready(), ComposeEventV2.Retry)
        assertEquals(listOf(ComposeEffectV2.RefreshChannels("tieba")), fromChannels.effects)
    }

    @Test
    fun aFailedChannelRefreshKeepsTheCachedGroups() {
        val before = ready()
        val failed = ComposeReducerV2.reduce(
            ComposeReducerV2.reduce(before, ComposeEventV2.RefreshChannels).state,
            ComposeEventV2.ChannelsFailed("tieba", "刷新失败"),
        ).state

        assertEquals(ComposeChannelsPhaseV2.Ready, failed.channelsPhase)
        assertEquals("刷新失败", failed.channelsError)
        assertEquals(before.channelGroups, failed.channelGroups)
    }

    @Test
    fun aStoredDraftIsOfferedAsAPromptAndOnlyAppliedAfterTheUserRestoresIt() {
        val draft = ComposeDraftV2(title = "旧标题", body = "旧正文")
        val blank = ready()
        val offered = ComposeReducerV2.reduce(
            blank,
            ComposeEventV2.DraftLoaded("tieba", "1", draft),
        ).state

        // Nothing is restored silently: the form is untouched and the prompt is pending.
        assertEquals("", offered.body)
        assertEquals("", offered.title)
        assertEquals(draft, offered.pendingDraft)
        assertEquals(ComposeDraftDecisionV2.Pending, offered.draftDecision)
        assertNull(offered.draftStatusLabel.ifBlank { null })

        val restored = ComposeReducerV2.reduce(offered, ComposeEventV2.DraftRestoreAccepted).state
        assertEquals("旧正文", restored.body)
        assertEquals("旧标题", restored.title)
        assertEquals(ComposeDraftStatusV2.Saved, restored.draftStatus)
        assertEquals(ComposeDraftDecisionV2.Restored, restored.draftDecision)
        assertNull(restored.pendingDraft)

        val typed = blank.copy(body = "我正在写")
        val untouched = ComposeReducerV2.reduce(
            typed,
            ComposeEventV2.DraftLoaded("tieba", "1", draft),
        ).state
        assertEquals("我正在写", untouched.body)
        assertNull(untouched.pendingDraft)
        assertEquals(ComposeDraftDecisionV2.KeptCurrentInput, untouched.draftDecision)
    }

    @Test
    fun decliningAStoredDraftKeepsTheFormEmptyAndDeletesTheStoredCopy() {
        val declined = ComposeReducerV2.reduce(
            ready().copy(
                pendingDraft = ComposeDraftV2(body = "旧正文"),
                draftDecision = ComposeDraftDecisionV2.Pending,
            ),
            ComposeEventV2.DraftRestoreDeclined,
        )

        assertEquals("", declined.state.body)
        assertNull(declined.state.pendingDraft)
        assertEquals(ComposeDraftDecisionV2.Discarded, declined.state.draftDecision)
        assertEquals(listOf(ComposeEffectV2.DiscardDraft("tieba", "1")), declined.effects)
    }

    @Test
    fun typingBeforeAnsweringThePromptKeepsTheTypedTextAndSupersedesTheDraft() {
        val offered = ComposeReducerV2.reduce(
            ready(),
            ComposeEventV2.DraftLoaded("tieba", "1", ComposeDraftV2(body = "旧正文")),
        ).state

        val typed = ComposeReducerV2.reduce(offered, ComposeEventV2.BodyChanged("新正文")).state

        assertEquals("新正文", typed.body)
        assertNull(typed.pendingDraft)
        assertEquals(ComposeDraftDecisionV2.SupersededByEdit, typed.draftDecision)

        // A late restore action cannot resurrect the superseded draft.
        val lateAccept = ComposeReducerV2.reduce(typed, ComposeEventV2.DraftRestoreAccepted).state
        assertEquals("新正文", lateAccept.body)
    }

    @Test
    fun aDraftForAnotherChannelIsIgnored() {
        val before = ready()
        val reduction = ComposeReducerV2.reduce(
            before,
            ComposeEventV2.DraftLoaded("tieba", "2", ComposeDraftV2(body = "别处的草稿")),
        )

        assertEquals(before, reduction.state)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun pickingAnAttachmentPersistsItAndRemovingItPersistsTheRemoval() {
        val attachment = PostAttachment("photo.png", byteArrayOf(1, 2, 3), "image/png")
        val picked = ComposeReducerV2.reduce(
            ready(),
            ComposeEventV2.AttachmentPicked(attachment),
        )

        assertEquals(listOf(attachment), picked.state.attachments.map { it.attachment })
        assertEquals(ComposeDraftStatusV2.Unsaved, picked.state.draftStatus)
        assertEquals(
            listOf(
                ComposeEffectV2.PersistDraft(
                    "tieba",
                    "1",
                    ComposeDraftV2(attachments = listOf(attachment)),
                ),
            ),
            picked.effects,
        )

        val removed = ComposeReducerV2.reduce(picked.state, ComposeEventV2.AttachmentRemoved(0))
        assertTrue(removed.state.attachments.isEmpty())
        assertEquals(ComposeDraftStatusV2.Untouched, removed.state.draftStatus)
        assertTrue(removed.effects.filterIsInstance<ComposeEffectV2.PersistDraft>().isNotEmpty())
    }

    @Test
    fun aSingleFileSourceRefusesASecondPickWithAVisibleNotice() {
        val first = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val second = PostAttachment("b.png", byteArrayOf(2), "image/png")
        val picked = ComposeReducerV2.reduce(
            ready(sourceId = "tieba"),
            ComposeEventV2.AttachmentPicked(first),
        ).state

        val blocked = ComposeReducerV2.reduce(picked, ComposeEventV2.AttachmentPicked(second))

        assertEquals(listOf(first), blocked.state.attachments.map { it.attachment })
        assertEquals("贴吧 每条内容只能附加 1 个文件", blocked.state.attachmentNotice)
        assertTrue(blocked.effects.none { it is ComposeEffectV2.PersistDraft })
        assertEquals(1, blocked.state.attachmentLimit)
        assertFalse(blocked.state.canAddAttachment)
    }

    @Test
    fun aMultiFileSourceAppendsUntilItsDeclaredLimit() {
        val files = (1..10).map { PostAttachment("$it.png", byteArrayOf(it.toByte()), "image/png") }
        var state = ready(sourceId = "discourse")
        files.forEach { file ->
            state = ComposeReducerV2.reduce(state, ComposeEventV2.AttachmentPicked(file)).state
        }

        assertEquals(10, state.attachments.size)
        assertEquals(10, state.attachmentLimit)
        assertFalse(state.canAddAttachment)

        val overflow = ComposeReducerV2.reduce(
            state,
            ComposeEventV2.AttachmentPicked(PostAttachment("11.png", byteArrayOf(11), "image/png")),
        )
        assertEquals(10, overflow.state.attachments.size)
        assertEquals("Linux.do 每条内容最多附加 10 个文件", overflow.state.attachmentNotice)
    }

    @Test
    fun aDuplicatePickIsRefusedInsteadOfUploadingTheSameFileTwice() {
        val file = PostAttachment("same.png", byteArrayOf(4, 5, 6), "image/png")
        val picked = ComposeReducerV2.reduce(
            ready(sourceId = "discourse"),
            ComposeEventV2.AttachmentPicked(file),
        ).state

        val duplicate = ComposeReducerV2.reduce(
            picked,
            ComposeEventV2.AttachmentPicked(PostAttachment("same.png", byteArrayOf(4, 5, 6))),
        )

        assertEquals(1, duplicate.state.attachments.size)
        assertEquals("「same.png」已在附件列表里", duplicate.state.attachmentNotice)
        assertTrue(duplicate.effects.none { it is ComposeEffectV2.PersistDraft })
    }

    @Test
    fun switchingToASingleFileSourceClampsTheListWithAVisibleNotice() {
        val a = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val b = PostAttachment("b.png", byteArrayOf(2), "image/png")
        val discourse = ready(sourceId = "discourse").copy(
            body = "正文",
            attachments = listOf(ComposeAttachmentV2(a), ComposeAttachmentV2(b)),
        )

        val switched = ComposeReducerV2.reduce(discourse, ComposeEventV2.SelectSource("tieba")).state

        assertEquals(listOf(a), switched.attachments.map { it.attachment })
        assertEquals("「贴吧」最多附加 1 个文件，已移除 1 个附件", switched.attachmentNotice)
        assertEquals("正文", switched.body)
    }

    @Test
    fun thePickerOnlyOpensForSourcesThatSupportAttachments() {
        val reduction = ComposeReducerV2.reduce(ready(), ComposeEventV2.PickAttachment)
        assertEquals(listOf(ComposeEffectV2.PickAttachment), reduction.effects)

        val readOnly = ready().copy(
            sources = listOf(testComposeSources.first().copy(supportsAttachments = false)),
        )
        val blocked = ComposeReducerV2.reduce(readOnly, ComposeEventV2.PickAttachment)
        assertTrue(blocked.effects.isEmpty())
    }

    @Test
    fun clearingTheDraftResetsTheFormAndDiscardsTheStoredCopy() {
        val dirty = ready().copy(
            title = "标题",
            body = "正文",
            attachments = listOf(ComposeAttachmentV2(PostAttachment("a.pdf", byteArrayOf(9)))),
        )

        val cleared = ComposeReducerV2.reduce(dirty, ComposeEventV2.ClearDraft)

        assertEquals("", cleared.state.title)
        assertEquals("", cleared.state.body)
        assertTrue(cleared.state.attachments.isEmpty())
        assertEquals(ComposeDraftStatusV2.Untouched, cleared.state.draftStatus)
        assertEquals(listOf(ComposeEffectV2.DiscardDraft("tieba", "1")), cleared.effects)
    }

    @Test
    fun aSubmitCarriesTheAttachmentListInOrder() {
        val first = PostAttachment("a.png", byteArrayOf(1), "image/png")
        val second = PostAttachment("b.pdf", byteArrayOf(2), "application/pdf")
        val reduction = ComposeReducerV2.reduce(
            ready().copy(
                body = "正文",
                attachments = listOf(ComposeAttachmentV2(first), ComposeAttachmentV2(second)),
            ),
            ComposeEventV2.Submit,
        )

        assertEquals(
            listOf(ComposeEffectV2.Submit("tieba", "1", "", "正文", listOf(first, second))),
            reduction.effects,
        )
    }

    @Test
    fun aFailedChipBlocksSubmitUntilItIsRetriedOrRemoved() {
        val first = PostAttachment("a.png", ByteArray(10) { 1 }, "image/png")
        val second = PostAttachment("b.png", ByteArray(10) { 2 }, "image/png")
        val submitting = ComposeReducerV2.reduce(
            ready(sourceId = "discourse").copy(
                title = "标题",
                body = "正文",
                attachments = listOf(ComposeAttachmentV2(first), ComposeAttachmentV2(second)),
            ),
            ComposeEventV2.Submit,
        ).state
        assertEquals(
            listOf(ComposeAttachmentStatusV2.Uploading, ComposeAttachmentStatusV2.Uploading),
            submitting.attachmentStatuses,
            "no byte counter yet means an honest indeterminate state for every chip",
        )

        val midway = ComposeReducerV2.reduce(
            submitting,
            ComposeEventV2.AttachmentUploadProgress(
                attemptId = submitting.submitAttempt,
                uploadedBytes = 10,
                totalBytes = 20,
            ),
        ).state
        assertEquals(
            listOf(ComposeAttachmentStatusV2.Uploaded, ComposeAttachmentStatusV2.Uploading),
            midway.attachmentStatuses,
        )
        assertEquals(0.5f, midway.uploadFraction)

        val failed = ComposeReducerV2.reduce(
            midway,
            ComposeEventV2.SubmitFailed(
                "附件「b.png」上传失败：网络中断",
                attemptId = submitting.submitAttempt,
            ),
        ).state

        assertTrue(failed.attachments[1].failed)
        assertFalse(failed.attachments[0].failed)
        assertEquals(1, failed.failedAttachmentCount)
        assertFalse(failed.canSubmit, "a failed file keeps its chip and blocks submit")

        val retried = ComposeReducerV2.reduce(failed, ComposeEventV2.AttachmentRetried(1)).state
        assertFalse(retried.attachments[1].failed)
        assertTrue(retried.canSubmit)

        val removed = ComposeReducerV2.reduce(failed, ComposeEventV2.AttachmentRemoved(1)).state
        assertEquals(1, removed.attachments.size)
        assertTrue(removed.canSubmit)
    }

    @Test
    fun draftSaveFailuresAreSurfacedWithoutLosingInput() {
        val saved = ComposeReducerV2.reduce(
            ready().copy(body = "正文"),
            ComposeEventV2.DraftSaved,
        ).state
        assertEquals(ComposeDraftStatusV2.Saved, saved.draftStatus)

        val failed = ComposeReducerV2.reduce(saved, ComposeEventV2.DraftSaveFailed("磁盘已满")).state
        assertEquals(ComposeDraftStatusV2.Error, failed.draftStatus)
        assertEquals("磁盘已满", failed.draftError)
        assertEquals("正文", failed.body)
    }

    @Test
    fun previewTogglesWithoutTouchingTheDraftAndNeverSubmits() {
        val attachment = PostAttachment("photo.png", byteArrayOf(1), "image/png")
        val poll = ComposePollV2(question = "Q", options = listOf("A", "B"))
        val draft = ready(sourceId = "discourse").copy(
            title = "标题",
            body = "**加粗** 正文",
            attachments = listOf(ComposeAttachmentV2(attachment)),
            poll = poll,
        )

        val preview = ComposeReducerV2.reduce(draft, ComposeEventV2.TogglePreview)

        assertTrue(preview.state.previewMode)
        assertEquals(draft.body, preview.state.body)
        assertEquals(draft.title, preview.state.title)
        assertEquals(listOf(attachment), preview.state.attachments.map { it.attachment })
        assertEquals(poll, preview.state.poll)
        assertTrue(preview.effects.isEmpty())

        val blocked = ComposeReducerV2.reduce(preview.state, ComposeEventV2.Submit)
        assertEquals(preview.state, blocked.state)
        assertTrue(blocked.effects.isEmpty(), "a submit from preview must never reach the port")

        val backToEdit = ComposeReducerV2.reduce(preview.state, ComposeEventV2.TogglePreview)
        assertFalse(backToEdit.state.previewMode)
        assertEquals(draft.body, backToEdit.state.body)
    }
}
