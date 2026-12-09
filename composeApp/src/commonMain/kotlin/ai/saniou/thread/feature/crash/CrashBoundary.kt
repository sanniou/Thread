package ai.saniou.thread.feature.crash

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
 * point on desktop is `WindowExceptionHandler` (see `DesktopCrashHandler`),
 * which the platform invokes for an exception escaping the composition; it
 * reports into [CrashStateHolder] and this boundary renders the fallback on the
 * following frame.
 *
 * 重试 clears the report and re-keys the subtree by
 * [CrashState.caughtCount], so the content composes a genuinely fresh instance
 * rather than repainting the state that failed.
 */
@Composable
fun CrashBoundary(
    holder: CrashStateHolder,
    content: @Composable () -> Unit,
) {
    val state by holder.state.collectAsState()
    if (state.fallbackVisible) {
        CrashFallback(
            report = state.report,
            onRetry = holder::retry,
        )
        return
    }
    key(state.caughtCount) { content() }
}
