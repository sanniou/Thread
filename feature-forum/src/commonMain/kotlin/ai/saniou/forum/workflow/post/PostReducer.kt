package ai.saniou.forum.workflow.post

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** Everything that can happen to the post composer, including async completions. */
sealed interface PostAction {
    data class ForumNameChanged(val forumName: String) : PostAction

    /** A saved draft was restored; [draft] already carries the quote/reply context. */
    data class DraftRestored(
        val draft: PostDraft,
        val content: TextFieldValue,
        val updatedAtEpochMillis: Long,
    ) : PostAction

    /** No saved draft: the composer keeps the (context-applied) empty body. */
    data class DraftMissing(val draft: PostDraft) : PostAction

    data object DraftSaveStarted : PostAction
    data class DraftSaved(val updatedAtEpochMillis: Long, val hasContent: Boolean) : PostAction
    data class DraftSaveFailed(val error: PostError) : PostAction

    /** Draft discarded: [draft] is the empty body with quote/reply context re-applied. */
    data class DraftDiscarded(val draft: PostDraft) : PostAction

    data class ContentChanged(val content: TextFieldValue) : PostAction

    /** Insert [text] at the current selection/cursor and place the cursor after it. */
    data class ContentInserted(val text: String) : PostAction

    data class NameChanged(val name: String) : PostAction
    data class TitleChanged(val title: String) : PostAction
    data class AttachmentChanged(val attachment: PostAttachment?) : PostAction
    data class WatermarkChanged(val water: Boolean) : PostAction

    data object EmoticonPickerToggled : PostAction
    data object DiceInputsToggled : PostAction
    data object MoreOptionsToggled : PostAction
    data object ConfirmDialogToggled : PostAction
    data object ErrorCleared : PostAction

    data object SubmitStarted : PostAction

    /** Submit failure; `null` error means "clear the error surface" (the old behavior). */
    data class SubmitFailed(val error: PostError?) : PostAction
    data object SubmitSucceeded : PostAction
}

/**
 * Pure, synchronous state transitions for the composer.
 *
 * No coroutines, repositories or resources here: given the same state and action the result
 * is always identical. Effects (snackbar/navigation) live in the holder.
 */
object PostReducer {
    fun reduce(state: PostUiState, action: PostAction): PostUiState = when (action) {
        is PostAction.ForumNameChanged -> state.copy(forumName = action.forumName)

        is PostAction.DraftRestored -> state.copy(
            postBody = action.draft,
            content = action.content,
            isDraftLoading = false,
            hasRestoredDraft = true,
            draftUpdatedAtEpochMillis = action.updatedAtEpochMillis,
        )

        is PostAction.DraftMissing -> state.copy(
            postBody = action.draft,
            isDraftLoading = false,
        )

        PostAction.DraftSaveStarted -> state.copy(isDraftSaving = true)

        is PostAction.DraftSaved -> state.copy(
            isDraftSaving = false,
            hasRestoredDraft = action.hasContent,
            draftUpdatedAtEpochMillis = action.updatedAtEpochMillis.takeIf { action.hasContent },
        )

        is PostAction.DraftSaveFailed -> state.copy(
            isDraftSaving = false,
            error = action.error,
        )

        is PostAction.DraftDiscarded -> state.copy(
            postBody = action.draft,
            content = TextFieldValue(),
            hasRestoredDraft = false,
            draftUpdatedAtEpochMillis = null,
            isDraftSaving = false,
        )

        is PostAction.ContentChanged -> state.copy(
            content = action.content,
            postBody = state.postBody.copy(content = action.content.text),
        )

        is PostAction.ContentInserted -> {
            val selection = state.content.selection
            val text = state.content.text.replaceRange(
                selection.min,
                selection.max,
                action.text,
            )
            state.copy(
                content = TextFieldValue(
                    text = text,
                    selection = TextRange(selection.min + action.text.length),
                ),
                postBody = state.postBody.copy(content = text),
            )
        }

        is PostAction.NameChanged -> state.copy(
            postBody = state.postBody.copy(name = action.name),
        )

        is PostAction.TitleChanged -> state.copy(
            postBody = state.postBody.copy(title = action.title),
        )

        is PostAction.AttachmentChanged -> state.copy(
            postBody = state.postBody.copy(attachment = action.attachment),
        )

        is PostAction.WatermarkChanged -> state.copy(
            postBody = state.postBody.copy(water = action.water),
        )

        PostAction.EmoticonPickerToggled -> state.copy(
            showEmoticonPicker = !state.showEmoticonPicker,
        )

        PostAction.DiceInputsToggled -> state.copy(showDiceInputs = !state.showDiceInputs)

        PostAction.MoreOptionsToggled -> state.copy(showMoreOptions = !state.showMoreOptions)

        PostAction.ConfirmDialogToggled -> state.copy(showConfirmDialog = !state.showConfirmDialog)

        PostAction.ErrorCleared -> state.copy(error = null)

        PostAction.SubmitStarted -> state.copy(isLoading = true, showConfirmDialog = false)

        is PostAction.SubmitFailed -> state.copy(isLoading = false, error = action.error)

        PostAction.SubmitSucceeded -> state.copy(isLoading = false, isSuccess = true)
    }
}
