package ai.saniou.thread.v2.media

import ai.saniou.coreui.platform.MediaFileService
import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.coreui.v2.media.MediaPlaybackRequestV2
import ai.saniou.coreui.v2.media.ThreadMediaPlaybackV2
import ai.saniou.thread.network.NetworkPolicyProvider
import ai.saniou.thread.platform.DesktopUserDataFileService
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
import com.multiplatform.webview.web.rememberWebViewStateWithHTMLData
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext

@Composable
actual fun rememberPlatformMediaPlaybackV2(): ThreadMediaPlaybackV2? =
    remember { JvmWebViewMediaPlayback() }

@Composable
actual fun rememberPlatformMediaFileServiceV2(
    networkPolicy: NetworkPolicyProvider?,
): MediaFileService? = remember(networkPolicy) {
    DesktopMediaFileService(
        networkPolicy = networkPolicy,
        files = DesktopUserDataFileService(),
    )
}

/**
 * Desktop video/audio element inside the app's existing CEF web view.
 *
 * Why the web view: this project already ships `compose-webview` (JCEF/KCEF) for
 * the Cloudflare challenge, so a native `<video controls>`/`<audio controls>` is
 * real playback with zero new dependencies. Chromium's codec set is what it is:
 * when the media fails (commonly H.264/AAC in a stock CEF build, or an HLS
 * manifest) the element's own `error` event is forwarded to the slot, which then
 * shows the failure and the external-open action. Playback is never claimed for a
 * URL that did not actually load.
 *
 * The element is only composed after the reader pressed play — see
 * `ThreadMediaSlotV2` — and an image-only post never reaches this composable.
 */
private class JvmWebViewMediaPlayback : ThreadMediaPlaybackV2 {

    override fun supports(kind: MediaKindV2): Boolean =
        kind == MediaKindV2.Video || kind == MediaKindV2.Audio

    @Composable
    override fun Playback(
        request: MediaPlaybackRequestV2,
        onError: (String) -> Unit,
        modifier: Modifier,
    ) {
        val html = remember(request.url, request.kind, request.posterUrl) {
            MediaElementHtmlV2.build(request)
        }
        val state = rememberWebViewStateWithHTMLData(data = html)
        val navigator = rememberWebViewNavigator()
        val latestOnError = rememberUpdatedState(onError)
        var reported by remember(request.url) { mutableStateOf<String?>(null) }

        DisposableEffect(state) {
            state.webSettings.apply {
                isJavaScriptEnabled = true
                supportZoom = false
            }
            onDispose { }
        }

        WebView(
            state = state,
            modifier = modifier,
            navigator = navigator,
        )

        // The page owns the element; poll its error flag instead of pretending the
        // host can inspect Chromium's media pipeline directly.
        LaunchedEffect(state, navigator, request.url) {
            while (currentCoroutineContext().isActive) {
                delay(ErrorPollMillis)
                navigator.evaluateJavaScript(ErrorProbe) { raw ->
                    val message = decodeJsString(raw)
                    if (message.isNotEmpty() && reported != message) {
                        reported = message
                        latestOnError.value(message)
                    }
                }
            }
        }
    }

    private companion object {
        const val ErrorPollMillis = 500L
        const val ErrorProbe = "window.__threadMediaError || ''"
    }
}

/** JCEF returns JS strings JSON-quoted; unwrap the quotes the probe adds. */
internal fun decodeJsString(raw: String?): String {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty() || value == "null" || value == "\"\"") return ""
    return value
        .removeSurrounding("\"")
        .replace("\\\"", "\"")
        .replace("\\n", "\n")
        .replace("\\\\", "\\")
        .trim()
}
