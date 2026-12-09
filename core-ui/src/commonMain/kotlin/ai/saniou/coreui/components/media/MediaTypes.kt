package ai.saniou.coreui.components.media

import androidx.compose.runtime.Immutable

/**
 * What a URL actually is. `Other` is the honest answer for a link that carries no
 * media extension and no MIME type; callers must not guess a player for it.
 */
enum class MediaKind { Image, Video, Audio, Other }

/**
 * One media URL resolved from a body or an attachment list.
 *
 * [posterUrl] is the `<video poster>`/thumbnail when one exists, [label] is the
 * Markdown alt text or the `<video title>` so an audio player can show a name
 * instead of a bare URL.
 */
@Immutable
data class MediaRef(
    val url: String,
    val kind: MediaKind,
    val posterUrl: String? = null,
    val label: String? = null,
)

/**
 * Extension/MIME classification shared by the reading surface and the composer
 * preview. Pure and dependency-free so every connector mapping can call it.
 *
 * Precedence: explicit MIME type (an attachment knows what it uploaded) →
 * `extensionHint` (a domain row that stored the extension separately) → the URL
 * path. A URL with no usable extension is [MediaKind.Other]; the UI then treats
 * it as a plain link instead of inventing a player.
 */
object MediaTypeDetector {

    val imageExtensions: Set<String> = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "avif", "heic", "heif", "svg", "jxl",
    )

    val videoExtensions: Set<String> = setOf(
        "mp4", "m4v", "webm", "ogv", "mov", "mkv", "avi", "flv", "m3u8", "mpd",
    )

    val audioExtensions: Set<String> = setOf(
        "mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "weba", "amr", "wma",
    )

    fun detect(
        url: String?,
        mimeType: String? = null,
        extensionHint: String? = null,
    ): MediaKind {
        kindFromMime(mimeType)?.let { return it }
        kindFromExtension(extensionHint)?.let { return it }
        return kindFromExtension(extensionOf(url)) ?: MediaKind.Other
    }

    /**
     * Lowercased extension of the URL path with query and fragment removed.
     * Returns null when the last segment has no `[a-z0-9]` extension of 1..5 chars,
     * which is what keeps `https://host/t/123` from looking like media.
     */
    fun extensionOf(url: String?): String? {
        val path = url?.trim()
            ?.substringBefore('#')
            ?.substringBefore('?')
            ?.substringBefore(';')
            .orEmpty()
        if (path.isEmpty()) return null
        val segment = path.substringAfterLast('/')
        if ('.' !in segment) return null
        val extension = segment.substringAfterLast('.').lowercase()
        if (extension.isEmpty() || extension.length > 5) return null
        if (extension.any { it !in 'a'..'z' && it !in '0'..'9' }) return null
        return extension
    }

    /** `.m3u8`/`.mpd` streams need an HLS/DASH player; a plain `<video>` cannot play them. */
    fun isStreamingManifest(url: String?): Boolean {
        val extension = extensionOf(url) ?: return false
        return extension == "m3u8" || extension == "mpd"
    }

    /** `image/...`, `video/mp4; codecs=...`, `audio/mpeg`; null when absent/unknown. */
    fun kindFromMime(mimeType: String?): MediaKind? {
        val value = mimeType?.substringBefore(';')?.trim()?.lowercase()
        if (value.isNullOrEmpty()) return null
        return when {
            value.startsWith("image/") -> MediaKind.Image
            value.startsWith("video/") -> MediaKind.Video
            value.startsWith("audio/") -> MediaKind.Audio
            else -> null
        }
    }

    /** Extension without the dot; unknown values return null instead of `Other`. */
    fun kindFromExtension(extension: String?): MediaKind? {
        val value = extension?.trim()?.removePrefix(".")?.lowercase()
        if (value.isNullOrEmpty()) return null
        return when (value) {
            in imageExtensions -> MediaKind.Image
            in videoExtensions -> MediaKind.Video
            in audioExtensions -> MediaKind.Audio
            else -> null
        }
    }

    /** Default file extension for a kind, used when a save target has none. */
    fun defaultExtension(kind: MediaKind): String = when (kind) {
        MediaKind.Image -> "jpg"
        MediaKind.Video -> "mp4"
        MediaKind.Audio -> "mp3"
        MediaKind.Other -> "bin"
    }
}
