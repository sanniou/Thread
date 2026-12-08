package ai.saniou.thread

import ai.saniou.thread.ui.app.ThreadApp
import androidx.compose.ui.window.ComposeUIViewController

fun MainViewController() = ComposeUIViewController {
    ThreadApp(di = createAppDi())
}
