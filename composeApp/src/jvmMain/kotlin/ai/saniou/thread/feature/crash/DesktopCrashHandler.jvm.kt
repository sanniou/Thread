package ai.saniou.thread.feature.crash

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import java.awt.Window

/**
 * Desktop capture point for failures that escape the composition.
 *
 * `Window` (through `SwingWindow`) reads [LocalWindowExceptionHandlerFactory] and
 * hands the resulting handler to the scene. When Compose's frame or an effect
 * throws, that handler is invoked instead of the throwable reaching the default
 * "print and close the window" behaviour — so this is a real boundary, not a
 * try/catch pretending to be one.
 *
 * The handler does exactly two things: record the throwable in [holder], and let
 * the composition continue. The boundary then renders the fallback on the next
 * frame, which is what makes 重试 meaningful.
 *
 * Nothing is logged to disk or sent anywhere: Thread has no crash-upload endpoint,
 * and a "report sent" message would be a lie.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DesktopCrashHandler(
    holder: CrashStateHolder,
    content: @Composable () -> Unit,
) {
    val factory = object : WindowExceptionHandlerFactory {
        override fun exceptionHandler(window: Window): WindowExceptionHandler =
            WindowExceptionHandler { throwable -> holder.report(throwable) }
    }
    CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides factory) {
        content()
    }
}
