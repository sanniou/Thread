package ai.saniou.thread.v2.social

import androidx.compose.runtime.Immutable

/**
 * Upper bound of one reply body, in characters.
 *
 * This is the Mastodon default (`configuration.statuses.max_characters` on stock
 * instances); the adapter does not probe it per server, so the counter and the
 * disabled-send state use one honest, conservative limit instead of guessing.
 */
const val SocialReplyMaxLengthV2: Int = 500

/**
 * The reply composer's state: one draft bound to one target post.
 *
 * [targetId] is the post the reply answers (the post itself or one of its reply
 * rows), and null means the composer is closed. Nothing here is optimistic: a
 * reply only enters [SocialDetailStateV2.replies] after the server returned it.
 */
@Immutable
data class SocialReplyComposerV2(
    val targetId: String? = null,
    val targetAuthor: String? = null,
    val body: String = "",
    val contentWarning: String = "",
    val sending: Boolean = false,
    val error: String? = null,
) {
    val isOpen: Boolean get() = targetId != null

    val isOverLimit: Boolean get() = body.length > SocialReplyMaxLengthV2

    /** Submit is possible only with a target, real text, inside the limit and idle. */
    val canSubmit: Boolean
        get() = isOpen && body.isNotBlank() && !isOverLimit && !sending
}

/**
 * A one-shot confirmation for a published reply.
 *
 * [id] is a monotonic counter so the page can show the toast exactly once per
 * success; the message itself is presentation data, never a live instruction.
 */
@Immutable
data class SocialReplyToastV2(val id: Long, val message: String)

/**
 * Reply-composer transitions, kept in their own object so the detail reducer stays
 * one readable machine and the composer logic stays testable on its own.
 *
 * Every function is pure: it returns the next state plus at most one effect, and the
 * only effect that can leave the process is [submit]'s `SendReply`.
 */
internal object SocialReplyTransitionsV2 {

    /**
     * Opens the composer for a real target. A source that cannot publish, an unknown
     * row id, or an in-flight reply all leave the state untouched, so the pane can
     * never offer a composer it cannot honour.
     */
    fun compose(
        state: SocialDetailStateV2,
        event: SocialDetailEventV2.ComposeReply,
    ): SocialDetailReductionV2 {
        if (!state.replySupported) return state.reduction()
        val post = state.post ?: return state.reduction()
        val target = when (event.targetId) {
            post.id -> post
            else -> state.replies.firstOrNull { it.id == event.targetId }
        } ?: return state.reduction()
        if (state.composer.sending) return state.reduction()
        return state.copy(
            composer = SocialReplyComposerV2(
                targetId = target.id,
                targetAuthor = event.targetAuthor ?: target.authorName,
            ),
            notice = null,
        ).reduction()
    }

    /**
     * One effect per real submit. An empty, over-limit or in-flight draft is ignored
     * and never reaches the network; the effect carries the exact target and text so
     * the store has no decisions left to make.
     */
    fun submit(state: SocialDetailStateV2): SocialDetailReductionV2 {
        val composer = state.composer
        if (!composer.canSubmit) return state.reduction()
        val target = when (composer.targetId) {
            state.postId -> state.post
            else -> state.replies.firstOrNull { it.id == composer.targetId }
        } ?: return state.reduction()
        val warning = composer.contentWarning.trim()
            .takeIf { state.contentWarningsSupported && it.isNotEmpty() }
        return state.copy(
            composer = composer.copy(sending = true, error = null),
        ).reduction(
            SocialDetailEffectV2.SendReply(
                target = target,
                body = composer.body.trim(),
                contentWarning = warning,
            ),
        )
    }

    /**
     * The server's status becomes a real reply row: appended last (oldest-first
     * ordering), deduplicated by id, and the composer closes. The toast is a
     * one-shot with its own sequence so two successes in a row are two toasts.
     */
    fun succeeded(
        state: SocialDetailStateV2,
        item: SocialPostV2,
    ): SocialDetailReductionV2 {
        val replies = if (state.replies.any { it.id == item.id }) {
            state.replies
        } else {
            state.replies + item
        }
        val sequence = state.replyToastSequence + 1
        return state.copy(
            replies = replies,
            repliesPhase = SocialRepliesPhaseV2.Ready,
            repliesError = null,
            composer = SocialReplyComposerV2(),
            replyToast = SocialReplyToastV2(id = sequence, message = "回复已发布"),
            replyToastSequence = sequence,
        ).reduction()
    }
}
