package ai.saniou.coreui.v2

import ai.saniou.coreui.v2.theme.LocalThreadWindowGeometry
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.coreui.v2.theme.ThreadWindowGeometryV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * Deterministic host for v2 Compose tests: window geometry is installed above the
 * theme (as the real shell must), reduced motion is on so skeletons/spinners do
 * not schedule frames, and type scale is 1.0.
 */
@Composable
fun ThreadV2TestTheme(
    mode: ThreadThemeModeV2 = ThreadThemeModeV2.Paper,
    window: ThreadWindowGeometryV2 = ThreadWindowGeometryV2.Default,
    density: ThreadDensityV2 = ThreadDensityV2.Comfortable,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalThreadWindowGeometry provides window) {
        ThreadThemeV2(
            mode = mode,
            density = density,
            reducedMotion = true,
            content = content,
        )
    }
}
