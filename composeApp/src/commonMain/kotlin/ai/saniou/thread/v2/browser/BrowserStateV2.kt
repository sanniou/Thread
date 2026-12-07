package ai.saniou.thread.v2.browser

import ai.saniou.thread.v2.links.isHttpUrlV2
import androidx.compose.runtime.Immutable

/**
 * State of the in-app browser page.
 *
 * [url] is what the web engine shows; [draft] is what the address field holds. They
 * are separate so typing does not navigate on every keystroke and Back does not
 * restore a half-typed address.
 */
@Immutable
data class BrowserStateV2(
    val url: String,
    val draft: String = url,
    val editing: Boolean = false,
    /** Set when the engine reported a failure it could not recover from. */
    val failed: Boolean = false,
) {
    init {
        require(isHttpUrlV2(url)) { "The in-app browser only opens http(s) URLs: $url" }
    }
}

sealed interface BrowserEventV2 {
    data class EditAddress(val draft: String) : BrowserEventV2
    data object SubmitAddress : BrowserEventV2
    data object CancelEditing : BrowserEventV2
    data class LoadFailed(val attempted: String) : BrowserEventV2
    data class NavigateTo(val url: String) : BrowserEventV2
}

/**
 * Pure browser reducer.
 *
 * `SubmitAddress` only navigates for a well-formed http(s) address; a bare
 * `example.com` is upgraded to https (what a user means by typing a host), and
 * anything else keeps the current page and leaves the draft alone so the typo is
 * still visible and fixable.
 */
object BrowserReducerV2 {
    fun reduce(state: BrowserStateV2, event: BrowserEventV2): BrowserStateV2 = when (event) {
        is BrowserEventV2.EditAddress -> state.copy(draft = event.draft, editing = true)

        BrowserEventV2.SubmitAddress -> {
            val target = normalizeBrowserAddressV2(state.draft)
            if (target == null) {
                state
            } else {
                state.copy(url = target, draft = target, editing = false, failed = false)
            }
        }

        BrowserEventV2.CancelEditing -> state.copy(draft = state.url, editing = false)

        is BrowserEventV2.LoadFailed -> state.copy(
            url = state.url,
            draft = state.url,
            failed = true,
        )

        is BrowserEventV2.NavigateTo -> {
            val target = normalizeBrowserAddressV2(event.url)
            if (target == null) state else state.copy(url = target, draft = target, failed = false)
        }
    }
}

/**
 * Turns typed text into an http(s) URL, or null when it cannot be one.
 *
 * `example.com` and `example.com/path` become `https://…`; `http(s)://…` is kept
 * as-is; a `javascript:`/`file:`/`thread:` address is refused, which is the whole
 * point of routing every address through this function.
 */
fun normalizeBrowserAddressV2(input: String): String? {
    val text = input.trim()
    if (text.isEmpty()) return null
    if (isHttpUrlV2(text)) return text
    if (text.contains("://")) return null
    if (text.startsWith("about:", ignoreCase = true)) return null
    val host = text.substringBefore('/').substringBefore('?')
    if (host.isEmpty() || !host.contains('.') || host.any { it.isWhitespace() }) return null
    return "https://$text"
}
