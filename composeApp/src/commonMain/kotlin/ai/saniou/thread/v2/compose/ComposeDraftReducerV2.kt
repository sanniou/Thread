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
        // Never clobber typed input: a restore is only legal while the form is blank.
        if (state.hasDraftContent || state.submitting || state.success != null) {
            return state.reduction()
        }
        if (event.draft.isEmpty) return state.reduction()
        return state.copy(
            title = event.draft.title,
            body = event.draft.body,
            attachment = event.draft.attachment,
            poll = event.draft.poll?.let { draft ->
                ComposePollV2(
                    question = draft.question,
                    options = draft.options,
                    multiple = draft.multiple,
                    durationDays = draft.durationDays,
                )
            },
            draftStatus = ComposeDraftStatusV2.Saved,
            draftError = null,
        ).reduction()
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
            attachment = null,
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
