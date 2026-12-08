package ai.saniou.thread.v3

import ai.saniou.thread.v3.kitchen.KitchenSinkV3
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/**
 * Desktop-only debug window for the v3 design system. It is reachable only through
 * `--ui=v3-kitchen`; the default entry keeps composing the v2 shell.
 */
fun runThreadV3KitchenWindow() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Thread 3.0 — Kitchen Sink",
        state = rememberWindowState(width = 1280.dp, height = 900.dp),
    ) {
        KitchenSinkV3()
    }
}
