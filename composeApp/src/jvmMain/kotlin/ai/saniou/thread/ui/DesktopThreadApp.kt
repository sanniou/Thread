package ai.saniou.thread.ui

import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.DesktopAttachmentPicker
import ai.saniou.thread.createAppDi
import ai.saniou.thread.platform.DesktopShareService
import ai.saniou.thread.ui.app.ThreadApp
import ai.saniou.thread.ui.shell.ThreadWindowActions
import ai.saniou.thread.feature.app.shareLink
import ai.saniou.thread.feature.desktop.runExitStorageCleanup
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Frame
import kotlin.math.roundToInt

/**
 * Desktop host: the undecorated window frame plus the three window buttons.
 *
 * Everything inside the frame is [ThreadApp]; this file owns only what is genuinely
 * desktop (AWT drag/resize, minimize/maximize/close) and nothing about the product.
 */
fun runThreadAppWindow(args: Array<String>) = application {
    val di = remember { createAppDi() }
    val shareService = remember { DesktopShareService() }
    val attachmentPicker = remember { DesktopAttachmentPicker() }
    val windowState = rememberWindowState(width = 1440.dp, height = 900.dp)

    Window(
        onCloseRequest = {
            // Clear-on-exit may still block on the delete, so it runs before teardown.
            runExitStorageCleanup(di)
            exitApplication()
        },
        title = "Thread",
        state = windowState,
        undecorated = true,
        resizable = true,
    ) {
        ThreadApp(
            di = di,
            attachmentPicker = attachmentPicker,
            onShare = { title, link -> shareService.shareLink(title, link) },
            titleBarModifier = Modifier.threadWindowDrag(window),
            windowActions = ThreadWindowActions(
                close = {
                    runExitStorageCleanup(di)
                    exitApplication()
                },
                minimize = { window.minimize() },
                maximize = { window.toggleMaximized() },
            ),
            windowControls = {
                val colors = ThreadTheme.colors
                val typography = ThreadTheme.typography
                ThreadIconButton(
                    contentDescription = "最小化窗口",
                    onClick = { window.minimize() },
                    variant = ThreadIconButtonVariant.Plain,
                    size = ThreadIconButtonSize.Small,
                ) {
                    BasicText("—", style = typography.bodyStrong.copy(color = colors.inkSecondary))
                }
                ThreadIconButton(
                    contentDescription = "最大化或还原窗口",
                    onClick = { window.toggleMaximized() },
                    variant = ThreadIconButtonVariant.Plain,
                    size = ThreadIconButtonSize.Small,
                ) {
                    BasicText("□", style = typography.bodyStrong.copy(color = colors.inkSecondary))
                }
                ThreadIconButton(
                    contentDescription = "关闭窗口",
                    onClick = {
                        runExitStorageCleanup(di)
                        exitApplication()
                    },
                    variant = ThreadIconButtonVariant.Plain,
                    size = ThreadIconButtonSize.Small,
                ) {
                    BasicText("×", style = typography.bodyStrong.copy(color = colors.inkSecondary))
                }
            },
        )
    }
}

/**
 * Drag handler for the undecorated window.
 *
 * Applied to the title bar only, so dragging a row in the workspace never moves the
 * window. The delta is applied to the frame's live location, which keeps the pointer
 * anchored while the window follows it.
 */
internal fun Modifier.threadWindowDrag(window: java.awt.Window): Modifier = pointerInput(window) {
    detectDragGestures { change, dragAmount ->
        change.consume()
        val origin = window.location
        window.setLocation(
            origin.x + dragAmount.x.roundToInt(),
            origin.y + dragAmount.y.roundToInt(),
        )
    }
}.pointerInput(window) {
    detectTapGestures(
        onDoubleTap = {
            (window as? Frame)?.let { frame -> frame.toggleMaximized() }
        },
    )
}

/** Minimizes through the frame's own extended state; `Frame` has no iconified getter. */
private fun Frame.minimize() {
    extendedState = extendedState or Frame.ICONIFIED
}

/** Toggles MAXIMIZED_BOTH on the live frame; Compose's WindowState does not track it. */
private fun Frame.toggleMaximized() {
    extendedState = if (extendedState and Frame.MAXIMIZED_BOTH != 0) {
        extendedState and Frame.MAXIMIZED_BOTH.inv()
    } else {
        extendedState or Frame.MAXIMIZED_BOTH
    }
}
