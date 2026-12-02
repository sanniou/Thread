package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.content.ContentReference

/**
 * One-shot outcomes of opening an inbox event's content reference.
 *
 * Link resolution happens in [InboxStateHolder]; the page only maps these effects to platform
 * actions (open URL, show a snackbar) or to navigation for in-app references.
 */
sealed interface InboxEffect {
    /** The reference points outside the app; the page opens it with the platform handler. */
    data class OpenExternal(val url: String) : InboxEffect

    /** The reference resolves to app content; the page decides the route from [reference]. */
    data class OpenInternal(val reference: ContentReference) : InboxEffect

    /** The reference cannot be resolved; the page surfaces [reason] to the user. */
    data class Unsupported(val reason: String) : InboxEffect
}
