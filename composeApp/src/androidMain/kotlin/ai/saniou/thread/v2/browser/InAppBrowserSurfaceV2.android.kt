package ai.saniou.thread.v2.browser

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Android has no in-app browser yet.
 *
 * `compose-webview` is on the classpath but no browser surface has been built or
 * verified on this target, so the page renders its "open in system browser"
 * state instead of an empty WebView. The same pattern as `PlatformMediaV2`.
 */
@Composable
actual fun rememberInAppBrowserSupportedV2(): Boolean = false

@Composable
actual fun InAppBrowserSurfaceV2(
    url: String,
    modifier: Modifier,
    onOpenExternal: (String) -> Unit,
) {
    // Unreachable while rememberInAppBrowserSupportedV2() is false; the page checks
    // that first and shows the external action. Reporting the URL keeps the
    // contract honest if a future Android surface flips the flag.
    onOpenExternal(url)
}
