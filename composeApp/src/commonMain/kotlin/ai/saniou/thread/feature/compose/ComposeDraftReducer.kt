package ai.saniou.thread.feature.compose

/**
 * Draft lifecycle reducers: restore-only-when-blank, autosave bookkeeping and the
 * explicit clear. Split out of [ComposeReducer] to keep each reducer file small and
 * to keep the storage rules together.
 */
internal object ComposeDraftReducer {

    fun loaded(
        state: ComposeState,
        event: ComposeEvent.DraftLoaded,
    ): ComposeReduction {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        if (event.channelId != state.selectedChannelId) return state.reduction()
        if (state.submitting || state.success != null) return state.reduction()
        if (event.draft.isEmpty) return state.reduction()
        // Typing before the read settles wins: the stored copy is never applied over input.
        if (state.hasDraftContent) {
            return state.copy(
                draftDecision = ComposeDraftDecision.KeptCurrentInput,
            ).reduction()
        }
        // Nothing is restored silently: the user answers a real restore/discard prompt.
        return state.copy(
            pendingDraft = event.draft,
            draftDecision = ComposeDraftDecision.Pending,
        ).reduction()
    }

    fun restoreAccepted(state: ComposeState): ComposeReduction {
        val draft = state.pendingDraft ?: return state.reduction()
        if (state.submitting || state.success != null) return state.reduction()
        val limit = state.attachmentLimit
        val files = draft.attachments
        val kept = files.take(limit)
        val dropped = files.size - kept.size
        val sourceName = state.selectedSource?.name ?: "当前来源"
        val next = state.copy(
            title = draft.title,
            body = draft.body,
            attachments = kept.map(::ComposeAttachment),
            attachmentNotice = if (dropped > 0) {
                "草稿里有 ${files.size} 个附件，「$sourceName」最多保留 $limit 个，已保留前 $limit 个"
            } else {
                null
            },
            poll = draft.poll?.let { poll ->
                ComposePoll(
                    question = poll.question,
                    options = poll.options,
                    multiple = poll.multiple,
                    durationDays = poll.durationDays,
                )
            },
            pendingDraft = null,
            draftDecision = ComposeDraftDecision.Restored,
            draftStatus = ComposeDraftStatus.Saved,
            draftError = null,
        )
        return next.reduction()
    }

    fun restoreDeclined(state: ComposeState): ComposeReduction {
        if (state.pendingDraft == null) return state.reduction()
        val next = state.copy(
            pendingDraft = null,
            draftDecision = ComposeDraftDecision.Discarded,
            draftStatus = ComposeDraftStatus.Untouched,
            draftError = null,
        )
        return next.reduction(next.discardEffects())
    }

    fun saveStarted(state: ComposeState): ComposeReduction {
        if (state.submitting || state.success != null) return state.reduction()
        return state.copy(
            draftStatus = ComposeDraftStatus.Saving,
            draftError = null,
        ).reduction()
    }

    fun saved(state: ComposeState): ComposeReduction {
        if (state.submitting || state.success != null) return state.reduction()
        return state.copy(
            draftStatus = if (state.hasDraftContent) {
                ComposeDraftStatus.Saved
            } else {
                ComposeDraftStatus.Untouched
            },
            draftError = null,
        ).reduction()
    }

    fun saveFailed(state: ComposeState, message: String): ComposeReduction {
        if (state.submitting || state.success != null) return state.reduction()
        return state.copy(
            draftStatus = ComposeDraftStatus.Error,
            draftError = message,
        ).reduction()
    }

    fun clear(state: ComposeState): ComposeReduction {
        if (state.submitting) return state.reduction()
        val next = state.copy(
            title = "",
            body = "",
            attachments = emptyList(),
            attachmentNotice = null,
            pendingDraft = null,
            poll = null,
            previewMode = false,
            error = null,
            draftError = null,
            validation = ComposeValidation(),
            draftStatus = ComposeDraftStatus.Untouched,
        )
        return next.reduction(next.discardEffects())
    }
}

/** Events that mean the user started writing: they settle a pending restore prompt. */
private fun ComposeEvent.isDraftEdit(): Boolean = when (this) {
    is ComposeEvent.TitleChanged,
    is ComposeEvent.BodyChanged,
    is ComposeEvent.AttachmentPicked,
    is ComposeEvent.AttachmentRemoved,
    ComposeEvent.TogglePoll,
    is ComposeEvent.PollQuestionChanged,
    is ComposeEvent.PollOptionChanged,
    ComposeEvent.PollOptionAdded,
    is ComposeEvent.PollOptionRemoved,
    is ComposeEvent.PollMultipleChoiceChanged,
    is ComposeEvent.PollDurationChanged,
    -> true

    else -> false
}

/**
 * A legacy draft must never overwrite input the user already typed: editing before
 * answering the prompt drops the pending copy and records that the draft was superseded.
 * The stored copy is then replaced by the next autosave, which is the normal single-slot
 * draft model — the form itself is never clobbered.
 */
internal fun ComposeReduction.supersedePendingDraftOnEdit(
    event: ComposeEvent,
): ComposeReduction {
    if (state.pendingDraft == null || !event.isDraftEdit()) return this
    return copy(
        state = state.copy(
            pendingDraft = null,
            draftDecision = ComposeDraftDecision.SupersededByEdit,
        ),
    )
}
