package ai.saniou.thread.v2.thread

import androidx.compose.runtime.Composable

/**
 * Page-level sheets that the reducer drives (jump, watch level, delete, boosts).
 *
 * Split out of [ThreadPageV2] to keep the page within the project's file budget; every sheet
 * reads its target from the state by id, so a refresh that dropped the row closes it instead
 * of showing a ghost.
 */
@Composable
internal fun ThreadPageOverlaysV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    if (state.jumpDialogOpen) {
        ThreadJumpDialogV2(state = state, onEvent = onEvent)
    }
    if (state.watchSheetOpen) {
        ThreadWatchSheetV2(state = state, onEvent = onEvent)
    }
    state.deleteTargetPostId?.let { postId ->
        ThreadDeleteDialogV2(
            post = state.post(postId),
            onDismiss = { onEvent(ThreadEventV2.DismissDelete) },
            onConfirm = { onEvent(ThreadEventV2.ConfirmDeletePost(postId)) },
        )
    }

    val composer = state.boostComposer
    if (composer.open) {
        BoostComposerSheetV2(
            composer = composer,
            post = state.post(composer.postId),
            onTextChanged = { onEvent(ThreadEventV2.BoostTextChanged(it)) },
            onDismiss = { onEvent(ThreadEventV2.DismissBoostComposer) },
            onSubmit = { onEvent(ThreadEventV2.SubmitBoost) },
        )
    }
    state.boostDeleteTarget?.let { ref ->
        BoostDeleteDialogV2(
            boost = state.boost(ref),
            onDismiss = { onEvent(ThreadEventV2.DismissDeleteBoost) },
            onConfirm = { onEvent(ThreadEventV2.ConfirmDeleteBoost(ref)) },
        )
    }
    state.boostFlagTarget?.let { ref ->
        BoostFlagSheetV2(
            boost = state.boost(ref),
            reasons = state.boostFlagReasons,
            loading = state.boostFlagSending || state.boostFlagReasonsLoading,
            error = state.boostFlagError,
            onDismiss = { onEvent(ThreadEventV2.DismissBoostFlag) },
            onSubmit = { flagTypeId, message ->
                onEvent(ThreadEventV2.SubmitBoostFlag(ref, flagTypeId, message))
            },
        )
    }
}
