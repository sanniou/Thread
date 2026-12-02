package ai.saniou.forum.workflow.post

import ai.saniou.thread.domain.model.forum.PostDraft

/**
 * The single immutable UI state of the post composer.
 *
 * @property error composer failure shown in the dialog. [PostError.DraftSaveFailed] has no
 * message, so the screen renders the localized fallback.
 * @property content the editable body plus its selection; [ComposerText] keeps this state free of
 * Compose types (the screen converts it to a text field at the boundary).
 * @property supportsAttachments whether the composer's source accepts image attachments; the
 * capability is resolved by the holder from [PostCapabilities].
 */
data class PostUiState(
    val forumName: String = "",
    val isLoading: Boolean = false,
    val error: PostError? = null,
    val isSuccess: Boolean = false,
    val postBody: PostDraft = PostDraft(),
    val content: ComposerText = ComposerText.Empty,
    val supportsAttachments: Boolean = false,
    val showEmoticonPicker: Boolean = false,
    val showDiceInputs: Boolean = false,
    val showMoreOptions: Boolean = false,
    val showConfirmDialog: Boolean = false,
    val isDraftLoading: Boolean = true,
    val isDraftSaving: Boolean = false,
    val hasRestoredDraft: Boolean = false,
    val draftUpdatedAtEpochMillis: Long? = null,
) {
    /** Send button gate: non-blank body and nothing in flight. */
    val canSubmit: Boolean get() = content.text.isNotBlank() && !isLoading && !isSuccess

    /** Whether the top bar shows the draft status/discard actions. */
    val showsDraftActions: Boolean
        get() = hasRestoredDraft || postBody.content.isNotBlank() || postBody.attachment != null
}

/** Logical composer failure. */
sealed interface PostError {
    /** Server/exception message rendered verbatim. */
    data class Text(val text: String) : PostError

    /** Draft persistence failed without a message; the screen renders the localized fallback. */
    data object DraftSaveFailed : PostError
}
