package ai.saniou.thread.feature.app

import ai.saniou.thread.feature.settings.LocalWindowTranslucency
import ai.saniou.thread.feature.settings.windowOpacityAlpha
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag

/**
 * Applies 外观 -> 窗口不透明度 to the real host window and to the content layer.
 *
 * The port owns the platform part: [ai.saniou.thread.feature.settings.WindowTranslucency.apply]
 * sets the AWT window opacity and reads it back, so a platform that silently
 * refuses is detected instead of pretending. When it refuses (or no window exists),
 * the content is blended toward the opaque window background by the same opacity —
 * a visible, reversible fallback rather than a dead slider.
 *
 * A host without a port (previews, tests, mobile) paints exactly as before.
 */
@Composable
fun WindowOpacityHost(
    opacity: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val port = LocalWindowTranslucency.current
    val clamped = opacity.coerceIn(0.7f, 1f)
    LaunchedEffect(port, clamped) {
        port?.apply(clamped)
    }
    val alpha = if (port == null) 1f else windowOpacityAlpha(clamped, port.supported)
    // No layer at 1.0: the stock app must not pay for an offscreen graphics layer.
    val opacityModifier = if (alpha < 1f) Modifier.alpha(alpha) else Modifier
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(opacityModifier)
            .testTag("app-window-opacity-$alpha"),
    ) {
        content()
    }
}
