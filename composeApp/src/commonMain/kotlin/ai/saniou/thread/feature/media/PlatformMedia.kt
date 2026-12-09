package ai.saniou.thread.feature.media

import ai.saniou.coreui.platform.MediaFileService
import ai.saniou.coreui.components.media.ThreadMediaPlayback
import ai.saniou.thread.network.NetworkPolicyProvider
import androidx.compose.runtime.Composable

/**
 * Inline video/audio renderer for the current target.
 *
 * Desktop returns the real JCEF-backed element. Android and iOS have no wired
 * backend yet and return null on purpose: the media slot then shows its explicit
 * "open externally" action instead of an element that could never play. Returning
 * a fake player here would be the one thing this port exists to prevent.
 */
@Composable
expect fun rememberPlatformMediaPlayback(): ThreadMediaPlayback?

/**
 * Platform save/copy for the image viewer.
 *
 * [networkPolicy] is the live DoH/proxy policy so a save uses the same transport
 * the page used. Targets without a save path return null and the viewer hides the
 * save/copy actions.
 */
@Composable
expect fun rememberPlatformMediaFileService(
    networkPolicy: NetworkPolicyProvider?,
): MediaFileService?
