package ai.saniou.thread.feature.intake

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
data class ClipboardOffer(
    val url: String,
    val fingerprint: String,
) {
    init {
        require(url.isNotBlank()) { "Clipboard offer needs a URL" }
        require(fingerprint.isNotBlank()) { "Clipboard offer needs a fingerprint" }
    }
}

@Immutable
data class ClipboardIntakeState(
    val offer: ClipboardOffer? = null,
    /** Fingerprints the user said "不再提示" to; bounded by [MaxRemembered]. */
    val suppressed: Set<String> = emptySet(),
) {
    fun isSuppressed(fingerprint: String): Boolean = fingerprint in suppressed

    companion object {
        /** Same ceiling the reference client keeps for its in-process set. */
        const val MaxRemembered: Int = 64
    }
}

sealed interface ClipboardIntakeEvent {
    /** A clipboard read produced a link; the reducer drops it when already suppressed. */
    data class Offer(val url: String) : ClipboardIntakeEvent

    /** "以后不再提示此链接" — remembered across restarts. */
    data object SuppressCurrent : ClipboardIntakeEvent

    /** Plain dismissal: this session only, the same link may be offered again later. */
    data object Dismiss : ClipboardIntakeEvent

    /** The link was opened; the offer is cleared. */
    data object Accept : ClipboardIntakeEvent

    /** Restores persisted suppressions before the first read. */
    data class RestoreSuppressed(val fingerprints: Set<String>) : ClipboardIntakeEvent
}

/**
 * Pure clipboard-intake reducer.
 *
 * The rules that matter and are tested:
 * - a suppressed link is never offered, no matter how often it is read;
 * - `Dismiss` clears the offer without recording a suppression;
 * - `Accept` clears the offer without recording a suppression either — the user
 *   may well paste the same link again and expect the offer;
 * - the suppression list is trimmed to [ClipboardIntakeState.MaxRemembered]
 *   oldest-first, so the state file cannot grow forever.
 */
object ClipboardIntakeReducer {
    fun reduce(
        state: ClipboardIntakeState,
        event: ClipboardIntakeEvent,
    ): ClipboardIntakeState = when (event) {
        is ClipboardIntakeEvent.Offer -> {
            val url = event.url.trim()
            val fingerprint = clipboardFingerprint(url)
            if (fingerprint == null || state.isSuppressed(fingerprint)) {
                state
            } else if (state.offer?.fingerprint == fingerprint) {
                // Re-reading the same clipboard must not re-mount the offer.
                state
            } else {
                state.copy(offer = ClipboardOffer(url = url, fingerprint = fingerprint))
            }
        }

        ClipboardIntakeEvent.SuppressCurrent -> {
            val offer = state.offer ?: return state
            val next = (state.suppressed.toList() + offer.fingerprint)
                .takeLast(ClipboardIntakeState.MaxRemembered)
                .toSet()
            state.copy(offer = null, suppressed = next)
        }

        ClipboardIntakeEvent.Dismiss -> state.copy(offer = null)
        ClipboardIntakeEvent.Accept -> state.copy(offer = null)
        is ClipboardIntakeEvent.RestoreSuppressed -> state.copy(
            suppressed = event.fingerprints
                .filter { it.isNotBlank() }
                .takeLast(ClipboardIntakeState.MaxRemembered)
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
fun clipboardFingerprint(url: String): String? {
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
fun extractClipboardLink(text: String): String? {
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
