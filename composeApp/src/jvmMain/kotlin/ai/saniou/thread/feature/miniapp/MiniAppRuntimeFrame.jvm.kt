package ai.saniou.thread.feature.miniapp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.multiplatform.webview.web.WebView
import com.multiplatform.webview.web.rememberWebViewNavigator
import com.multiplatform.webview.web.rememberWebViewState

/**
 * 桌面端有 CEF WebView（过盾与媒体播放已经在用它），所以运行时页面可以真的渲染。
 *
 * 隔离由站点保证：`discourse-mini-app` 把应用装在 `/mini-app-api/.../runtime` 的
 * sandbox 子 frame 里，宿主只是打开 `/apps/<id>?embed_mode=true`。应用自己启动失败时
 * 站方页面会显示「浏览器无法安全运行此应用」；这里只把"加载失败"如实报上去，
 * 不能假装它在运行。
 */
actual fun miniAppRuntimeAvailable(): Boolean = true

@Composable
actual fun MiniAppRuntimeFrame(
    url: String,
    modifier: Modifier,
    onLoadFailed: (String) -> Unit,
) {
    val state = rememberWebViewState(url)
    val navigator = rememberWebViewNavigator()
    val latestOnLoadFailed = rememberUpdatedState(onLoadFailed)
    var reported by remember(url) { mutableStateOf(false) }

    DisposableEffect(state) {
        state.webSettings.apply {
            isJavaScriptEnabled = true
            supportZoom = false
            androidWebSettings.apply { safeBrowsingEnabled = true }
        }
        onDispose { }
    }

    // The library exposes load failures as a list of errors on the state, not as a
    // field of `LoadingState.Finished`; a non-empty list is the only honest signal
    // that the page did not render.
    LaunchedEffect(state.errorsForCurrentRequest) {
        if (reported) return@LaunchedEffect
        val failure = state.errorsForCurrentRequest.firstOrNull() ?: return@LaunchedEffect
        reported = true
        latestOnLoadFailed.value(
            failure.description.takeIf { it.isNotBlank() } ?: "运行时页面加载失败",
        )
    }

    WebView(state = state, navigator = navigator, modifier = modifier)
}
