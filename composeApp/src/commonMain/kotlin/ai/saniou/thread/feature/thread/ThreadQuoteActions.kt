package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.content.BodyMarkup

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

/** Copy the plain text of [postId]'s body, markup stripped. */
internal data class CopyPostBody(val postId: String) : ThreadEvent

/**
 * Resolve `>>No.[refId]` through the source's reference endpoint and open the sheet.
 *
 * A loaded row of the same topic is revealed by the reducer once the fetch returns; a
 * cross-topic or unloaded-page row stays in the sheet with its real content.
 */
internal data class OpenReference(val refId: Long) : ThreadEvent

/** The endpoint returned the referenced post (already reduced to sheet data). */
internal data class ReferenceLoaded(val reference: ThreadReference) : ThreadEvent

/** The endpoint failed; [message] is the server's own reason, never an empty sheet. */
internal data class ReferenceFailed(val message: String?) : ThreadEvent

internal data object RetryReference : ThreadEvent

internal data object DismissReference : ThreadEvent

/** Copy the sheet's own reference (`>>No.<id>`). */
internal data object CopyReferenceNumber : ThreadEvent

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
        is CopyPostBody -> copyPostBody(state, event.postId)
        is OpenReference -> openReference(state, event.refId)
        is ReferenceLoaded -> referenceLoaded(state, event.reference)
        is ReferenceFailed -> referenceFailed(state, event.message)
        RetryReference -> retryReference(state)
        DismissReference -> state.copy(reference = ThreadReferenceState()).reduction()
        CopyReferenceNumber -> copyReferenceNumber(state)
        is OpenExternalUrl -> openExternal(state, event.url)
        is ShowNotice -> state.reduction(ThreadEffect.Notify(event.message))
        else -> state.reduction()
    }

    /**
     * The endpoint owns the content, the sheet owns the wait.
     *
     * Opening the sheet before the request returns is what makes a slow cross-topic read
     * honest: the reader sees 正在读取引用 instead of a chip that appears to do nothing.
     */
    private fun openReference(state: ThreadState, refId: Long): ThreadReduction {
        if (refId <= 0) return state.reduction()
        // A reference to a row this reader already has is a scroll, not a fetch. Opening the
        // sheet first made the same-page case flash 正在读取引用 before the response arrived
        // and the sheet was replaced by the scroll.
        val loaded = state.posts.firstOrNull { post ->
            post.serverPostId == refId.toString() || post.postLabel == "No.$refId"
        }
        if (loaded != null) {
            return state.copy(
                menuPostId = null,
                reference = ThreadReferenceState(),
            ).withScroll(loaded.id).reduction(ThreadEffect.ScrollToPost(loaded.id))
        }
        return state.copy(
            menuPostId = null,
            reference = ThreadReferenceState(requestedId = refId, loading = true),
        ).reduction(ThreadEffect.LoadReference(refId))
    }

    private fun referenceLoaded(
        state: ThreadState,
        reference: ThreadReference,
    ): ThreadReduction {
        val open = state.reference
        // A late response for a sheet the reader already closed (or replaced) must not
        // reopen it over the current page.
        if (open.requestedId != reference.requestedId) return state.reduction()
        val sameTopic = reference.topicId.isBlank() ||
            reference.topicId == state.header?.topicId
        val loaded = if (sameTopic) {
            state.posts.firstOrNull { post ->
                post.id == reference.postId || post.postLabel == reference.label
            }
        } else {
            null
        }
        if (loaded != null) {
            return state.copy(reference = ThreadReferenceState())
                .withScroll(loaded.id)
                .reduction(ThreadEffect.ScrollToPost(loaded.id))
        }
        return state.copy(
            reference = open.copy(loading = false, error = null, reference = reference),
        ).reduction()
    }

    private fun referenceFailed(state: ThreadState, message: String?): ThreadReduction {
        val open = state.reference
        if (!open.open) return state.reduction()
        return state.copy(
            reference = open.copy(
                loading = false,
                error = message?.takeIf { it.isNotBlank() } ?: "引用读取失败，请稍后重试",
            ),
        ).reduction()
    }

    private fun retryReference(state: ThreadState): ThreadReduction {
        val refId = state.reference.requestedId ?: return state.reduction()
        return state.copy(
            reference = state.reference.copy(loading = true, error = null),
        ).reduction(ThreadEffect.LoadReference(refId))
    }

    private fun copyReferenceNumber(state: ThreadState): ThreadReduction {
        val refId = state.reference.requestedId
            ?: return state.reduction(ThreadEffect.Notify("没有可复制的引用号"))
        // The server's own reference grammar; the sheet may show a longer label but the
        // copied token stays the one a composer accepts.
        return state.reduction(ThreadEffect.CopyText(">>No.$refId"))
    }

    /**
     * The body as prose, not markup: `**bold**`, `<p>` and links collapse to their text so a
     * pasted floor reads like the page instead of carrying the source's encoding.
     */
    private fun copyPostBody(state: ThreadState, postId: String): ThreadReduction {
        val body = state.post(postId)?.body?.trim().orEmpty()
        val plain = if (body.isEmpty()) "" else BodyMarkup.toPlainText(body).trim()
        if (plain.isEmpty()) {
            return state.reduction(ThreadEffect.Notify("这一楼没有可复制的正文"))
        }
        return state.copy(menuPostId = null).reduction(ThreadEffect.CopyText(plain))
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
