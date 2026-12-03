package ai.saniou.thread.network.cdn

import io.ktor.http.Url

/**
 * Options for Cloudflare Image Resizing's path form:
 * `/cdn-cgi/image/<opt>,<opt>,.../<source path>`.
 *
 * This type is source-neutral: it contains no host. Use [cloudflareImageUrl] to attach it to a
 * zone base URL. Limits mirror Cloudflare's documented ranges (validated eagerly, so a bad option
 * fails at construction instead of producing a 4xx at runtime). Dimensions are numeric only;
 * Cloudflare's responsive `width=auto` form is intentionally out of scope.
 */
data class CloudflareImageOptions(
    val width: Int? = null,
    val height: Int? = null,
    val quality: Int? = null,
    val format: CloudflareImageFormat? = null,
    val fit: CloudflareImageFit? = null,
) {
    init {
        require(width == null || width in 1..MAX_DIMENSION) {
            "width must be in 1..$MAX_DIMENSION, was $width"
        }
        require(height == null || height in 1..MAX_DIMENSION) {
            "height must be in 1..$MAX_DIMENSION, was $height"
        }
        require(quality == null || quality in 1..MAX_QUALITY) {
            "quality must be in 1..$MAX_QUALITY, was $quality"
        }
        require(fit != CloudflareImageFit.Crop || (width != null && height != null)) {
            "fit=crop requires both width and height"
        }
    }

    internal val hasAnyOption: Boolean
        get() = width != null || height != null || quality != null || format != null || fit != null

    internal fun toPathSegment(): String = buildList {
        width?.let { add("width=$it") }
        height?.let { add("height=$it") }
        quality?.let { add("quality=$it") }
        format?.let { add("format=${it.wireValue}") }
        fit?.let { add("fit=${it.wireValue}") }
    }.joinToString(",")

    companion object {
        /** Cloudflare rejects dimensions above 10,000 px. */
        const val MAX_DIMENSION: Int = 10_000
        const val MAX_QUALITY: Int = 100
    }
}

enum class CloudflareImageFormat(val wireValue: String) {
    Auto("auto"),
    Avif("avif"),
    Webp("webp"),
    Json("json"),
}

enum class CloudflareImageFit(val wireValue: String) {
    ScaleDown("scale-down"),
    Contain("contain"),
    Cover("cover"),
    Crop("crop"),
    Pad("pad"),
}

/**
 * Builds a Cloudflare Image Resizing URL for [sourceUrl] on the zone identified by [baseUrl].
 *
 * - [baseUrl] must be an absolute `http(s)` URL of the zone (for example `https://cdn.example.test`);
 *   a non-root base path is preserved, no host is hardcoded.
 * - [sourceUrl] may be absolute (`https://cdn.example.test/uploads/a.png?v=2`) or a site-relative
 *   path (`/uploads/a.png?v=2`). Only its path and query survive; a foreign host is not copied.
 * - The path is percent-encoded per segment, already-encoded `%HH` sequences are preserved, and the
 *   source query string is appended unchanged so cache-busting parameters keep working.
 * - An empty option set, a non-http source, a blank source and an already-transformed
 *   `/cdn-cgi/image/...` source are rejected with [IllegalArgumentException].
 */
fun cloudflareImageUrl(
    baseUrl: String,
    sourceUrl: String,
    options: CloudflareImageOptions,
): String {
    require(options.hasAnyOption) { "At least one Cloudflare image option is required" }

    val base = parseBase(baseUrl)
    val source = parseSource(sourceUrl)
    require(!isCloudflareImageUrl(sourceUrl)) {
        "sourceUrl is already a Cloudflare image URL: $sourceUrl"
    }

    val basePath = base.encodedPath.trim('/')
    val optionsSegment = options.toPathSegment()
    val path = source.encodedPath.trimStart('/')

    val origin = buildString {
        append(base.protocolName).append("://").append(base.host)
        if (base.port != base.defaultPort) append(':').append(base.port)
        if (basePath.isNotEmpty()) append('/').append(basePath)
    }
    return buildString {
        append(origin).append("/cdn-cgi/image/").append(optionsSegment).append('/').append(path)
        source.query?.let { append('?').append(it) }
    }
}

/**
 * True when [url] already points at an image-resizing endpoint (`/cdn-cgi/image/<options>/<source>`).
 * Works for absolute and relative URLs; a bare `/cdn-cgi/image/` prefix without options is not
 * considered transformed.
 */
fun isCloudflareImageUrl(url: String): Boolean {
    val path = url.trim().substringBefore('?').substringBefore('#')
    return CLOUDFLARE_IMAGE_PATH.containsMatchIn(path)
}

private val CLOUDFLARE_IMAGE_PATH = Regex("""(?:^|/)cdn-cgi/image/[^/]+/""")
private val HEX_DIGITS = "0123456789ABCDEF".toCharArray()
private const val PATH_SEGMENT_EXTRA_CHARS = "-._~!$&'()*+;=:@"

private class ParsedBase(
    val protocolName: String,
    val host: String,
    val port: Int,
    val defaultPort: Int,
    val encodedPath: String,
)

private fun parseBase(baseUrl: String): ParsedBase {
    val trimmed = baseUrl.trim()
    // Ktor's Url is lenient and would read "host/path" as a path on localhost, so demand a scheme.
    require(
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true),
    ) {
        "baseUrl must be an absolute http(s) URL: $baseUrl"
    }
    require(hasAuthority(trimmed)) { "baseUrl must have a host: $baseUrl" }
    val url = runCatching { Url(trimmed) }.getOrNull()
        ?: throw IllegalArgumentException("baseUrl is not a valid URL: $baseUrl")
    require(url.protocol.name == "http" || url.protocol.name == "https") {
        "baseUrl must be http(s): $baseUrl"
    }
    return ParsedBase(
        protocolName = url.protocol.name,
        host = url.host,
        port = url.port,
        defaultPort = url.protocol.defaultPort,
        encodedPath = url.encodedPath,
    )
}

private class ParsedSource(val encodedPath: String, val query: String?) {
    fun requirePath(sourceUrl: String) {
        require(encodedPath.trim('/').isNotEmpty()) {
            "sourceUrl must include a file path: $sourceUrl"
        }
    }
}

private fun parseSource(sourceUrl: String): ParsedSource {
    val source = sourceUrl.trim()
    require(source.isNotEmpty()) { "sourceUrl must not be blank" }

    if (source.startsWith("http://", ignoreCase = true) ||
        source.startsWith("https://", ignoreCase = true)
    ) {
        require(hasAuthority(source)) { "sourceUrl must have a host: $sourceUrl" }
        val url = runCatching { Url(source) }.getOrNull()
            ?: throw IllegalArgumentException("sourceUrl is not a valid URL: $sourceUrl")
        require(url.protocol.name == "http" || url.protocol.name == "https") {
            "sourceUrl must be http(s) or a path: $sourceUrl"
        }
        return ParsedSource(
            encodedPath = encodePath(url.encodedPath.ifEmpty { "/" }),
            query = url.encodedQuery.ifEmpty { null },
        ).also { it.requirePath(sourceUrl) }
    }

    require(!source.contains("://")) { "sourceUrl must be http(s) or a path: $sourceUrl" }
    val withoutFragment = source.substringBefore('#')
    val rawPath = withoutFragment.substringBefore('?')
    require(rawPath.startsWith("/") && !rawPath.startsWith("//")) {
        "Relative sourceUrl must start with a single '/': $sourceUrl"
    }
    return ParsedSource(
        encodedPath = encodePath(rawPath),
        query = withoutFragment.substringAfter('?', "").ifEmpty { null },
    ).also { it.requirePath(sourceUrl) }
}

/** True when the URL text after `scheme://` has a non-empty authority (Ktor defaults a missing host to localhost). */
private fun hasAuthority(url: String): Boolean {
    val authority = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
    return authority.isNotBlank() && !authority.startsWith(":")
}

/** Encodes each path segment, keeping `/` separators and pre-existing `%HH` escapes intact. */
private fun encodePath(path: String): String =
    path.split('/').joinToString("/") { encodePathSegment(it) }

private fun encodePathSegment(segment: String): String {
    if (segment.isEmpty()) return segment
    val out = StringBuilder(segment.length)
    var index = 0
    while (index < segment.length) {
        val char = segment[index]
        if (char == '%' && index + 2 < segment.length &&
            isHexDigit(segment[index + 1]) && isHexDigit(segment[index + 2])
        ) {
            out.append(segment, index, index + 3)
            index += 3
            continue
        }
        if (isPathSegmentChar(char)) {
            out.append(char)
            index++
            continue
        }
        // Encode a whole code point so surrogate pairs become one UTF-8 sequence.
        val codePointEnd = if (char.isHighSurrogate() && index + 1 < segment.length &&
            segment[index + 1].isLowSurrogate()
        ) {
            index + 2
        } else {
            index + 1
        }
        segment.substring(index, codePointEnd).encodeToByteArray().forEach { byte ->
            appendPercentEncodedByte(out, byte)
        }
        index = codePointEnd
    }
    return out.toString()
}

private fun appendPercentEncodedByte(out: StringBuilder, byte: Byte) {
    val value = byte.toInt() and 0xFF
    out.append('%').append(HEX_DIGITS[value shr 4]).append(HEX_DIGITS[value and 0x0F])
}

private fun isPathSegmentChar(char: Char): Boolean =
    char in 'a'..'z' ||
        char in 'A'..'Z' ||
        char in '0'..'9' ||
        char in PATH_SEGMENT_EXTRA_CHARS

private fun isHexDigit(char: Char): Boolean =
    char in '0'..'9' || char in 'a'..'f' || char in 'A'..'F'
