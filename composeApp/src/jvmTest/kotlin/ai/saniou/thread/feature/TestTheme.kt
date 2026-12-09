package ai.saniou.thread.feature

import ai.saniou.coreui.v2.theme.LocalThreadWindowGeometry
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.coreui.v2.theme.ThreadWindowGeometryV2
import ai.saniou.coreui.v2.theme.classifyThreadWindowV2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Test host: classifies the window above the theme (like the real shell) and
 * disables motion so skeleton shimmer and spinners do not schedule frames.
 */
@Composable
fun TestTheme(
    width: Dp = 1280.dp,
    height: Dp = 800.dp,
    mode: ThreadThemeModeV2 = ThreadThemeModeV2.Paper,
    content: @Composable () -> Unit,
) {
    val window: ThreadWindowGeometryV2 = classifyThreadWindowV2(width, height)
    CompositionLocalProvider(LocalThreadWindowGeometry provides window) {
        ThreadThemeV2(mode = mode, reducedMotion = true) {
            Box(Modifier.size(width, height)) { content() }
        }
    }
}
