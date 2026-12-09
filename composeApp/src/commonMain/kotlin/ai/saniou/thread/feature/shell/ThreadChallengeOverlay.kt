package ai.saniou.thread.feature.shell

import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonEmphasisV2
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSurface
import ai.saniou.coreui.v2.theme.ThreadElevationLevelV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.feature.challenge.ChallengeWebView
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Cloudflare verification surface for Thread 2.0.
 *
 * The network layer's [ai.saniou.thread.network.CloudflareProtectionPlugin] suspends the
 * failing request until a `ChallengeHandler` answers. If no surface collects the request,
 * that suspension never ends and every later read on the source hangs behind it — the
 * legacy shell was the only collector, so switching the default UI to the new one turned a
 * recoverable 403 into a dead app.
 *
 * Rendered as an app-level overlay rather than a route: a challenge can arrive while any
 * page is open, and dismissing it must answer the suspended request, not navigate away.
 */
@Composable
fun ThreadChallengeOverlay(
    challenge: UiChallengeHandler.ChallengeRequest?,
    onDismiss: () -> Unit,
    onSuccess: (String) -> Unit,
    /**
     * The verification page itself. A platform WebView is a real window resource, so the
     * slot lets tests render the surface and its answers without starting one; production
     * always keeps the default.
     */
    verification: @Composable (url: String, onVerified: (String) -> Unit) -> Unit = { url, verified ->
        ChallengeWebView(
            url = url,
            modifier = Modifier.fillMaxSize(),
            onChallengeSuccess = verified,
        )
    },
) {
    if (challenge == null) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        ThreadSurface(
            modifier = Modifier.fillMaxSize(),
            color = ThreadThemeV2.colors.canvas,
            elevation = ThreadElevationLevelV2.E2,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ThreadThemeV2.spacing.s4, vertical = ThreadThemeV2.spacing.s2),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s3),
                ) {
                    Text(
                        // Naming the site matters: the same window can be verifying a
                        // different source than the page the user was reading.
                        text = "需要在 ${challenge.sourceId} 完成人机验证",
                        style = ThreadThemeV2.typography.rowTitle,
                        color = ThreadThemeV2.colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    ThreadIconButton(
                        contentDescription = "关闭验证",
                        onClick = onDismiss,
                        emphasis = ThreadIconButtonEmphasisV2.Ghost,
                        size = ThreadIconButtonSizeV2.Regular,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Text(
                    text = "验证通过后会自动继续刚才的请求。",
                    style = ThreadThemeV2.typography.meta,
                    color = ThreadThemeV2.colors.inkSecondary,
                    modifier = Modifier.padding(
                        start = ThreadThemeV2.spacing.s4,
                        end = ThreadThemeV2.spacing.s4,
                        bottom = ThreadThemeV2.spacing.s3,
                    ),
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    verification(challenge.url, onSuccess)
                }
            }
        }
    }
}
