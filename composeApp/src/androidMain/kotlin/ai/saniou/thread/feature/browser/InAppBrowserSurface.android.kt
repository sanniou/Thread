package ai.saniou.thread.feature.browser

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Android has no in-app browser yet.
 *
 * `compose-webview` is on the classpath but no browser surface has been built or
 * verified on this target, so the page renders its "open in system browser"
 * state instead of an empty WebView. The same pattern as `PlatformMedia`.
 */
@Composable
actual fun rememberInAppBrowserSupported(): Boolean = false

@Composable
actual fun InAppBrowserSurface(
    url: String,
    modifier: Modifier,
    onOpenExternal: (String) -> Unit,
) {
    // Unreachable while rememberInAppBrowserSupported() is false; the page checks
    // that first and shows the external action. Reporting the URL keeps the
    // contract honest if a future Android surface flips the flag.
    onOpenExternal(url)
}
