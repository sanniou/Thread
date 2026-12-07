package ai.saniou.thread.v2.update

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope

/**
 * Host for the update sheet: owns the store, starts the policy observation, and renders the
 * sheet while [open].
 *
 * The store lives as long as the sheet is shown. That is deliberate: the sheet is a modal
 * surface over Settings, and a check or download that outlived the sheet would be invisible
 * progress the user cannot cancel. Closing the sheet cancels both through
 * [UpdateStoreV2.stop], which also deletes a partial package.
 */
@Composable
fun UpdateSheetHostV2(
    dependencies: UpdateDependenciesV2,
    currentVersion: String,
    open: Boolean,
    onDismiss: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
) {
    if (!open) return
    val scope = rememberCoroutineScope()
    val store = remember(dependencies) {
        UpdateStoreV2(dependencies = dependencies, scope = scope)
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()
    UpdateSheetV2(
        state = state,
        currentVersion = currentVersion,
        onCheck = { store.dispatch(UpdateEventV2.CheckRequested) },
        onDownload = { store.dispatch(UpdateEventV2.DownloadRequested) },
        onCancelDownload = { store.dispatch(UpdateEventV2.CancelRequested) },
        onOpenPackage = { store.dispatch(UpdateEventV2.OpenPackageRequested) },
        onOpenReleasePage = onOpenReleasePage,
        onCopyDownloadLink = { store.dispatch(UpdateEventV2.CopyDownloadLinkRequested) },
        onPolicySelected = { store.dispatch(UpdateEventV2.PolicySelected(it)) },
        onDismiss = onDismiss,
        canOpenPackage = dependencies.canOpenPackage,
    )
}
