package ai.saniou.thread.feature.miniapp

import ai.saniou.thread.network.NetworkConstants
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
import platform.WebKit.WKWebView

/** WKWebView 能渲染站点自己的 sandbox 子 frame。 */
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
        state.webSettings.apply { isJavaScriptEnabled = true }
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

    WebView(
        state = state,
        navigator = navigator,
        modifier = modifier,
        onCreated = { webView: WKWebView ->
            webView.customUserAgent = NetworkConstants.USER_AGENT
            webView.configuration.defaultWebpagePreferences.allowsContentJavaScript = true
        },
        onDispose = { _: WKWebView -> },
    )
}
