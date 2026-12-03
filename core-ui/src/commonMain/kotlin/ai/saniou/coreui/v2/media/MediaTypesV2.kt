package ai.saniou.coreui.v2.media

import androidx.compose.runtime.Immutable

/**
 * What a URL actually is. `Other` is the honest answer for a link that carries no
 * media extension and no MIME type; callers must not guess a player for it.
 */
enum class MediaKindV2 { Image, Video, Audio, Other }

/**
 * One media URL resolved from a body or an attachment list.
 *
 * [posterUrl] is the `<video poster>`/thumbnail when one exists, [label] is the
 * Markdown alt text or the `<video title>` so an audio player can show a name
 * instead of a bare URL.
 */
@Immutable
data class MediaRefV2(
    val url: String,
    val kind: MediaKindV2,
    val posterUrl: String? = null,
    val label: String? = null,
)

/**
 * Extension/MIME classification shared by the reading surface and the composer
 * preview. Pure and dependency-free so every connector mapping can call it.
 *
 * Precedence: explicit MIME type (an attachment knows what it uploaded) →
 * `extensionHint` (a domain row that stored the extension separately) → the URL
 * path. A URL with no usable extension is [MediaKindV2.Other]; the UI then treats
 * it as a plain link instead of inventing a player.
 */
object MediaTypeDetectorV2 {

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
    ): MediaKindV2 {
        kindFromMime(mimeType)?.let { return it }
        kindFromExtension(extensionHint)?.let { return it }
        return kindFromExtension(extensionOf(url)) ?: MediaKindV2.Other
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
    fun kindFromMime(mimeType: String?): MediaKindV2? {
        val value = mimeType?.substringBefore(';')?.trim()?.lowercase()
        if (value.isNullOrEmpty()) return null
        return when {
            value.startsWith("image/") -> MediaKindV2.Image
            value.startsWith("video/") -> MediaKindV2.Video
            value.startsWith("audio/") -> MediaKindV2.Audio
            else -> null
        }
    }

    /** Extension without the dot; unknown values return null instead of `Other`. */
    fun kindFromExtension(extension: String?): MediaKindV2? {
        val value = extension?.trim()?.removePrefix(".")?.lowercase()
        if (value.isNullOrEmpty()) return null
        return when (value) {
            in imageExtensions -> MediaKindV2.Image
            in videoExtensions -> MediaKindV2.Video
            in audioExtensions -> MediaKindV2.Audio
            else -> null
        }
    }

    /** Default file extension for a kind, used when a save target has none. */
    fun defaultExtension(kind: MediaKindV2): String = when (kind) {
        MediaKindV2.Image -> "jpg"
        MediaKindV2.Video -> "mp4"
        MediaKindV2.Audio -> "mp3"
        MediaKindV2.Other -> "bin"
    }
}
