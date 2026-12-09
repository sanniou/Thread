package ai.saniou.thread.feature.links

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

/**
 * Renders the link-policy overlays for a controller.
 *
 * One composable so the shell adds a single line: while no link is pending it
 * renders nothing at all, and when one is, it renders the confirm sheet wired to
 * the controller's three real outcomes (open in app, open in the OS handler,
 * remember).
 */
@Composable
fun LinkPolicyHost(
    controller: LinkPolicyController?,
) {
    val active = controller ?: return
    val state by active.state.collectAsState()
    val pending = state.pending ?: return
    LinkConfirmSheet(
        url = pending.url,
        risk = pending.risk,
        onOpenInApp = { active.resolve(LinkOpenChoice.InApp) },
        onOpenSystem = { active.resolve(LinkOpenChoice.System) },
        onRemember = active::rememberAndResolve,
        onDismiss = active::cancel,
    )
}
