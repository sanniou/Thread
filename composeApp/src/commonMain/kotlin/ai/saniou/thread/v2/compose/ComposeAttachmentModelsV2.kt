package ai.saniou.thread.v2.compose

import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostPollDraft
import androidx.compose.runtime.Immutable

/** The persisted payload of one channel draft; attachments and polls travel with it. */
data class ComposeDraftV2(
    val title: String = "",
    val body: String = "",
    val attachments: List<PostAttachment> = emptyList(),
    val poll: PostPollDraft? = null,
    /** Per-post watermark choice; restored with the draft, like the text. */
    val water: Boolean = false,
    /** Per-post 原图 choice; restored with the draft, like the text. */
    val original: Boolean = false,
    /** Anonymous display name, if the source takes one. */
    val authorName: String = "",
) {
    val isEmpty: Boolean
        get() = title.isBlank() &&
            body.isBlank() &&
            attachments.isEmpty() &&
            poll == null &&
            authorName.isBlank()
}

/** One picked file plus the sticky failure flag of the last submit attempt. */
@Immutable
data class ComposeAttachmentV2(
    val attachment: PostAttachment,
    /**
     * The last submit attempt failed while this file was in flight. The chip stays visible
     * and blocks submit until it is retried or removed — a silent drop is never an option.
     */
    val failed: Boolean = false,
) {
    /** Stable identity for the list key: name + byte length (the duplicate guard compares bytes). */
    val key: String get() = "${attachment.fileName}#${attachment.bytes.size}"

    val label: String get() = "${attachment.fileName} · ${attachmentSizeLabelV2(attachment.bytes.size)}"
}

/**
 * Per-file upload state. [Queued], [Uploading] and [Uploaded] are derived from the real
 * aggregate byte counter while a submit runs; [Failed] is sticky after a failed attempt.
 */
enum class ComposeAttachmentStatusV2 { Ready, Queued, Uploading, Uploaded, Failed }

/** What happened to a stored draft the composer found on open. */
enum class ComposeDraftDecisionV2 {
    /** A stored draft is on screen as a prompt; the user has not chosen yet. */
    Pending,

    /** The user restored it. */
    Restored,

    /** The user discarded it; the stored copy was deleted. */
    Discarded,

    /** The user typed before choosing; the typed text kept the field and the draft was superseded. */
    SupersededByEdit,

    /** The draft arrived while the form already had input; nothing was overwritten. */
    KeptCurrentInput,
}

/** Compact byte label for the attachment chip; matches the picker's 20 MiB ceiling. */
internal fun attachmentSizeLabelV2(bytes: Int): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> {
        val tenths = bytes * 10L / (1024L * 1024L)
        "${tenths / 10}.${tenths % 10} MB"
    }
}
