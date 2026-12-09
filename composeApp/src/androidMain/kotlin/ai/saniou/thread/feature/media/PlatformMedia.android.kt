package ai.saniou.thread.feature.media

import ai.saniou.coreui.platform.MediaFileService
import ai.saniou.coreui.v2.media.ThreadMediaPlaybackV2
import ai.saniou.thread.network.NetworkPolicyProvider
import androidx.compose.runtime.Composable

/**
 * Android has no wired inline player yet.
 *
 * `compose-webview` is on the classpath, but an Android `<video>` inside a WebView
 * has not been built or verified here, so this target deliberately returns null:
 * `ThreadMediaSlotV2` then shows "open externally" and never a fake player. The
 * same applies to saving: MediaStore is not wired, so the viewer hides save/copy.
 */
@Composable
actual fun rememberPlatformMediaPlayback(): ThreadMediaPlaybackV2? = null

@Composable
actual fun rememberPlatformMediaFileService(
    networkPolicy: NetworkPolicyProvider?,
): MediaFileService? = null
