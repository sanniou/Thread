package ai.saniou.thread

import ai.saniou.thread.v2.app.ThreadV2App
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    ComposeViewport(document.body!!) {
        ThreadV2App(di = createAppDi())
    }
}
