package ai.saniou.forum.workflow.post

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostReducerTest {

    private fun reduce(state: PostUiState, action: PostAction) = PostReducer.reduce(state, action)

    @Test
    fun forumNameChangedUpdatesLabel() {
        val state = reduce(PostUiState(), PostAction.ForumNameChanged("A岛"))

        assertEquals("A岛", state.forumName)
    }

    @Test
    fun contentChangeMirrorsTextIntoDraft() {
        val state = reduce(
            PostUiState(),
            PostAction.ContentChanged(TextFieldValue("hello")),
        )

        assertEquals("hello", state.content.text)
        assertEquals("hello", state.postBody.content)
    }

    @Test
    fun insertContentAtCursorAppendsTextAndMovesCursor() {
        val initial = PostUiState(content = TextFieldValue("hello", selection = TextRange(5)))

        val state = reduce(initial, PostAction.ContentInserted(" world"))

        assertEquals("hello world", state.content.text)
        assertEquals(TextRange(11), state.content.selection)
        assertEquals("hello world", state.postBody.content)
    }

    @Test
    fun insertContentReplacesSelectedRange() {
        val initial = PostUiState(content = TextFieldValue("hello", selection = TextRange(1, 4)))

        val state = reduce(initial, PostAction.ContentInserted("[1-3]"))

        assertEquals("h[1-3]o", state.content.text)
        assertEquals(TextRange(6), state.content.selection)
    }

    @Test
    fun nameTitleAndWatermarkChangeDraftFieldsOnly() {
        var state = reduce(PostUiState(), PostAction.NameChanged("nick"))
        state = reduce(state, PostAction.TitleChanged("title"))
        state = reduce(state, PostAction.WatermarkChanged(true))

        assertEquals("nick", state.postBody.name)
        assertEquals("title", state.postBody.title)
        assertTrue(state.postBody.water)
    }

    @Test
    fun attachmentChangeStoresAndClearsAttachment() {
        val attachment = PostAttachment("a.png", byteArrayOf(1, 2, 3), "image/png")
        val withImage = reduce(PostUiState(), PostAction.AttachmentChanged(attachment))
        val withoutImage = reduce(withImage, PostAction.AttachmentChanged(null))

        assertEquals(attachment, withImage.postBody.attachment)
        assertNull(withoutImage.postBody.attachment)
    }

    @Test
    fun togglesFlipOnlyTheirOwnFlag() {
        var state = reduce(PostUiState(), PostAction.EmoticonPickerToggled)
        assertTrue(state.showEmoticonPicker)

        state = reduce(state, PostAction.EmoticonPickerToggled)
        assertFalse(state.showEmoticonPicker)

        state = reduce(state, PostAction.DiceInputsToggled)
        assertTrue(state.showDiceInputs)

        state = reduce(state, PostAction.MoreOptionsToggled)
        assertTrue(state.showMoreOptions)

        state = reduce(state, PostAction.ConfirmDialogToggled)
        assertTrue(state.showConfirmDialog)
    }

    @Test
    fun clearErrorDropsError() {
        val failed = reduce(
            PostUiState(),
            PostAction.DraftSaveFailed(PostError.DraftSaveFailed),
        )

        val cleared = reduce(failed, PostAction.ErrorCleared)

        assertNull(cleared.error)
    }

    @Test
    fun draftRestoredFillsBodyContentAndMetadata() {
        val draft = PostDraft(content = "saved", quotePostId = "p1")

        val state = reduce(
            PostUiState(),
            PostAction.DraftRestored(
                draft = draft,
                content = TextFieldValue("saved"),
                updatedAtEpochMillis = 42L,
            ),
        )

        assertEquals(draft, state.postBody)
        assertEquals("saved", state.content.text)
        assertFalse(state.isDraftLoading)
        assertTrue(state.hasRestoredDraft)
        assertEquals(42L, state.draftUpdatedAtEpochMillis)
    }

    @Test
    fun draftMissingFinishesLoadingWithoutMarkingRestore() {
        val draft = PostDraft(quotePostId = "p1")

        val state = reduce(PostUiState(), PostAction.DraftMissing(draft))

        assertEquals(draft, state.postBody)
        assertFalse(state.isDraftLoading)
        assertFalse(state.hasRestoredDraft)
        assertNull(state.draftUpdatedAtEpochMillis)
    }

    @Test
    fun draftSaveStartedMarksSaving() {
        assertTrue(reduce(PostUiState(), PostAction.DraftSaveStarted).isDraftSaving)
    }

    @Test
    fun draftSavedWithContentRecordsTimestamp() {
        val state = reduce(
            PostUiState(isDraftSaving = true),
            PostAction.DraftSaved(updatedAtEpochMillis = 99L, hasContent = true),
        )

        assertFalse(state.isDraftSaving)
        assertTrue(state.hasRestoredDraft)
        assertEquals(99L, state.draftUpdatedAtEpochMillis)
    }

    @Test
    fun draftSavedWithoutContentClearsTimestampAndRestoreFlag() {
        val state = reduce(
            PostUiState(isDraftSaving = true, hasRestoredDraft = true, draftUpdatedAtEpochMillis = 5L),
            PostAction.DraftSaved(updatedAtEpochMillis = 99L, hasContent = false),
        )

        assertFalse(state.isDraftSaving)
        assertFalse(state.hasRestoredDraft)
        assertNull(state.draftUpdatedAtEpochMillis)
    }

    @Test
    fun draftSaveFailedStopsSavingAndSurfacesError() {
        val state = reduce(
            PostUiState(isDraftSaving = true),
            PostAction.DraftSaveFailed(PostError.Text("disk full")),
        )

        assertFalse(state.isDraftSaving)
        assertEquals(PostError.Text("disk full"), state.error)
    }

    @Test
    fun draftDiscardedResetsBodyAndKeepsInjectedContext() {
        val resetDraft = PostDraft(quotePostId = "p1", replyUserId = "u1")
        val state = reduce(
            PostUiState(
                postBody = PostDraft(content = "x"),
                content = TextFieldValue("x"),
                hasRestoredDraft = true,
                isDraftSaving = true,
                draftUpdatedAtEpochMillis = 10L,
            ),
            PostAction.DraftDiscarded(resetDraft),
        )

        assertEquals(resetDraft, state.postBody)
        assertEquals("", state.content.text)
        assertFalse(state.hasRestoredDraft)
        assertFalse(state.isDraftSaving)
        assertNull(state.draftUpdatedAtEpochMillis)
    }

    @Test
    fun submitStartedClosesConfirmDialogAndMarksLoading() {
        val state = reduce(
            PostUiState(showConfirmDialog = true),
            PostAction.SubmitStarted,
        )

        assertTrue(state.isLoading)
        assertFalse(state.showConfirmDialog)
    }

    @Test
    fun submitSucceededStopsLoadingAndSetsSuccess() {
        val state = reduce(PostUiState(isLoading = true), PostAction.SubmitSucceeded)

        assertFalse(state.isLoading)
        assertTrue(state.isSuccess)
    }

    @Test
    fun submitFailedShowsMessageAndKeepsComposerOpen() {
        val state = reduce(
            PostUiState(isLoading = true),
            PostAction.SubmitFailed(PostError.Text("forbidden")),
        )

        assertFalse(state.isLoading)
        assertFalse(state.isSuccess)
        assertEquals(PostError.Text("forbidden"), state.error)
    }

    @Test
    fun submitFailedWithoutMessageClearsPreviousError() {
        val state = reduce(
            PostUiState(isLoading = true, error = PostError.Text("old")),
            PostAction.SubmitFailed(null),
        )

        assertNull(state.error)
    }

    @Test
    fun canSubmitGatesOnBlankLoadingAndSuccess() {
        assertFalse(PostUiState().canSubmit)
        assertFalse(PostUiState(content = TextFieldValue("  ")).canSubmit)
        assertTrue(PostUiState(content = TextFieldValue("hi")).canSubmit)
        assertFalse(PostUiState(content = TextFieldValue("hi"), isLoading = true).canSubmit)
        assertFalse(PostUiState(content = TextFieldValue("hi"), isSuccess = true).canSubmit)
    }

    @Test
    fun showsDraftActionsForRestoredDraftBodyOrAttachment() {
        assertFalse(PostUiState().showsDraftActions)
        assertTrue(PostUiState(hasRestoredDraft = true).showsDraftActions)
        assertTrue(PostUiState(postBody = PostDraft(content = "hi")).showsDraftActions)
        assertTrue(
            PostUiState(
                postBody = PostDraft(attachment = PostAttachment("a.png", byteArrayOf(1))),
            ).showsDraftActions,
        )
    }
}
