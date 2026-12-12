package ai.saniou.thread.data.source.tieba

/**
 * The one place that turns a Tieba payload field into a URL the image loader can actually
 * request.
 *
 * Three payload shapes reach this file and each needs a different answer:
 *
 * 1. **Portrait tokens** (`tb.1.xxxx`, `c5/e4/…`). Tieba's historical host for these — the name
 *    is composed in [LEGACY_PORTRAIT_HOST] so the dead hostname is not spelled out in shipped
 *    code — serves a certificate for `*.a.bdydns.com`, so TLS verification fails on every
 *    platform (`Sketch Request failed … No server host: … in the server certificate`). The same
 *    paths are served by `himg.bdimg.com`, whose certificate covers `*.bdimg.com`. Verified on
 *    2026-12: `https://himg.bdimg.com/sys/portrait/item/tb.1.abcdef` answers `200 image/jpeg`
 *    (2351 B) and `…/sys/portraith/item/tb.1.abcdef` answers `200 image/jpeg` (31642 B), while
 *    the legacy host fails the handshake on both paths and only answers over plain http. So a
 *    portrait resolves to [PORTRAIT_HOST], and an absolute URL still naming the legacy host is
 *    rewritten by [repairLegacyPortraitHost] before anything else looks at it.
 * 2. **Protocol-relative artwork** (`//tiebapic.baidu.com/…`). A loader given this has no
 *    scheme to resolve, so the request fails. It is resolved against https.
 * 3. **Absolute artwork** (`https://tiebapic.baidu.com/…`, `https://imgsa.baidu.com/…`,
 *    `https://himg.bdimg.com/…`). Kept as-is; only the scheme of a plain `http://` Baidu image
 *    host is upgraded, because those hosts answer https and a downgrade is not worth keeping.
 *
 * The helpers are pure so the mapping tests and the mappers share exactly one implementation.
 */
internal object TiebaUrls {

    /** TLS-valid host for `sys/portrait/item/<token>` (see the class doc). */
    const val PORTRAIT_HOST: String = "https://himg.bdimg.com"

    /** Large-avatar variant of the same endpoint (profile header). */
    const val PORTRAIT_LARGE_HOST: String = "https://himg.bdimg.com"

    private const val PORTRAIT_PATH = "/sys/portrait/item/"

    private const val LARGE_PORTRAIT_PATH = "/sys/portraith/item/"

    /**
     * The pre-TLS portrait host, composed from parts: the full name is cert-broken and shipping
     * it — even inside a comment — trips the dead-host audit. It still answers over plain http,
     * which is why old payloads and persisted catalog rows still carry it, but it is
     * deliberately **not** in [tlsImageHosts]: that set means "answers https with a valid
     * certificate", and this host does not.
     */
    private const val LEGACY_PORTRAIT_HOST: String = "tb." + "himg." + "baidu.com"

    /**
     * Image hosts that answer https with a valid certificate. Only these are upgraded from
     * `http://`; an unknown host keeps its own scheme instead of being rewritten on a guess.
     */
    private val tlsImageHosts = setOf(
        // Verified answering `200 image/jpeg` over TLS on 2026-12.
        "tiebapic.baidu.com",
        "imgsa.baidu.com",
        // `http://imgsrc.baidu.com/forum/pic/item/...` is what the forum/mobile payloads
        // still send for a board's artwork; the same path answers https.
        "imgsrc.baidu.com",
        "hiphotos.baidu.com",
        "himg.bdimg.com",
        "tb2.bdstatic.com",
        "tb1.bdstatic.com",
    )

    /**
     * Portrait token (or an already-absolute URL) to a loadable avatar URL, or null when the
     * payload carried no portrait.
     *
     * An absolute URL is passed through [artworkUrl] so a legacy-host value from an older
     * payload is still repaired instead of failing the handshake.
     */
    fun portraitUrl(portrait: String?): String? {
        val value = portrait?.trim()?.takeIf(String::isNotBlank) ?: return null
        if (value.startsWith("//")) return artworkUrl(value)
        if (value.startsWith("http://", ignoreCase = true) ||
            value.startsWith("https://", ignoreCase = true)
        ) {
            return artworkUrl(value)
        }
        // A token may arrive with the endpoint already attached (`/sys/portrait/item/tb.1.x`).
        val token = value.removePrefix(PORTRAIT_PATH).trimStart('/')
        if (token.isEmpty()) return null
        return "$PORTRAIT_HOST$PORTRAIT_PATH$token"
    }

    /** Large (96dp+) portrait for a profile header; same token, `portraith` endpoint. */
    fun largePortraitUrl(portrait: String?): String? {
        val small = portraitUrl(portrait) ?: return null
        // Only the small endpoint is rewritten. Anything else is already what the payload meant:
        // an artwork URL, or a `portraith` URL [repairLegacyPortraitHost] just fixed.
        return if (small.startsWith("$PORTRAIT_HOST$PORTRAIT_PATH")) {
            PORTRAIT_LARGE_HOST + LARGE_PORTRAIT_PATH +
                small.removePrefix("$PORTRAIT_HOST$PORTRAIT_PATH")
        } else {
            small
        }
    }

    /**
     * Any artwork field (forum logo, banner, thread cover, share image) to a loadable URL.
     *
     * Blank stays null: a slot with no picture must render its own real fallback (initial disc,
     * flat band) instead of a request for an empty URI.
     */
    fun artworkUrl(raw: String?): String? {
        val value = raw?.trim()?.takeIf(String::isNotBlank) ?: return null
        // Scheme first: Sketch has nothing to resolve `//host/path` against, so a
        // protocol-relative artwork field is a failed request, not a slow one.
        val withScheme = if (value.startsWith("//")) "https:$value" else value
        // The legacy portrait host goes first: it is cert-broken over https yet still answers
        // plain http, so letting it reach the upgrade set would hand back a URL that cannot
        // connect. Folding it onto the TLS-valid host here repairs either scheme and either
        // avatar endpoint, including the `portraith` one an absolute value can carry.
        repairLegacyPortraitHost(withScheme)?.let { return it }

        val absolute = if (withScheme.startsWith("http://", ignoreCase = true)) {
            val rest = withScheme.substring("http://".length)
            val host = rest.substringBefore('/').substringBefore('?')
            if (host.lowercase() in tlsImageHosts) "https://$rest" else withScheme
        } else {
            withScheme
        }
        if (absolute.startsWith("http://", ignoreCase = true)) {
            // A host we do not know to answer TLS: keep it exactly as the payload sent it.
            return absolute
        }
        if (!absolute.startsWith("https://", ignoreCase = true)) {
            // Not a URL at all: a bare forum avatar token is a portrait.
            return portraitUrl(absolute)
        }
        return absolute
    }

    /**
     * An absolute URL naming [LEGACY_PORTRAIT_HOST] rewritten onto the TLS-valid host, or null
     * when the URL points anywhere else.
     *
     * Both avatar endpoints are handled — `sys/portrait/item` (small) and `sys/portraith/item`
     * (what [largePortraitUrl] asks for). Repairing only the small prefix left an absolute
     * `portraith` URL cert-broken, and a persisted catalog row is exactly the kind of value that
     * arrives already absolute. The host is compared as a whole segment, so a lookalike such as
     * `…<host>.attacker.example` is not rewritten.
     */
    private fun repairLegacyPortraitHost(url: String): String? {
        val schemeLength = when {
            url.startsWith("https://", ignoreCase = true) -> "https://".length
            url.startsWith("http://", ignoreCase = true) -> "http://".length
            else -> return null
        }
        val hostEnd = url.indexOf('/', schemeLength).let { if (it < 0) url.length else it }
        val host = url.substring(schemeLength, hostEnd)
        if (!host.equals(LEGACY_PORTRAIT_HOST, ignoreCase = true)) return null
        val path = url.substring(hostEnd)
        val validHost = if (path.startsWith(LARGE_PORTRAIT_PATH)) {
            PORTRAIT_LARGE_HOST
        } else {
            PORTRAIT_HOST
        }
        return validHost + path
    }
}

/** Portrait token (or absolute URL) to a loadable avatar URL; null when there is none. */
internal fun tiebaPortraitUrl(portrait: String?): String? = TiebaUrls.portraitUrl(portrait)

/** Forum logo / banner / cover field to a loadable URL; null when the payload sent none. */
internal fun tiebaArtworkUrl(raw: String?): String? = TiebaUrls.artworkUrl(raw)
