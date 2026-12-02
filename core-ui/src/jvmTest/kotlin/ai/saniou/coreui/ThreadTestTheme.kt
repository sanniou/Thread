package ai.saniou.coreui

import ai.saniou.coreui.theme.ThreadTheme
import androidx.compose.runtime.Composable

/**
 * Deterministic host for Compose UI tests: light scheme, production spacing/type,
 * reduced motion so the state-host refresh bar does not schedule frames.
 */
@Composable
fun ThreadTestTheme(content: @Composable () -> Unit) {
    ThreadTheme(
        darkTheme = false,
        reducedMotion = true,
        content = content,
    )
}
