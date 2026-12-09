package ai.saniou.thread.feature.browser

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Whether this target can show an http(s) page inside the app.
 *
 * Desktop returns true: `compose-webview` is a `jvmMain` dependency and the same
 * CEF surface already renders the media player and the challenge page. Android
 * and iOS return false on purpose — the library is on their classpath but no
 * in-app browser has been built or verified there, so the page shows its
 * "open in system browser" state instead of a blank rectangle.
 */
@Composable
expect fun rememberInAppBrowserSupported(): Boolean

/**
 * The actual page surface.
 *
 * [onOpenExternal] is called when the page must not be rendered here (unsupported
 * target, or a load error the surface cannot recover from); the caller decides
 * whether that means the OS handler or nothing at all.
 */
@Composable
expect fun InAppBrowserSurface(
    url: String,
    modifier: Modifier,
    onOpenExternal: (String) -> Unit,
)
