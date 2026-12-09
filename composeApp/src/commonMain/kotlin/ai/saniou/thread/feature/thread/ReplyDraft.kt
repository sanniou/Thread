package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import androidx.compose.runtime.Immutable

/** What the composer sends; quote/reply targets are ids, never UI models. */
@Immutable
data class ReplyDraft(
    val topicId: String,
    val sourceId: String,
    val text: String,
    val replyToPostId: String? = null,
    val quotePostId: String? = null,
    /** Ordered files; the adapter uploads them sequentially. */
    val attachments: List<PostAttachment> = emptyList(),
    /** Per-post watermark forwarded to `PostDraft.water`. */
    val water: Boolean = false,
    /** Anonymous display name, blank for the signed-in account. */
    val authorName: String = "",
    /** Optional reply poll (Discourse accepts one; gated by the dialect). */
    val poll: PostPollDraft? = null,
) {
    /** Legacy single-file view. */
    val attachment: PostAttachment? get() = attachments.singleOrNull()
}
