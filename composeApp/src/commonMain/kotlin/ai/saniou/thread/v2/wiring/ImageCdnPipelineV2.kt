package ai.saniou.thread.v2.wiring

import ai.saniou.thread.network.cdn.CloudflareImageFormat
import ai.saniou.thread.network.cdn.CloudflareImageOptions
import ai.saniou.thread.network.cdn.cloudflareImageUrl
import ai.saniou.thread.v2.settings.NetworkSettingsV2
import ai.saniou.thread.v2.settings.NetworkValidationV2

/**
 * Turns the persisted image-CDN settings into the URL transformer the v2 image loader
 * applies to every image.
 *
 * Rules, all covered by [ImageCdnPipelineV2Test]:
 * - off, or on with a blank/invalid base -> identity; the original URL is untouched.
 * - on with a valid base -> absolute http(s) URLs go through Cloudflare's path form
 *   with `format=auto` (the loader does not know the display size, so no width/height
 *   is invented). Already-transformed URLs and non-http sources are left alone.
 * - any builder rejection falls back to the original URL instead of failing the image.
 *
 * The function is pure so the loader path and the tests share exactly one
 * implementation; the app root re-derives it whenever the settings state changes,
 * which is why enabling/disabling the CDN takes effect without a restart.
 */
fun NetworkSettingsV2.imageUrlTransformer(): (String) -> String {
    if (!imageCdnEnabled) return { url -> url }
    val base = imageCdnBase.trim()
    if (base.isEmpty() || NetworkValidationV2.validateCdnBase(base) != null) {
        return { url -> url }
    }
    return { url -> rewriteThroughCdnV2(base, url) }
}

/**
 * Applies the real `cloudflareImageUrl` builder, keeping the source URL when the
 * builder rejects it (foreign scheme, blank, already transformed, ...).
 */
internal fun rewriteThroughCdnV2(baseUrl: String, sourceUrl: String): String {
    val trimmed = sourceUrl.trim()
    if (trimmed.isEmpty()) return sourceUrl
    if (!trimmed.startsWith("http://", ignoreCase = true) &&
        !trimmed.startsWith("https://", ignoreCase = true)
    ) {
        // Relative paths have no host to preserve; Sketch would resolve them against
        // nothing, so leave them exactly as they were.
        return sourceUrl
    }
    return runCatching {
        cloudflareImageUrl(
            baseUrl = baseUrl,
            sourceUrl = trimmed,
            options = CloudflareImageOptions(format = CloudflareImageFormat.Auto),
        )
    }.getOrDefault(sourceUrl)
}
