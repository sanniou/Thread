package ai.saniou.thread.feature.media

import ai.saniou.coreui.platform.MediaFileService
import ai.saniou.coreui.components.media.ThreadMediaPlayback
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
actual fun rememberPlatformMediaPlayback(): ThreadMediaPlayback? = null

@Composable
actual fun rememberPlatformMediaFileService(
    networkPolicy: NetworkPolicyProvider?,
): MediaFileService? = null
