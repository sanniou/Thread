package ai.saniou.thread.feature.thread

/**
 * Quote-block and browser-escape events.
 *
 * They live in their own file (same package, same module, so the sealed hierarchy still
 * closes) because the reducer that answers them is small and fully unit-testable without the
 * paging machinery. A quote block has no actions of its own — it borrows the floor's id and
 * reads the quote out of the state, so the copied text is always the server's excerpt and a
 * floor number is only ever printed when the quote actually carries one.
 */

/** Copy the quoted excerpt of [postId]. */
internal data class CopyQuoteText(val postId: String) : ThreadEvent

/** Copy the quoted floor number (`#12`); refused when the quote carries no floor. */
internal data class CopyQuoteFloor(val postId: String) : ThreadEvent

/**
 * Hand [url] to the platform browser.
 *
 * The URL is resolved by the caller from data the source actually delivered (a post permalink
 * or the topic link); a blank URL is refused with a notice instead of opening an empty tab.
 */
internal data class OpenExternalUrl(val url: String) : ThreadEvent

/** Surface an honest refusal ("该楼层不在已加载范围内") through the page's toast host. */
internal data class ShowNotice(val message: String) : ThreadEvent

internal object ThreadQuoteActionReducer {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction = when (event) {
        is CopyQuoteText -> copyQuoteText(state, event.postId)
        is CopyQuoteFloor -> copyQuoteFloor(state, event.postId)
        is OpenExternalUrl -> openExternal(state, event.url)
        is ShowNotice -> state.reduction(ThreadEffect.Notify(event.message))
        else -> state.reduction()
    }

    private fun copyQuoteText(state: ThreadState, postId: String): ThreadReduction {
        val excerpt = state.post(postId)?.quote?.excerpt?.trim().orEmpty()
        if (excerpt.isEmpty()) {
            return state.reduction(ThreadEffect.Notify("这一楼没有可复制的引用内容"))
        }
        // The store reports the clipboard verdict; the reducer cannot.
        return state.copy(menuPostId = null).reduction(ThreadEffect.CopyText(excerpt))
    }

    /**
     * The site's own reference (`#12` / `No.69920996`) from the quote block.
     *
     * `refLabel` is already the resolved identity; falling back to the floor keeps Tieba
     * quoting unchanged. When neither exists there is nothing honest to copy, so the action
     * explains itself instead of guessing from the row's position.
     */
    private fun copyQuoteFloor(state: ThreadState, postId: String): ThreadReduction {
        val quote = state.post(postId)?.quote
            ?: return state.reduction(ThreadEffect.Notify("该引用没有楼层号"))
        // `refLabel` is the resolved identity (`#12` or NMB `No.<id>`); the floor is the
        // fallback for a payload that carried a number but no label. A no-floor quote with
        // neither must never fabricate one.
        val reference = quote.floor?.takeIf { it > 0 }?.let { "#$it" }
            ?: quote.refLabel?.takeIf { it.isNotBlank() }
            ?: return state.reduction(ThreadEffect.Notify("该引用没有楼层号"))
        return state.copy(menuPostId = null).reduction(ThreadEffect.CopyText(reference))
    }

    private fun openExternal(state: ThreadState, url: String): ThreadReduction {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            return state.reduction(ThreadEffect.Notify("没有可打开的原帖链接"))
        }
        return state.reduction(ThreadEffect.OpenExternal(trimmed))
    }
}
