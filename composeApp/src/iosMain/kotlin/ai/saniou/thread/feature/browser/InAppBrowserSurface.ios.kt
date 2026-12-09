package ai.saniou.thread.feature.browser

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * iOS has no in-app browser yet.
 *
 * `compose-webview` is on the classpath but no browser surface has been built or
 * verified on this target, so the page renders its "open in system browser" state
 * instead of an empty WKWebView. The same pattern as `PlatformMedia`.
 */
@Composable
actual fun rememberInAppBrowserSupported(): Boolean = false

@Composable
actual fun InAppBrowserSurface(
    url: String,
    modifier: Modifier,
    onOpenExternal: (String) -> Unit,
) {
    onOpenExternal(url)
}
