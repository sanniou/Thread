package ai.saniou.thread.v2.crash

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key

/**
 * Renders [content] unless a render failure is being shown.
 *
 * There is deliberately **no** `try/catch` around [content]. Compose does not
 * support catching a composition exception at a subtree boundary — the composer's
 * group state is already inconsistent when the throw unwinds. The real capture
 * point on desktop is `WindowExceptionHandler` (see `DesktopCrashHandlerV2`),
 * which the platform invokes for an exception escaping the composition; it
 * reports into [CrashStateHolderV2] and this boundary renders the fallback on the
 * following frame.
 *
 * 重试 clears the report and re-keys the subtree by
 * [CrashStateV2.caughtCount], so the content composes a genuinely fresh instance
 * rather than repainting the state that failed.
 */
@Composable
fun CrashBoundaryV2(
    holder: CrashStateHolderV2,
    content: @Composable () -> Unit,
) {
    val state by holder.state.collectAsState()
    if (state.fallbackVisible) {
        CrashFallbackV2(
            report = state.report,
            onRetry = holder::retry,
        )
        return
    }
    key(state.caughtCount) { content() }
}
