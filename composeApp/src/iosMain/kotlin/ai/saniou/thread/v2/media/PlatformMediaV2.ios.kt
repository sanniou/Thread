package ai.saniou.thread.v2.media

import ai.saniou.coreui.platform.MediaFileService
import ai.saniou.coreui.v2.media.ThreadMediaPlaybackV2
import ai.saniou.thread.network.NetworkPolicyProvider
import androidx.compose.runtime.Composable

/**
 * iOS has no wired inline player or photo-library save yet.
 *
 * Returning null is the honest answer: the media slot falls back to its explicit
 * "open externally" action and the viewer hides save/copy instead of offering a
 * control that does nothing.
 */
@Composable
actual fun rememberPlatformMediaPlaybackV2(): ThreadMediaPlaybackV2? = null

@Composable
actual fun rememberPlatformMediaFileServiceV2(
    networkPolicy: NetworkPolicyProvider?,
): MediaFileService? = null
