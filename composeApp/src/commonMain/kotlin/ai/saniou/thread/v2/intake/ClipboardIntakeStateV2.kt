package ai.saniou.thread.v2.intake

import androidx.compose.runtime.Immutable

/**
 * One clipboard offer: a link found on the clipboard that the app has not
 * offered before.
 *
 * [fingerprint] is a stable hash of the *normalized* URL, so `https://a/t/1` and
 * `https://a/t/1/` are one offer, and "本链接不再提示" keeps suppressing it after
 * a restart.
 */
@Immutable
data class ClipboardOfferV2(
    val url: String,
    val fingerprint: String,
) {
    init {
        require(url.isNotBlank()) { "Clipboard offer needs a URL" }
        require(fingerprint.isNotBlank()) { "Clipboard offer needs a fingerprint" }
    }
}

@Immutable
data class ClipboardIntakeStateV2(
    val offer: ClipboardOfferV2? = null,
    /** Fingerprints the user said "不再提示" to; bounded by [MaxRemembered]. */
    val suppressed: Set<String> = emptySet(),
) {
    fun isSuppressed(fingerprint: String): Boolean = fingerprint in suppressed

    companion object {
        /** Same ceiling the reference client keeps for its in-process set. */
        const val MaxRemembered: Int = 64
    }
}

sealed interface ClipboardIntakeEventV2 {
    /** A clipboard read produced a link; the reducer drops it when already suppressed. */
    data class Offer(val url: String) : ClipboardIntakeEventV2

    /** "以后不再提示此链接" — remembered across restarts. */
    data object SuppressCurrent : ClipboardIntakeEventV2

    /** Plain dismissal: this session only, the same link may be offered again later. */
    data object Dismiss : ClipboardIntakeEventV2

    /** The link was opened; the offer is cleared. */
    data object Accept : ClipboardIntakeEventV2

    /** Restores persisted suppressions before the first read. */
    data class RestoreSuppressed(val fingerprints: Set<String>) : ClipboardIntakeEventV2
}

/**
 * Pure clipboard-intake reducer.
 *
 * The rules that matter and are tested:
 * - a suppressed link is never offered, no matter how often it is read;
 * - `Dismiss` clears the offer without recording a suppression;
 * - `Accept` clears the offer without recording a suppression either — the user
 *   may well paste the same link again and expect the offer;
 * - the suppression list is trimmed to [ClipboardIntakeStateV2.MaxRemembered]
 *   oldest-first, so the state file cannot grow forever.
 */
object ClipboardIntakeReducerV2 {
    fun reduce(
        state: ClipboardIntakeStateV2,
        event: ClipboardIntakeEventV2,
    ): ClipboardIntakeStateV2 = when (event) {
        is ClipboardIntakeEventV2.Offer -> {
            val url = event.url.trim()
            val fingerprint = clipboardFingerprintV2(url)
            if (fingerprint == null || state.isSuppressed(fingerprint)) {
                state
            } else if (state.offer?.fingerprint == fingerprint) {
                // Re-reading the same clipboard must not re-mount the offer.
                state
            } else {
                state.copy(offer = ClipboardOfferV2(url = url, fingerprint = fingerprint))
            }
        }

        ClipboardIntakeEventV2.SuppressCurrent -> {
            val offer = state.offer ?: return state
            val next = (state.suppressed.toList() + offer.fingerprint)
                .takeLast(ClipboardIntakeStateV2.MaxRemembered)
                .toSet()
            state.copy(offer = null, suppressed = next)
        }

        ClipboardIntakeEventV2.Dismiss -> state.copy(offer = null)
        ClipboardIntakeEventV2.Accept -> state.copy(offer = null)
        is ClipboardIntakeEventV2.RestoreSuppressed -> state.copy(
            suppressed = event.fingerprints
                .filter { it.isNotBlank() }
                .takeLast(ClipboardIntakeStateV2.MaxRemembered)
                .toSet(),
        )
    }
}

/**
 * Stable fingerprint of [url]: scheme/host lowercased, default port and a single
 * trailing slash dropped, fragment dropped (a `#post-3` anchor is the same page).
 *
 * Returns null when [url] is not an http(s) URL, so the intake never offers
 * `thread://` links or plain text as if they were web pages.
 */
fun clipboardFingerprintV2(url: String): String? {
    val trimmed = url.trim()
    if (!trimmed.startsWith("http://", ignoreCase = true) &&
        !trimmed.startsWith("https://", ignoreCase = true)
    ) {
        return null
    }
    val scheme = trimmed.substringBefore("://").lowercase()
    val rest = trimmed.substringAfter("://").substringBefore('#')
    // Keep the raw authority for the path split: the normalized one has had its
    // default port removed, so slicing `rest` by its length would leave `:443`
    // glued to the path.
    val rawAuthority = rest.substringBefore('/').substringBefore('?')
    val authority = rawAuthority.lowercase()
        .removeSuffix(":80")
        .removeSuffix(":443")
    val tail = rest.substring(rawAuthority.length.coerceAtMost(rest.length))
        .removeSuffix("/")
    return "$scheme://$authority$tail"
}

/**
 * Extracts the first http(s) URL from arbitrary clipboard text.
 *
 * Text around a link is normal ("看看这个 https://example.com/t/1 很有意思"), so the
 * whole clipboard does not have to *be* a URL. Trailing CJK/latin punctuation is
 * stripped because a copied sentence almost always ends in one.
 */
fun extractClipboardLinkV2(text: String): String? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    val start = listOf("https://", "http://")
        .mapNotNull { marker ->
            trimmed.indexOf(marker, ignoreCase = true).takeIf { it >= 0 }
        }
        .minOrNull()
        ?: return null
    val candidate = trimmed.substring(start)
        .takeWhile { !it.isWhitespace() && it !in Forbidden }
        .trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '。', '，', '；', '：', '！', '？', '）', '】', '》', '"', '\'', '、')
    return candidate.takeIf { it.length > "https://".length }
}

private val Forbidden = setOf('<', '>', '"', '`', '。', '，', '；', '：', '！', '？', '）', '】', '》', '、')
