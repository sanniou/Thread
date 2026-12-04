package ai.saniou.thread.v2.compose

/**
 * Draft lifecycle reducers: restore-only-when-blank, autosave bookkeeping and the
 * explicit clear. Split out of [ComposeReducerV2] to keep each reducer file small and
 * to keep the storage rules together.
 */
internal object ComposeDraftReducerV2 {

    fun loaded(
        state: ComposeStateV2,
        event: ComposeEventV2.DraftLoaded,
    ): ComposeReductionV2 {
        if (event.sourceId != state.selectedSourceId) return state.reduction()
        if (event.channelId != state.selectedChannelId) return state.reduction()
        if (state.submitting || state.success != null) return state.reduction()
        if (event.draft.isEmpty) return state.reduction()
        // Typing before the read settles wins: the stored copy is never applied over input.
        if (state.hasDraftContent) {
            return state.copy(
                draftDecision = ComposeDraftDecisionV2.KeptCurrentInput,
            ).reduction()
        }
        // Nothing is restored silently: the user answers a real restore/discard prompt.
        return state.copy(
            pendingDraft = event.draft,
            draftDecision = ComposeDraftDecisionV2.Pending,
        ).reduction()
    }

    fun restoreAccepted(state: ComposeStateV2): ComposeReductionV2 {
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
            attachments = kept.map(::ComposeAttachmentV2),
            attachmentNotice = if (dropped > 0) {
                "草稿里有 ${files.size} 个附件，「$sourceName」最多保留 $limit 个，已保留前 $limit 个"
            } else {
                null
            },
            poll = draft.poll?.let { poll ->
                ComposePollV2(
                    question = poll.question,
                    options = poll.options,
                    multiple = poll.multiple,
                    durationDays = poll.durationDays,
                )
            },
            pendingDraft = null,
            draftDecision = ComposeDraftDecisionV2.Restored,
            draftStatus = ComposeDraftStatusV2.Saved,
            draftError = null,
        )
        return next.reduction()
    }

    fun restoreDeclined(state: ComposeStateV2): ComposeReductionV2 {
        if (state.pendingDraft == null) return state.reduction()
        val next = state.copy(
            pendingDraft = null,
            draftDecision = ComposeDraftDecisionV2.Discarded,
            draftStatus = ComposeDraftStatusV2.Untouched,
            draftError = null,
        )
        return next.reduction(next.discardEffects())
    }

    fun saveStarted(state: ComposeStateV2): ComposeReductionV2 {
        if (state.submitting || state.success != null) return state.reduction()
        return state.copy(
            draftStatus = ComposeDraftStatusV2.Saving,
            draftError = null,
        ).reduction()
    }

    fun saved(state: ComposeStateV2): ComposeReductionV2 {
        if (state.submitting || state.success != null) return state.reduction()
        return state.copy(
            draftStatus = if (state.hasDraftContent) {
                ComposeDraftStatusV2.Saved
            } else {
                ComposeDraftStatusV2.Untouched
            },
            draftError = null,
        ).reduction()
    }

    fun saveFailed(state: ComposeStateV2, message: String): ComposeReductionV2 {
        if (state.submitting || state.success != null) return state.reduction()
        return state.copy(
            draftStatus = ComposeDraftStatusV2.Error,
            draftError = message,
        ).reduction()
    }

    fun clear(state: ComposeStateV2): ComposeReductionV2 {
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
            validation = ComposeValidationV2(),
            draftStatus = ComposeDraftStatusV2.Untouched,
        )
        return next.reduction(next.discardEffects())
    }
}

/** Events that mean the user started writing: they settle a pending restore prompt. */
private fun ComposeEventV2.isDraftEdit(): Boolean = when (this) {
    is ComposeEventV2.TitleChanged,
    is ComposeEventV2.BodyChanged,
    is ComposeEventV2.AttachmentPicked,
    is ComposeEventV2.AttachmentRemoved,
    ComposeEventV2.TogglePoll,
    is ComposeEventV2.PollQuestionChanged,
    is ComposeEventV2.PollOptionChanged,
    ComposeEventV2.PollOptionAdded,
    is ComposeEventV2.PollOptionRemoved,
    is ComposeEventV2.PollMultipleChoiceChanged,
    is ComposeEventV2.PollDurationChanged,
    -> true

    else -> false
}

/**
 * A legacy draft must never overwrite input the user already typed: editing before
 * answering the prompt drops the pending copy and records that the draft was superseded.
 * The stored copy is then replaced by the next autosave, which is the normal single-slot
 * draft model — the form itself is never clobbered.
 */
internal fun ComposeReductionV2.supersedePendingDraftOnEdit(
    event: ComposeEventV2,
): ComposeReductionV2 {
    if (state.pendingDraft == null || !event.isDraftEdit()) return this
    return copy(
        state = state.copy(
            pendingDraft = null,
            draftDecision = ComposeDraftDecisionV2.SupersededByEdit,
        ),
    )
}
