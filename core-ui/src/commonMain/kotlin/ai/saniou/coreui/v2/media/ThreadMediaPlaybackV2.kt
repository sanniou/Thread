package ai.saniou.coreui.v2.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/**
 * One video/audio element request handed to the platform renderer.
 *
 * [kind] is always [MediaKindV2.Video] or [MediaKindV2.Audio]; the renderer must
 * not be asked for an image (the image viewer owns those).
 */
@Immutable
data class MediaPlaybackRequestV2(
    val url: String,
    val kind: MediaKindV2,
    val posterUrl: String? = null,
    val title: String? = null,
)

/**
 * Narrow platform port for inline playback.
 *
 * core-ui has no media engine: the real element is supplied by the host (desktop
 * renders a `<video>`/`<audio>` element inside the existing JCEF web view). A
 * host that cannot render simply does not provide this port, and
 * [ThreadMediaSlotV2] shows an explicit "open externally" action instead of a
 * player that would never play.
 *
 * [Playback] is only composed **after** the reader asks to play, so a post with a
 * video and no interaction never creates a web view.
 */
interface ThreadMediaPlaybackV2 {

    /** `false` when this host cannot play [kind] at all; the slot then stays external-only. */
    fun supports(kind: MediaKindV2): Boolean

    /**
     * Renders the element. [onError] must be called with a human-readable message
     * when the URL or codec fails; the slot then replaces the element with an
     * error state plus the external-open action — never an empty black box.
     */
    @Composable
    fun Playback(
        request: MediaPlaybackRequestV2,
        onError: (String) -> Unit,
        modifier: Modifier,
    )
}

/** Null on hosts without an inline player; the slot degrades to external open. */
val LocalThreadMediaPlaybackV2 = staticCompositionLocalOf<ThreadMediaPlaybackV2?> { null }
