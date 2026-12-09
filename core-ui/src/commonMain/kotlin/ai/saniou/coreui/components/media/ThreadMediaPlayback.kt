package ai.saniou.coreui.components.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/**
 * One video/audio element request handed to the platform renderer.
 *
 * [kind] is always [MediaKind.Video] or [MediaKind.Audio]; the renderer must
 * not be asked for an image (the image viewer owns those).
 */
@Immutable
data class MediaPlaybackRequest(
    val url: String,
    val kind: MediaKind,
    val posterUrl: String? = null,
    val title: String? = null,
)

/**
 * Narrow platform port for inline playback.
 *
 * core-ui has no media engine: the real element is supplied by the host (desktop
 * renders a `<video>`/`<audio>` element inside the existing JCEF web view). A
 * host that cannot render simply does not provide this port, and
 * [ThreadMediaSlot] shows an explicit "open externally" action instead of a
 * player that would never play.
 *
 * [Playback] is only composed **after** the reader asks to play, so a post with a
 * video and no interaction never creates a web view.
 */
interface ThreadMediaPlayback {

    /** `false` when this host cannot play [kind] at all; the slot then stays external-only. */
    fun supports(kind: MediaKind): Boolean

    /**
     * Renders the element. [onError] must be called with a human-readable message
     * when the URL or codec fails; the slot then replaces the element with an
     * error state plus the external-open action — never an empty black box.
     */
    @Composable
    fun Playback(
        request: MediaPlaybackRequest,
        onError: (String) -> Unit,
        modifier: Modifier,
    )
}

/** Null on hosts without an inline player; the slot degrades to external open. */
val LocalThreadMediaPlayback = staticCompositionLocalOf<ThreadMediaPlayback?> { null }
