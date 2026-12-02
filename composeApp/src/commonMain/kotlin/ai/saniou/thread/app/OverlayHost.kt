package ai.saniou.thread.app

import ai.saniou.coreui.patterns.ThreadConfirmDialog
import ai.saniou.thread.domain.model.activity.ProductActionDanger
import ai.saniou.thread.domain.model.operations.ProductCommandDescriptor
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.usecase.search.SearchLocalContentUseCase
import ai.saniou.thread.feature.challenge.CloudflareVerificationDialog
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import ai.saniou.thread.feature.commands.CommandPalette
import ai.saniou.thread.feature.commands.ProductCommand
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_continue
import thread.composeapp.generated.resources.confirm_data_change
import thread.composeapp.generated.resources.confirm_permanent

/**
 * UI state of the shell overlay stack: the command palette and the pending
 * product-command confirmation. Both used to be loose `remember`ed values in
 * `App()` next to the navigator.
 */
@Stable
class OverlayHostState internal constructor(
    private val restoreFocus: () -> Unit,
) {
    var isPaletteVisible by mutableStateOf(false)
        private set

    var pendingProductCommand by mutableStateOf<ProductCommandDescriptor?>(null)
        private set

    val hasOverlay: Boolean
        get() = isPaletteVisible || pendingProductCommand != null

    fun openPalette() {
        isPaletteVisible = true
    }

    fun dismissPalette() {
        if (!isPaletteVisible) return
        isPaletteVisible = false
        restoreFocus()
    }

    fun requestConfirmation(command: ProductCommandDescriptor) {
        pendingProductCommand = command
    }

    fun dismissConfirmation() {
        if (pendingProductCommand == null) return
        pendingProductCommand = null
        restoreFocus()
    }

    /**
     * Escape/back entry point. Returns `true` only when a shell overlay was
     * closed, so the key keeps falling through to pages that own Escape
     * themselves (reader search, detail-page back).
     */
    fun dismissTopmost(): Boolean = when {
        isPaletteVisible -> {
            dismissPalette()
            true
        }

        pendingProductCommand != null -> {
            dismissConfirmation()
            true
        }

        else -> false
    }
}

@Composable
fun rememberOverlayHostState(restoreFocus: () -> Unit): OverlayHostState {
    val currentRestoreFocus = rememberUpdatedState(restoreFocus)
    return remember { OverlayHostState { currentRestoreFocus.value() } }
}

/**
 * Cloudflare challenge surface. Rendered independently of the session so a
 * verification request that arrives during bootstrap is still visible.
 */
@Composable
fun ChallengeOverlay(
    challenge: UiChallengeHandler.ChallengeRequest?,
    onDismiss: () -> Unit,
    onSuccess: (String) -> Unit,
) {
    if (challenge == null) return
    CloudflareVerificationDialog(
        url = challenge.url,
        onDismissRequest = onDismiss,
        onChallengeSuccess = onSuccess,
    )
}

/**
 * Single owner of the shell's modal surfaces: challenge verification, command
 * palette and destructive-command confirmation.
 *
 * Must be composed inside `ThreadAdaptiveWindow` so the shared `AdaptiveModal`
 * picks the phone bottom-sheet or the wide-window dialog from the real window
 * class instead of the static default.
 */
@Composable
fun OverlayHost(
    hostState: OverlayHostState,
    challenge: UiChallengeHandler.ChallengeRequest?,
    productCommands: List<ProductCommand>,
    searchLocalContent: SearchLocalContentUseCase,
    onDismissChallenge: () -> Unit,
    onChallengeSuccess: (String) -> Unit,
    onWorkspaceCommand: (WorkspaceDestination) -> Unit,
    onProductCommand: (ProductCommandDescriptor) -> Unit,
    onConfirmProductCommand: (ProductCommandDescriptor) -> Unit,
    onSearchResult: (GlobalSearchResult) -> Unit,
) {
    ChallengeOverlay(
        challenge = challenge,
        onDismiss = onDismissChallenge,
        onSuccess = onChallengeSuccess,
    )

    if (hostState.isPaletteVisible) {
        CommandPalette(
            searchLocalContent = searchLocalContent,
            productCommands = productCommands,
            onDismiss = hostState::dismissPalette,
            onCommand = { command -> onWorkspaceCommand(command.destination) },
            onProductCommand = onProductCommand,
            onResult = onSearchResult,
        )
    }

    hostState.pendingProductCommand?.let { command ->
        val destructive = command.danger == ProductActionDanger.DESTRUCTIVE
        ThreadConfirmDialog(
            title = stringResource(
                if (destructive) Res.string.confirm_permanent else Res.string.confirm_data_change,
            ),
            message = command.description,
            confirmLabel = stringResource(Res.string.action_continue),
            danger = destructive,
            onConfirm = {
                hostState.dismissConfirmation()
                onConfirmProductCommand(command)
            },
            onDismiss = hostState::dismissConfirmation,
        )
    }
}
