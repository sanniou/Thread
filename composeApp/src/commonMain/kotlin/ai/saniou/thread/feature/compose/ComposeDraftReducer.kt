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
            pendingDraftOrigin = event.origin,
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
            pendingDraftOrigin = null,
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
            pendingDraftOrigin = null,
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
            pendingDraftOrigin = null,
            draftConflict = null,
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

/** A 409 is a real dialog, not a retry: autosave pauses until the reader chooses. */
internal fun conflictDetected(
    state: ComposeState,
    conflict: ComposeDraftConflict,
): ComposeReduction {
    if (state.submitting || state.success != null) return state.reduction()
    return state.copy(
        draftConflict = conflict,
        draftStatus = ComposeDraftStatus.Conflict,
        draftError = null,
    ).reduction()
}

internal fun conflictKeepLocal(state: ComposeState): ComposeReduction {
    val conflict = state.draftConflict ?: return state.reduction()
    val sourceId = state.selectedSourceId ?: return state.reduction()
    val channelId = state.selectedChannelId ?: return state.reduction()
    if (!conflict.canForce) return state.reduction()
    return state.copy(
        draftConflict = null,
        draftStatus = ComposeDraftStatus.Saving,
        draftError = null,
    ).reduction(
        ComposeEffect.SaveDraftForced(
            sourceId = sourceId,
            channelId = channelId,
            draft = conflict.local,
            remoteSequence = conflict.remoteSequence,
        ),
    )
}

/**
 * Field-level merge: a field the reader did not change since [ComposeDraftConflict.base]
 * takes the server value; a field changed locally keeps the local value. Attachments and
 * the poll stay local because the server composer draft cannot carry them.
 *
 * The merge needs a baseline: without one ([ComposeDraftConflict.canMerge] false) every
 * field is unjudgeable, so the local text is kept verbatim rather than taking the server
 * text — a merge must never discard what the reader typed.
 */
internal fun conflictMerge(state: ComposeState): ComposeReduction {
    val conflict = state.draftConflict ?: return state.reduction()
    val sourceId = state.selectedSourceId ?: return state.reduction()
    val channelId = state.selectedChannelId ?: return state.reduction()
    if (!conflict.canForce) return state.reduction()
    val base = conflict.base
    val merged = conflict.local.copy(
        title = if (base != null && conflict.local.title == base.title) {
            conflict.remote.title
        } else {
            conflict.local.title
        },
        body = if (base != null && conflict.local.body == base.body) {
            conflict.remote.body
        } else {
            conflict.local.body
        },
        attachments = state.attachments.map { it.attachment },
        poll = state.poll?.toDraft(),
        water = state.water,
        original = state.original,
        authorName = state.authorName,
    )
    return state.copy(
        title = merged.title,
        body = merged.body,
        draftConflict = null,
        draftStatus = ComposeDraftStatus.Saving,
        draftError = null,
    ).reduction(
        ComposeEffect.SaveDraftForced(
            sourceId = sourceId,
            channelId = channelId,
            draft = merged,
            remoteSequence = conflict.remoteSequence,
        ),
    )
}

internal fun conflictUseServer(state: ComposeState): ComposeReduction {
    val conflict = state.draftConflict ?: return state.reduction()
    val sourceId = state.selectedSourceId ?: return state.reduction()
    val channelId = state.selectedChannelId ?: return state.reduction()
    return state.copy(
        title = conflict.remote.title,
        body = conflict.remote.body,
        draftConflict = null,
        pendingDraft = null,
        pendingDraftOrigin = null,
        draftStatus = ComposeDraftStatus.Unsaved,
        draftError = null,
    ).reduction(
        ComposeEffect.AdoptRemoteDraft(
            sourceId = sourceId,
            channelId = channelId,
            remote = conflict.remote,
            remoteSequence = conflict.remoteSequence,
        ),
    )
}

internal fun conflictDismissed(state: ComposeState): ComposeReduction {
    if (state.draftConflict == null) return state.reduction()
    return state.copy(
        draftConflict = null,
        // The local copy was already persisted before the 409 surfaced.
        draftStatus = if (state.hasDraftContent) {
            ComposeDraftStatus.Saved
        } else {
            ComposeDraftStatus.Untouched
        },
    ).reduction()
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
