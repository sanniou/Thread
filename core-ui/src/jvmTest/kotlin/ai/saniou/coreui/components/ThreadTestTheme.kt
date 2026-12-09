package ai.saniou.coreui.components

import ai.saniou.coreui.components.theme.LocalThreadWindowGeometry
import ai.saniou.coreui.components.theme.ThreadDensity
import ai.saniou.coreui.components.theme.ThreadThemeMode
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.coreui.components.theme.ThreadWindowGeometry
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * Deterministic host for component Compose tests: window geometry is installed above the
 * theme (as the real shell must), reduced motion is on so skeletons/spinners do
 * not schedule frames, and type scale is 1.0.
 */
@Composable
fun ThreadTestTheme(
    mode: ThreadThemeMode = ThreadThemeMode.Paper,
    window: ThreadWindowGeometry = ThreadWindowGeometry.Default,
    density: ThreadDensity = ThreadDensity.Comfortable,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalThreadWindowGeometry provides window) {
        ThreadTheme(
            mode = mode,
            density = density,
            reducedMotion = true,
            content = content,
        )
    }
}
