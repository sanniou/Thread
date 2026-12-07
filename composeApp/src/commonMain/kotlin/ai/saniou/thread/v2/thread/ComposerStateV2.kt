package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.v2.compose.ComposeAttachmentV2
import ai.saniou.thread.v2.compose.ComposePollV2
import ai.saniou.thread.v2.compose.ComposerPersonV2
import ai.saniou.thread.v2.compose.ComposerPhraseLibraryV2
import ai.saniou.thread.v2.compose.ComposerToolAvailabilityV2
import ai.saniou.thread.v2.compose.attachmentSizeLabelV2
import ai.saniou.thread.v2.dialect.ThreadDialectV2
import androidx.compose.runtime.Immutable

/** Composer lifecycle. [text] survives collapse so a drag-down never loses a draft. */
enum class DraftStatusV2 { Idle, Saving, Saved, Failed }

/**
 * The composer dock's state: reply buffer, reply targets, attachments and the two modes.
 *
 * [editingPostId] turns the dock into an in-place editor: the primary button reads 保存, the
 * effect is `EditPost` instead of `SendReply`, and the edited row is replaced locally on
 * success. The id is the presented post id (`op-<topicId>` for the original), never a
 * connector id; the adapter resolves it.
 *
 * [emojiOpen] is page state rather than a platform callback. The picker is rendered inside
 * this dock, so the reducer owns whether it is open — a dependency hook would be a default
 * `Unit` nobody supplies, which is exactly the dead button this state replaces.
 *
 * [attachments] replaces the old single file: the dock now mirrors the new-topic list, with
 * one failed flag per chip so a retry is attributed to the file the attempt stopped in.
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
    /** Picked files carried into the next reply; attachment drafts are not persisted. */
    val attachments: List<ComposeAttachmentV2> = emptyList(),
    /** Emoji panel visibility, owned by the reducer (see the class comment). */
    val emojiOpen: Boolean = false,
    /** Post being edited in place; null means the composer is a reply box. */
    val editingPostId: String? = null,
    /** Per-post watermark; only forwarded where the dialect declares the field. */
    val water: Boolean = false,
    /** Optional anonymous display name; blank posts as the signed-in account. */
    val authorName: String = "",
    /** Inline poll for a reply where the source accepts one. */
    val poll: ComposePollV2? = null,
    /** Rendered preview replaces the field; the buffer is untouched. */
    val previewOpen: Boolean = false,
    /** Full-height editor overlay; the buffer is untouched. */
    val fullscreen: Boolean = false,
    /** The one-time risk notice is on screen. */
    val warningOpen: Boolean = false,
    /** The notice was accepted for this composer session. */
    val warningAcknowledged: Boolean = false,
    /** `@` autocomplete results for the open token. */
    val people: List<ComposerPersonV2> = emptyList(),
    val peopleQuery: String = "",
    /** `#` autocomplete results for the open token. */
    val tagSuggestions: List<String> = emptyList(),
    val tagQuery: String = "",
    /** Phrase library loaded from the local store. */
    val phrases: ComposerPhraseLibraryV2 = ComposerPhraseLibraryV2.Default,
) {
    val isEditing: Boolean get() = editingPostId != null

    /** Legacy single-file view; the list is the source of truth. */
    val attachment: PostAttachment?
        get() = attachments.singleOrNull()?.attachment

    val hasAttachments: Boolean get() = attachments.isNotEmpty()

    val failedAttachmentCount: Int get() = attachments.count { it.failed }

    /** Files one reply may carry: the dialect's ceiling, never below 1 when supported. */
    fun attachmentLimit(dialect: ThreadDialectV2): Int =
        if (dialect.maxAttachments > 0) dialect.maxAttachments else 0

    fun canAddAttachment(dialect: ThreadDialectV2): Boolean =
        !sending && attachments.size < attachmentLimit(dialect)

    fun canSend(dialect: ThreadDialectV2, locked: Boolean): Boolean {
        if (locked || !dialect.supportsComposer || sending) return false
        // Connectors accept an image-only reply; never send an entirely empty one.
        if (text.isBlank() && attachments.isEmpty() && poll == null) return false
        if (attachments.any { it.failed }) return false
        val pollDraft = poll?.toDraft()
        if (pollDraft != null && (!dialect.supportsPoll || !pollDraft.isValid)) return false
        val limit = dialect.maxPostLength ?: return true
        return text.length <= limit
    }

    fun isOverLimit(dialect: ThreadDialectV2): Boolean =
        dialect.maxPostLength?.let { text.length > it } == true

    fun isUnderMinimum(dialect: ThreadDialectV2): Boolean =
        dialect.minPostLength?.let { text.length < it && text.isNotBlank() } == true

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

    /** Tools the source may show; the dock rail reads exactly this. */
    fun toolAvailability(dialect: ThreadDialectV2): ComposerToolAvailabilityV2 =
        ComposerToolAvailabilityV2(
            markdown = dialect.composerMarkup == ComposerMarkup.Markdown,
            emoticonTokens = dialect.supportsEmoticonTokens,
            mention = dialect.supportsMentions,
            hashtag = dialect.supportsHashtags,
            phrases = true,
            dice = dialect.supportsDice,
            attachment = dialect.maxAttachments > 0,
            media = dialect.supportsMediaAttachments,
            poll = dialect.supportsPoll,
            preview = true,
            fullscreen = true,
            drafts = false,
            warning = dialect.requiresPostWarning,
            watermark = dialect.supportsWatermark,
            author = dialect.supportsAnonymousAuthor,
        )

    val attachmentLabel: String?
        get() = attachments.firstOrNull()?.let {
            "${it.attachment.fileName} · ${attachmentSizeLabelV2(it.attachment.bytes.size)}"
        }
}
