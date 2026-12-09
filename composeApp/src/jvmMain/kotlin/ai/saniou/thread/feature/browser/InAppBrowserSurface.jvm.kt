package ai.saniou.thread.feature.browser

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.InteropView
import com.multiplatform.webview.web.LoadingState
import com.multiplatform.webview.web.WebView
import com.multiplatform.webview.web.rememberWebViewNavigator
import com.multiplatform.webview.web.rememberWebViewState

/**
 * Desktop in-app browser: the real CEF view, no chrome of its own.
 *
 * The address bar, back/forward and "open in system browser" live in the common
 * page around this surface, so the platform actual only owns the web engine.
 * Nothing about downloads or history is exposed because `compose-webview` 2.0.3
 * has no download API on desktop — a download button here would be a no-op.
 */
@Composable
actual fun rememberInAppBrowserSupported(): Boolean = true

@Composable
actual fun InAppBrowserSurface(
    url: String,
    modifier: Modifier,
    onOpenExternal: (String) -> Unit,
) {
    val state = rememberWebViewState(url = url)
    val navigator = rememberWebViewNavigator()

    // A page that cannot load is reported upward instead of leaving a blank
    // rectangle: the page then offers "在浏览器中打开" for the exact URL. Reported
    // from an effect, never during composition — the callback writes page state.
    val errors = state.errorsForCurrentRequest
    var reportedFailure by remember(url) { mutableStateOf(false) }
    LaunchedEffect(errors, url) {
        if (errors.isEmpty() || reportedFailure) return@LaunchedEffect
        reportedFailure = true
        onOpenExternal(state.lastLoadedUrl ?: url)
    }

    WebView(
        state = state,
        modifier = modifier,
        navigator = navigator,
    )
}
