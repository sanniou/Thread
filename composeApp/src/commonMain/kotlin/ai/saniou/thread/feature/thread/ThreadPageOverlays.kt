package ai.saniou.thread.feature.thread

import androidx.compose.runtime.Composable

/**
 * Page-level sheets that the reducer drives (jump, watch level, delete, boosts).
 *
 * Split out of [ThreadPage] to keep the page within the project's file budget; every sheet
 * reads its target from the state by id, so a refresh that dropped the row closes it instead
 * of showing a ghost.
 */
@Composable
internal fun ThreadPageOverlays(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    /** Opens a referenced topic through the host's route; null keeps the action absent. */
    onOpenTopic: ((String) -> Unit)? = null,
) {
    if (state.jumpDialogOpen) {
        ThreadJumpDialog(state = state, onEvent = onEvent)
    }
    if (state.reference.open) {
        ThreadReferenceSheet(
            state = state.reference,
            onDismiss = { onEvent(DismissReference) },
            onCopy = { onEvent(CopyReferenceNumber) },
            onRetry = { onEvent(RetryReference) },
            onOpenTopic = onOpenTopic?.let { open ->
                {
                    onEvent(DismissReference)
                    open(state.reference.reference?.topicId.orEmpty())
                }
            },
        )
    }
    if (state.watchSheetOpen) {
        ThreadWatchSheet(state = state, onEvent = onEvent)
    }
    state.deleteTargetPostId?.let { postId ->
        ThreadDeleteDialog(
            post = state.post(postId),
            onDismiss = { onEvent(ThreadEvent.DismissDelete) },
            onConfirm = { onEvent(ThreadEvent.ConfirmDeletePost(postId)) },
        )
    }

    val composer = state.boostComposer
    if (composer.open) {
        BoostComposerSheet(
            composer = composer,
            post = state.post(composer.postId),
            onTextChanged = { onEvent(ThreadEvent.BoostTextChanged(it)) },
            onDismiss = { onEvent(ThreadEvent.DismissBoostComposer) },
            onSubmit = { onEvent(ThreadEvent.SubmitBoost) },
        )
    }
    state.boostDeleteTarget?.let { ref ->
        BoostDeleteDialog(
            boost = state.boost(ref),
            onDismiss = { onEvent(ThreadEvent.DismissDeleteBoost) },
            onConfirm = { onEvent(ThreadEvent.ConfirmDeleteBoost(ref)) },
        )
    }
    state.boostFlagTarget?.let { ref ->
        BoostFlagSheet(
            boost = state.boost(ref),
            reasons = state.boostFlagReasons,
            loading = state.boostFlagSending || state.boostFlagReasonsLoading,
            error = state.boostFlagError,
            onDismiss = { onEvent(ThreadEvent.DismissBoostFlag) },
            onSubmit = { flagTypeId, message ->
                onEvent(ThreadEvent.SubmitBoostFlag(ref, flagTypeId, message))
            },
        )
    }
}
