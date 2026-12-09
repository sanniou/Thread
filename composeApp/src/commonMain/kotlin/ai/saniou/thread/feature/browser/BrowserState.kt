package ai.saniou.thread.feature.browser

import ai.saniou.thread.feature.links.isHttpUrl
import androidx.compose.runtime.Immutable

/**
 * State of the in-app browser page.
 *
 * [url] is what the web engine shows; [draft] is what the address field holds. They
 * are separate so typing does not navigate on every keystroke and Back does not
 * restore a half-typed address.
 */
@Immutable
data class BrowserState(
    val url: String,
    val draft: String = url,
    val editing: Boolean = false,
    /** Set when the engine reported a failure it could not recover from. */
    val failed: Boolean = false,
) {
    init {
        require(isHttpUrl(url)) { "The in-app browser only opens http(s) URLs: $url" }
    }
}

sealed interface BrowserEvent {
    data class EditAddress(val draft: String) : BrowserEvent
    data object SubmitAddress : BrowserEvent
    data object CancelEditing : BrowserEvent
    data class LoadFailed(val attempted: String) : BrowserEvent
    data class NavigateTo(val url: String) : BrowserEvent
}

/**
 * Pure browser reducer.
 *
 * `SubmitAddress` only navigates for a well-formed http(s) address; a bare
 * `example.com` is upgraded to https (what a user means by typing a host), and
 * anything else keeps the current page and leaves the draft alone so the typo is
 * still visible and fixable.
 */
object BrowserReducer {
    fun reduce(state: BrowserState, event: BrowserEvent): BrowserState = when (event) {
        is BrowserEvent.EditAddress -> state.copy(draft = event.draft, editing = true)

        BrowserEvent.SubmitAddress -> {
            val target = normalizeBrowserAddress(state.draft)
            if (target == null) {
                state
            } else {
                state.copy(url = target, draft = target, editing = false, failed = false)
            }
        }

        BrowserEvent.CancelEditing -> state.copy(draft = state.url, editing = false)

        is BrowserEvent.LoadFailed -> state.copy(
            url = state.url,
            draft = state.url,
            failed = true,
        )

        is BrowserEvent.NavigateTo -> {
            val target = normalizeBrowserAddress(event.url)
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
fun normalizeBrowserAddress(input: String): String? {
    val text = input.trim()
    if (text.isEmpty()) return null
    if (isHttpUrl(text)) return text
    if (text.contains("://")) return null
    if (text.startsWith("about:", ignoreCase = true)) return null
    val host = text.substringBefore('/').substringBefore('?')
    if (host.isEmpty() || !host.contains('.') || host.any { it.isWhitespace() }) return null
    return "https://$text"
}
