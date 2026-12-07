package ai.saniou.thread.v2.app

import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.intake.ClipboardIntakeEffectV2
import ai.saniou.thread.v2.intake.ClipboardIntakeEventV2
import ai.saniou.thread.v2.intake.ClipboardIntakeStateV2
import ai.saniou.thread.v2.intake.ClipboardIntakeStoreV2
import ai.saniou.thread.v2.intake.ClipboardOfferCardV2
import ai.saniou.thread.v2.intake.rememberClipboardReaderV2
import ai.saniou.thread.v2.links.LinkPolicyControllerV2
import ai.saniou.thread.v2.links.LinkPolicyHostV2
import ai.saniou.thread.v2.perf.PerfOverlayHostV2
import ai.saniou.thread.v2.perf.ShellDiagnosticsStateV2
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * The app-level surfaces family 1.19 added, in one place.
 *
 * Extracted from `ThreadV2App` so that file does not grow: everything here is an
 * overlay that composes above the shell and below the account sheet, and each one
 * is mounted only when the host installed the store behind it.
 *
 * Every member is optional on purpose. A host with no [linkPolicy] keeps the old
 * "hand the URL to the OS" behaviour, a host with no [clipboardIntake] never reads
 * the clipboard, and a host with no [diagnosticsState] never mounts a frame loop.
 */
@Composable
fun BoxScope.AppLevelOverlaysV2(
    linkPolicy: LinkPolicyControllerV2?,
    clipboardIntake: ClipboardIntakeStoreV2?,
    clipboardState: ClipboardIntakeStateV2?,
    diagnosticsState: ShellDiagnosticsStateV2?,
    /** Navigates to the browser route for an "open in app" decision. */
    onOpenInBrowser: (String) -> Unit,
    /** The OS handler, used when no link policy is installed. */
    onOpenExternal: (String) -> Unit,
) {
    // Clipboard intake: two real triggers (cold start, window focus regain). The
    // effect is only mounted when the host installed a store, so a host that has
    // none never reads the clipboard at all.
    val clipboardReader = rememberClipboardReaderV2()
    ClipboardIntakeEffectV2(
        enabled = clipboardIntake != null,
        onLink = { url -> clipboardIntake?.dispatch(ClipboardIntakeEventV2.Offer(url)) },
        read = clipboardReader,
    )

    // The outbound-link confirm. Renders nothing unless a link is actually
    // waiting, so a host without a policy is byte-for-byte the old shell.
    LinkPolicyHostV2(controller = linkPolicy)

    // Clipboard offer: a non-blocking card, never a sheet, because the user did
    // not ask for it. 打开 routes through the same link policy as any other link.
    clipboardState?.offer?.let { offer ->
        ClipboardOfferCardV2(
            offer = offer,
            onOpen = {
                clipboardIntake?.dispatch(ClipboardIntakeEventV2.Accept)
                val policy = linkPolicy
                if (policy != null) {
                    policy.request(offer.url)
                } else {
                    onOpenExternal(offer.url)
                }
            },
            onDismiss = { clipboardIntake?.dispatch(ClipboardIntakeEventV2.Dismiss) },
            onSuppress = { clipboardIntake?.dispatch(ClipboardIntakeEventV2.SuppressCurrent) },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(ThreadThemeV2.spacing.s6),
        )
    }

    // An "open in app" decision becomes the browser route on this frame, so the
    // page is a real destination Back can leave.
    val inAppUrl = if (linkPolicy != null) {
        linkPolicy.inAppRequest.collectAsState().value
    } else {
        null
    }
    LaunchedEffect(inAppUrl) {
        val url = inAppUrl ?: return@LaunchedEffect
        onOpenInBrowser(url)
        linkPolicy?.consumeInAppRequest()
    }

    // Diagnostics overlay: off by default, mounted only while the persisted
    // switch is on, and every number comes from a real frame loop.
    PerfOverlayHostV2(
        enabled = diagnosticsState?.perfOverlayEnabled == true,
        modifier = Modifier.fillMaxSize(),
    )
}
