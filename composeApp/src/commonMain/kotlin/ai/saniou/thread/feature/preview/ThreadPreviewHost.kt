package ai.saniou.thread.feature.preview

import ai.saniou.coreui.components.theme.LocalThreadWindowGeometry
import ai.saniou.coreui.components.theme.ThreadThemeMode
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.coreui.components.theme.classifyThreadWindow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Deterministic preview/test host: geometry is installed above the theme (as the
 * real shell does) and motion is reduced so previews never animate.
 */
@Composable
fun ThreadPreviewHost(
    width: Dp = 1280.dp,
    height: Dp = 800.dp,
    mode: ThreadThemeMode = ThreadThemeMode.Paper,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalThreadWindowGeometry provides classifyThreadWindow(width, height),
    ) {
        ThreadTheme(mode = mode, reducedMotion = true) {
            Box(
                modifier = Modifier
                    .size(width, height)
                    .background(ThreadTheme.colors.canvas),
            ) {
                content()
            }
        }
    }
}
