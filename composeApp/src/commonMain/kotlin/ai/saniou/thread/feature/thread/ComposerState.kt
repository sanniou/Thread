package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.feature.compose.ComposeAttachment
import ai.saniou.thread.feature.compose.ComposePoll
import ai.saniou.thread.feature.compose.ComposerPerson
import ai.saniou.thread.feature.compose.ComposerPhraseLibrary
import ai.saniou.thread.feature.compose.ComposerToolAvailability
import ai.saniou.thread.feature.compose.attachmentSizeLabel
import ai.saniou.thread.feature.dialect.ThreadDialect
import androidx.compose.runtime.Immutable

/** Composer lifecycle. [text] survives collapse so a drag-down never loses a draft. */
enum class DraftStatus { Idle, Saving, Saved, Failed }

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
data class ComposerState(
    val expanded: Boolean = false,
    val text: String = "",
    /** The 楼中楼 target; null for a floor answer, which anchors on [quotePostId]. */
    val replyToPostId: String? = null,
    val replyToName: String? = null,
    /** The post/floor being answered: the anchor every connector threads by. */
    val quotePostId: String? = null,
    val quoteLabel: String? = null,
    val sending: Boolean = false,
    val draftStatus: DraftStatus = DraftStatus.Idle,
    val error: String? = null,
    /** Picked files carried into the next reply; attachment drafts are not persisted. */
    val attachments: List<ComposeAttachment> = emptyList(),
    /** Emoji panel visibility, owned by the reducer (see the class comment). */
    val emojiOpen: Boolean = false,
    /** Post being edited in place; null means the composer is a reply box. */
    val editingPostId: String? = null,
    /**
     * Per-post watermark; only forwarded where the dialect declares the field.
     *
     * A thread starts with the source's own default (`true` where supported): Tieba's
     * `pic_water_type` default is 2 and NMB's reference composer sends `water=1`.
     */
    val water: Boolean = false,
    /** Per-post 原图 upload; only forwarded where the dialect declares `saveOrigin`. */
    val original: Boolean = false,
    /** Optional anonymous display name; blank posts as the signed-in account. */
    val authorName: String = "",
    /** 悄悄话：只有服务端确认员工时才由 UI 打开，随回复上行。 */
    val whisper: Boolean = false,
    /** Inline poll for a reply where the source accepts one. */
    val poll: ComposePoll? = null,
    /** Rendered preview replaces the field; the buffer is untouched. */
    val previewOpen: Boolean = false,
    /** Full-height editor overlay; the buffer is untouched. */
    val fullscreen: Boolean = false,
    /** The one-time risk notice is on screen. */
    val warningOpen: Boolean = false,
    /** The notice was accepted for this composer session. */
    val warningAcknowledged: Boolean = false,
    /** `@` autocomplete results for the open token. */
    val people: List<ComposerPerson> = emptyList(),
    val peopleQuery: String = "",
    /** `#` autocomplete results for the open token. */
    val tagSuggestions: List<String> = emptyList(),
    val tagQuery: String = "",
    /** Phrase library loaded from the local store. */
    val phrases: ComposerPhraseLibrary = ComposerPhraseLibrary.Default,
) {
    val isEditing: Boolean get() = editingPostId != null

    /** Legacy single-file view; the list is the source of truth. */
    val attachment: PostAttachment?
        get() = attachments.singleOrNull()?.attachment

    val hasAttachments: Boolean get() = attachments.isNotEmpty()

    val failedAttachmentCount: Int get() = attachments.count { it.failed }

    /** Files one reply may carry: the dialect's ceiling, never below 1 when supported. */
    fun attachmentLimit(dialect: ThreadDialect): Int =
        if (dialect.maxAttachments > 0) dialect.maxAttachments else 0

    fun canAddAttachment(dialect: ThreadDialect): Boolean =
        !sending && attachments.size < attachmentLimit(dialect)

    fun canSend(dialect: ThreadDialect, locked: Boolean): Boolean {
        if (locked || !dialect.supportsComposer || sending) return false
        // Connectors accept an image-only reply; never send an entirely empty one.
        if (text.isBlank() && attachments.isEmpty() && poll == null) return false
        if (attachments.any { it.failed }) return false
        val pollDraft = poll?.toDraft()
        if (pollDraft != null && (!dialect.supportsPoll || !pollDraft.isValid)) return false
        val limit = dialect.maxPostLength ?: return true
        return text.length <= limit
    }

    fun isOverLimit(dialect: ThreadDialect): Boolean =
        dialect.maxPostLength?.let { text.length > it } == true

    fun isUnderMinimum(dialect: ThreadDialect): Boolean =
        dialect.minPostLength?.let { text.length < it && text.isNotBlank() } == true

    /**
     * Whether the dock's primary button is actionable in the current mode.
     *
     * Edit mode is gated on the edit capability, not the composer capability: a source can
     * accept replies while refusing an in-place rewrite. An empty edit is refused locally
     * because the server would answer with a less useful message.
     */
    fun canSubmit(dialect: ThreadDialect, locked: Boolean): Boolean =
        if (isEditing) {
            !locked && dialect.supportsEdit && !sending && text.isNotBlank() &&
                !isOverLimit(dialect)
        } else {
            canSend(dialect, locked)
        }

    /** Tools the source may show; the dock rail reads exactly this. */
    fun toolAvailability(dialect: ThreadDialect): ComposerToolAvailability =
        ComposerToolAvailability(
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
            originalImage = dialect.supportsOriginalImage,
            author = dialect.supportsAnonymousAuthor,
            whisper = dialect.supportsWhisper,
        )

    val attachmentLabel: String?
        get() = attachments.firstOrNull()?.let {
            "${it.attachment.fileName} · ${attachmentSizeLabel(it.attachment.bytes.size)}"
        }
}
