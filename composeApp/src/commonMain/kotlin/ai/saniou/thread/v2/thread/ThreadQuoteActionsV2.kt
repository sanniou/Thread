package ai.saniou.thread.v2.thread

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
internal data class CopyQuoteText(val postId: String) : ThreadEventV2

/** Copy the quoted floor number (`#12`); refused when the quote carries no floor. */
internal data class CopyQuoteFloor(val postId: String) : ThreadEventV2

/**
 * Hand [url] to the platform browser.
 *
 * The URL is resolved by the caller from data the source actually delivered (a post permalink
 * or the topic link); a blank URL is refused with a notice instead of opening an empty tab.
 */
internal data class OpenExternalUrl(val url: String) : ThreadEventV2

/** Surface an honest refusal ("该楼层不在已加载范围内") through the page's toast host. */
internal data class ShowNotice(val message: String) : ThreadEventV2

internal object ThreadQuoteActionReducerV2 {

    fun reduce(state: ThreadStateV2, event: ThreadEventV2): ThreadReductionV2 = when (event) {
        is CopyQuoteText -> copyQuoteText(state, event.postId)
        is CopyQuoteFloor -> copyQuoteFloor(state, event.postId)
        is OpenExternalUrl -> openExternal(state, event.url)
        is ShowNotice -> state.reduction(ThreadEffectV2.Notify(event.message))
        else -> state.reduction()
    }

    private fun copyQuoteText(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val excerpt = state.post(postId)?.quote?.excerpt?.trim().orEmpty()
        if (excerpt.isEmpty()) {
            return state.reduction(ThreadEffectV2.Notify("这一楼没有可复制的引用内容"))
        }
        // The store reports the clipboard verdict; the reducer cannot.
        return state.copy(menuPostId = null).reduction(ThreadEffectV2.CopyText(excerpt))
    }

    /**
     * `#${quote.floor}` only.
     *
     * `refLabel` is the site's own label and may be `No.12`; the floor is the canonical number
     * every other affordance on the page uses. When the quote was delivered without a floor
     * (the preview fixture and some connectors do) there is nothing honest to print, so the
     * action explains itself instead of guessing from the row's position.
     */
    private fun copyQuoteFloor(state: ThreadStateV2, postId: String): ThreadReductionV2 {
        val floor = state.post(postId)?.quote?.floor
            ?: return state.reduction(ThreadEffectV2.Notify("该引用没有楼层号"))
        return state.copy(menuPostId = null).reduction(ThreadEffectV2.CopyText("#$floor"))
    }

    private fun openExternal(state: ThreadStateV2, url: String): ThreadReductionV2 {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            return state.reduction(ThreadEffectV2.Notify("没有可打开的原帖链接"))
        }
        return state.reduction(ThreadEffectV2.OpenExternal(trimmed))
    }
}
