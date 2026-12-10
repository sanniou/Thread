package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import androidx.compose.runtime.Immutable

/**
 * What the composer sends; quote/reply targets are ids, never UI models.
 *
 * [replyToPostId] is a 楼中楼 target only (Tieba `sub_post_id`); answering a floor puts that floor
 * in [quotePostId] together with the label the chip shows, so the two are never the same kind of
 * id and no connector has to guess which one it received.
 */
@Immutable
data class ReplyDraft(
    val topicId: String,
    val sourceId: String,
    val text: String,
    /**
     * The nested 楼中楼 target, and *only* that: a floor answer travels in [quotePostId].
     * Connectors must thread it (Tieba `sub_post_id`) or refuse — never post it unanchored.
     */
    val replyToPostId: String? = null,
    /** The post/floor being answered or quoted: Tieba `quote_id`, Discourse floor, NMB `>>No.x`. */
    val quotePostId: String? = null,
    /** Ordered files; the adapter uploads them sequentially. */
    val attachments: List<PostAttachment> = emptyList(),
    /** Per-post watermark forwarded to `PostDraft.water`. */
    val water: Boolean = false,
    /** Per-post 原图 forwarded to `PostDraft.original` (Tieba `saveOrigin`). */
    val original: Boolean = false,
    /** Anonymous display name, blank for the signed-in account. */
    val authorName: String = "",
    /** Optional reply poll (Discourse accepts one; gated by the dialect). */
    val poll: PostPollDraft? = null,
    /** 悄悄话：仅员工可选，服务端再校 `can_create_whisper?`。 */
    val whisper: Boolean = false,
) {
    /** Legacy single-file view. */
    val attachment: PostAttachment? get() = attachments.singleOrNull()
}
