package ai.saniou.thread.v2.compose

import ai.saniou.thread.domain.model.forum.PostAttachment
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
    fun tooLongTitleAndBodyAreRejectedWithTheRealLimits() {
        val longTitle = "标".repeat(ComposeLimitsV2.TITLE_MAX_LENGTH + 1)
        val longBody = "文".repeat(ComposeLimitsV2.BODY_MAX_LENGTH + 1)

        val reduction = ComposeReducerV2.reduce(
            ready(sourceId = "discourse")
                .copy(title = longTitle, body = longBody),
            ComposeEventV2.Submit,
        )

        assertEquals(
            "标题超出 ${ComposeLimitsV2.TITLE_MAX_LENGTH} 字",
            reduction.state.validation.title,
        )
        assertEquals(
            "正文超出 ${ComposeLimitsV2.BODY_MAX_LENGTH} 字",
            reduction.state.validation.body,
        )
        assertTrue(reduction.effects.isEmpty())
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
    fun aStoredDraftIsRestoredOnlyIntoABlankForm() {
        val draft = ComposeDraftV2(title = "旧标题", body = "旧正文")
        val blank = ready()
        val restored = ComposeReducerV2.reduce(
            blank,
            ComposeEventV2.DraftLoaded("tieba", "1", draft),
        ).state

        assertEquals("旧正文", restored.body)
        assertEquals("旧标题", restored.title)
        assertEquals(ComposeDraftStatusV2.Saved, restored.draftStatus)

        val typed = blank.copy(body = "我正在写")
        val untouched = ComposeReducerV2.reduce(
            typed,
            ComposeEventV2.DraftLoaded("tieba", "1", draft),
        ).state

        assertEquals("我正在写", untouched.body)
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

        assertEquals(attachment, picked.state.attachment)
        assertEquals(ComposeDraftStatusV2.Unsaved, picked.state.draftStatus)
        assertEquals(
            listOf(ComposeEffectV2.PersistDraft("tieba", "1", ComposeDraftV2(attachment = attachment))),
            picked.effects,
        )

        val removed = ComposeReducerV2.reduce(picked.state, ComposeEventV2.AttachmentRemoved)
        assertNull(removed.state.attachment)
        assertEquals(ComposeDraftStatusV2.Untouched, removed.state.draftStatus)
        assertTrue(removed.effects.filterIsInstance<ComposeEffectV2.PersistDraft>().isNotEmpty())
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
            attachment = PostAttachment("a.pdf", byteArrayOf(9)),
        )

        val cleared = ComposeReducerV2.reduce(dirty, ComposeEventV2.ClearDraft)

        assertEquals("", cleared.state.title)
        assertEquals("", cleared.state.body)
        assertNull(cleared.state.attachment)
        assertEquals(ComposeDraftStatusV2.Untouched, cleared.state.draftStatus)
        assertEquals(listOf(ComposeEffectV2.DiscardDraft("tieba", "1")), cleared.effects)
    }

    @Test
    fun aSubmitCarriesTheAttachment() {
        val attachment = PostAttachment("photo.png", byteArrayOf(1), "image/png")
        val reduction = ComposeReducerV2.reduce(
            ready().copy(body = "正文", attachment = attachment),
            ComposeEventV2.Submit,
        )

        assertEquals(
            listOf(ComposeEffectV2.Submit("tieba", "1", "", "正文", attachment)),
            reduction.effects,
        )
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
}
