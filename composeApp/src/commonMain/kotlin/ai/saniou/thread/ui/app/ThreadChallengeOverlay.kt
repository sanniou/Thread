package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.challenge.ChallengeWebView
import ai.saniou.thread.feature.challenge.UiChallengeHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

const val ThreadChallengeOverlayTag: String = "thread-challenge-overlay"

/**
 * Cloudflare verification surface for the shell.
 *
 * The network layer's [ai.saniou.thread.network.CloudflareProtectionPlugin] suspends the
 * failing request until a `ChallengeHandler` answers. If no surface collects the request,
 * that suspension never ends and every later read on the source queues behind it — the
 * legacy shell was the only collector, so switching the default UI to the new one turned a
 * recoverable 403 into a dead app.
 *
 * Rendered as an app-level overlay rather than a route: a challenge can arrive while any
 * page is open, and dismissing it must answer the suspended request, not navigate away.
 * [verification] is a slot so tests can render the surface and its answers without starting
 * a real WebView; production always keeps the default.
 */
@Composable
fun ThreadChallengeOverlay(
    challenge: UiChallengeHandler.ChallengeRequest?,
    onDismiss: () -> Unit,
    onSuccess: (String) -> Unit,
    modifier: Modifier = Modifier,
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
            modifier = modifier.fillMaxSize().testTag(ThreadChallengeOverlayTag),
            level = ThreadSurfaceLevel.Raised,
            shapeRadius = 0.dp,
            showHairline = false,
            contentPadding = 0.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = ThreadTheme.spacing.s4,
                        vertical = ThreadTheme.spacing.s2,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
            ) {
                BasicText(
                    // Naming the site matters: the same window can be verifying a
                    // different source than the page the user was reading.
                    text = "需要在 ${challenge.sourceId} 完成人机验证",
                    style = ThreadTheme.typography.bodyStrong.copy(
                        color = ThreadTheme.colors.ink,
                    ),
                    modifier = Modifier.weight(1f),
                )
                ThreadIconButton(
                    contentDescription = "关闭验证",
                    onClick = onDismiss,
                    variant = ThreadIconButtonVariant.Plain,
                    size = ThreadIconButtonSize.Medium,
                ) {
                    ThreadIcon(
                        name = ThreadIconName.Close,
                        tint = ThreadTheme.colors.inkSecondary,
                    )
                }
            }
            BasicText(
                text = "验证通过后会自动继续刚才的请求。",
                style = ThreadTheme.typography.meta.copy(
                    color = ThreadTheme.colors.inkSecondary,
                ),
                modifier = Modifier.padding(
                    start = ThreadTheme.spacing.s4,
                    end = ThreadTheme.spacing.s4,
                    bottom = ThreadTheme.spacing.s8,
                ),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                verification(challenge.url, onSuccess)
            }
        }
    }
}
