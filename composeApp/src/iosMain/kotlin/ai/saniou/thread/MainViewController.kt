package ai.saniou.thread

import ai.saniou.thread.v2.app.ThreadV2App
import androidx.compose.ui.window.ComposeUIViewController

fun MainViewController() = ComposeUIViewController {
    // Thread 2.0 is the only UI; the v1 shell was deleted.
    ThreadV2App(di = createAppDi())
}
