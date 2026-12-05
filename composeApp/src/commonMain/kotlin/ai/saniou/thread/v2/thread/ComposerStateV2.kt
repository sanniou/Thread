package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.v2.compose.attachmentSizeLabelV2
import ai.saniou.thread.v2.dialect.ThreadDialectV2
import androidx.compose.runtime.Immutable

/** Composer lifecycle. [text] survives collapse so a drag-down never loses a draft. */
enum class DraftStatusV2 { Idle, Saving, Saved, Failed }

/**
 * The composer dock's state: reply buffer, reply targets, attachment and the two modes.
 *
 * [editingPostId] turns the dock into an in-place editor: the primary button reads 保存, the
 * effect is `EditPost` instead of `SendReply`, and the edited row is replaced locally on
 * success. The id is the presented post id (`op-<topicId>` for the original), never a
 * connector id; the adapter resolves it.
 *
 * [emojiOpen] is page state rather than a platform callback. The picker is rendered inside
 * this dock, so the reducer owns whether it is open — a dependency hook would be a default
 * `Unit` nobody supplies, which is exactly the dead button this state replaces.
 */
@Immutable
data class ComposerStateV2(
    val expanded: Boolean = false,
    val text: String = "",
    val replyToPostId: String? = null,
    val replyToName: String? = null,
    val quotePostId: String? = null,
    val quoteLabel: String? = null,
    val sending: Boolean = false,
    val draftStatus: DraftStatusV2 = DraftStatusV2.Idle,
    val error: String? = null,
    /** Picked file carried into the next reply; attachment drafts are not persisted. */
    val attachment: PostAttachment? = null,
    /** Emoji panel visibility, owned by the reducer (see the class comment). */
    val emojiOpen: Boolean = false,
    /** Post being edited in place; null means the composer is a reply box. */
    val editingPostId: String? = null,
) {
    val isEditing: Boolean get() = editingPostId != null

    fun canSend(dialect: ThreadDialectV2, locked: Boolean): Boolean {
        if (locked || !dialect.supportsComposer || sending) return false
        // Connectors accept an image-only reply; never send an entirely empty one.
        if (text.isBlank() && attachment == null) return false
        val limit = dialect.maxPostLength ?: return true
        return text.length <= limit
    }

    fun isOverLimit(dialect: ThreadDialectV2): Boolean =
        dialect.maxPostLength?.let { text.length > it } == true

    /**
     * Whether the dock's primary button is actionable in the current mode.
     *
     * Edit mode is gated on the edit capability, not the composer capability: a source can
     * accept replies while refusing an in-place rewrite. An empty edit is refused locally
     * because the server would answer with a less useful message.
     */
    fun canSubmit(dialect: ThreadDialectV2, locked: Boolean): Boolean =
        if (isEditing) {
            !locked && dialect.supportsEdit && !sending && text.isNotBlank() &&
                !isOverLimit(dialect)
        } else {
            canSend(dialect, locked)
        }

    val attachmentLabel: String?
        get() = attachment?.let { "${it.fileName} · ${attachmentSizeLabelV2(it.bytes.size)}" }
}
