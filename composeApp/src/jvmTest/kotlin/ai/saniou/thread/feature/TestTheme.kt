package ai.saniou.thread.feature

import ai.saniou.coreui.components.theme.LocalThreadWindowGeometry
import ai.saniou.coreui.components.theme.ThreadThemeMode
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.coreui.components.theme.ThreadWindowGeometry
import ai.saniou.coreui.components.theme.classifyThreadWindow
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
    mode: ThreadThemeMode = ThreadThemeMode.Paper,
    content: @Composable () -> Unit,
) {
    val window: ThreadWindowGeometry = classifyThreadWindow(width, height)
    CompositionLocalProvider(LocalThreadWindowGeometry provides window) {
        ThreadTheme(mode = mode, reducedMotion = true) {
            Box(Modifier.size(width, height)) { content() }
        }
    }
}
