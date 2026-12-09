package ai.saniou.thread

import ai.saniou.thread.ui.app.ThreadApp
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    ComposeViewport(document.body!!) {
        ThreadApp(di = createAppDi())
    }
}
