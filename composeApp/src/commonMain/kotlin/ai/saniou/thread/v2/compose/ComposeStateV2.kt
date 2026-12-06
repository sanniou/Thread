package ai.saniou.thread.v2.compose

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.forum.PostPollDraft
import androidx.compose.runtime.Immutable

/**
 * One source as the compose surface sees it.
 *
 * [requiresTitle] is a wiring hint, not a page guess: connectors that model a topic
 * with a real title (Discourse) require one, floor/timeline connectors (Tieba/NMB)
 * prepend an optional title into the body. The page only reads the resolved flag.
 */
@Immutable
data class ComposeSourceV2(
    val id: String,
    val name: String,
    val accent: ThreadSourceV2,
    /** Real capability gate: a source without it can never submit a topic here. */
    val supportsTopicCreation: Boolean = false,
    val requiresTitle: Boolean = false,
    val supportsAttachments: Boolean = false,
    /**
     * Client-side ceiling for one post. Sources that only take one file leave it at 1; the
     * composer appends up to this many and never invents a server limit it cannot read.
     */
    val maxAttachments: Int = 1,
    /** The source accepts a composer poll (Discourse `[poll]` block); replies never do. */
    val supportsPollCreation: Boolean = false,
) {
    /** Real files one post may carry: 0 when the source takes none at all. */
    val attachmentLimit: Int
        get() = if (!supportsAttachments) 0 else maxAttachments.coerceAtLeast(1)
}

/** One selectable channel. [canCreateTopic] mirrors the connector flag when it exists. */
@Immutable
data class ComposeChannelV2(
    val id: String,
    val name: String,
    val groupId: String = "",
    val groupName: String = "",
    val canCreateTopic: Boolean? = null,
)

/** One repository group (`Channel.groupName`) of selectable channels. */
@Immutable
data class ComposeChannelGroupV2(
    val id: String,
    val name: String,
    val channels: List<ComposeChannelV2>,
)

/** Field-level validation. A null field is valid; the page renders these inline. */
@Immutable
data class ComposeValidationV2(
    val source: String? = null,
    val channel: String? = null,
    val title: String? = null,
    val body: String? = null,
    val poll: String? = null,
) {
    val isValid: Boolean
        get() = source == null && channel == null && title == null && body == null && poll == null
}

/**
 * Pre-send `@mention` validation.
 *
 * [supported] is false when the selected source has no mention endpoint; the composer then
 * says nothing about mentions rather than claiming a validation it never ran.
 */
@Immutable
data class MentionValidationV2(
    val supported: Boolean = false,
    val invalid: List<String> = emptyList(),
) {
    val hasInvalid: Boolean get() = supported && invalid.isNotEmpty()
}

/**
 * What a successful submit actually returned. [topicId] is null when the connector
 * created a topic without a known topic id; the host then goes back instead of
 * opening a thread route it cannot address.
 */
@Immutable
data class ComposeResultV2(
    val topicId: String? = null,
    val postId: String? = null,
    val message: String? = null,
    val sourceId: String = "",
)

/** Channel catalog phase for the selected source. */
enum class ComposeChannelsPhaseV2 { Idle, Loading, Refreshing, Ready, Error }

/**
 * Honest draft status. Drafts are persisted through [ComposeDependenciesV2] only when a
 * host supplies a store; without one the surface stays [Untouched]/[Unsaved] and never
 * claims a save that did not happen.
 */
enum class ComposeDraftStatusV2 { Untouched, Unsaved, Saving, Saved, Error, Submitting, Submitted }

/**
 * Poll editor state. Null on [ComposeStateV2.poll] means "no poll"; an existing value
 * keeps its options while the user edits so switching preview never loses input.
 */
@Immutable
data class ComposePollV2(
    val question: String = "",
    val options: List<String> = listOf("", ""),
    val multiple: Boolean = false,
    val durationDays: Int? = null,
) {
    val canAddOption: Boolean
        get() = options.size < PostPollDraft.MAX_OPTIONS

    val canRemoveOption: Boolean
        get() = options.size > PostPollDraft.MIN_OPTIONS

    /** Trimmed payload sent to the connector once validation passes. */
    fun toDraft(): PostPollDraft = PostPollDraft(
        question = question.trim(),
        options = options.map(String::trim),
        multiple = multiple,
        durationDays = durationDays,
    )
}

/** Limits are presentation-side because no domain capability declares them yet. */
object ComposeLimitsV2 {
    const val TITLE_MAX_LENGTH: Int = 120
    const val BODY_MAX_LENGTH: Int = 20_000
}

/**
 * The single immutable state of the v2 Compose surface.
 *
 * Every derived value the page renders is computed here so the page holds no
 * business rules: title visibility follows the selected source, submit eligibility
 * follows the capability gate plus the text fields, and the dirty flag drives the
 * unsaved-changes confirm.
 */
@Immutable
data class ComposeStateV2(
    val sources: List<ComposeSourceV2> = emptyList(),
    val selectedSourceId: String? = null,
    val channelGroups: List<ComposeChannelGroupV2> = emptyList(),
    val selectedChannelId: String? = null,
    val channelsPhase: ComposeChannelsPhaseV2 = ComposeChannelsPhaseV2.Idle,
    val channelsError: String? = null,
    val title: String = "",
    val body: String = "",
    val submitting: Boolean = false,
    val error: String? = null,
    val validation: ComposeValidationV2 = ComposeValidationV2(),
    val success: ComposeResultV2? = null,
    val draftStatus: ComposeDraftStatusV2 = ComposeDraftStatusV2.Untouched,
    val draftError: String? = null,
    /** A stored draft found on open, offered for restore; the form stays untouched until chosen. */
    val pendingDraft: ComposeDraftV2? = null,
    /** Recorded restore decision for the current stored draft (see [ComposeDraftDecisionV2]). */
    val draftDecision: ComposeDraftDecisionV2? = null,
    val attachments: List<ComposeAttachmentV2> = emptyList(),
    /** Visible notice about the list: limit reached, duplicate, or a source-switch clamp. */
    val attachmentNotice: String? = null,
    val poll: ComposePollV2? = null,
    /** Rendered preview replaces the fields; the draft text/attachment/poll stay untouched. */
    val previewMode: Boolean = false,
    /** True while the attachment upload runs; submit is disabled until it settles. */
    val uploading: Boolean = false,
    val uploadedBytes: Long? = null,
    val uploadTotalBytes: Long? = null,
    /** Increments on every accepted submit; stale progress/result events carry an old id. */
    val submitAttempt: Long = 0,
    val confirmDiscard: Boolean = false,
    /** One-shot preselection requested by the shell; consumed once channels load. */
    val preferredChannelId: String? = null,
) {
    val selectedSource: ComposeSourceV2?
        get() = selectedSourceId?.let { id -> sources.firstOrNull { it.id == id } }

    val selectedChannel: ComposeChannelV2?
        get() = selectedChannelId?.let(::channel)

    val requiresTitle: Boolean
        get() = selectedSource?.requiresTitle == true

    /** The title field exists only when the selected source models a topic title. */
    val showsTitleField: Boolean
        get() = requiresTitle

    val channels: List<ComposeChannelV2>
        get() = channelGroups.flatMap { it.channels }

    /** Poll builder is a source capability, not a page preference. */
    val supportsPollCreation: Boolean
        get() = selectedSource?.supportsPollCreation == true

    /** A persisted poll from a source that cannot create one must be surfaced, not hidden. */
    val pollUnsupported: Boolean
        get() = poll != null && !supportsPollCreation

    /** Real byte fraction; null until a transport reports a content length. */
    val uploadFraction: Float?
        get() {
            if (!uploading) return null
            val uploaded = uploadedBytes ?: return null
            val total = uploadBytesTotal ?: return null
            return (uploaded.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
        }

    /** Sum of the picked file sizes: the honest denominator for multi-file progress. */
    val attachmentTotalBytes: Long
        get() = attachments.sumOf { it.attachment.bytes.size.toLong() }

    /**
     * Denominator for the aggregate bar: the sum of the picked files for a multi-file post
     * (the composer knows it exactly), otherwise the transport's own reported length, which
     * for one file is the real multipart body size.
     */
    private val uploadBytesTotal: Long?
        get() = if (attachments.size > 1) {
            attachmentTotalBytes.takeIf { it > 0 }
        } else {
            uploadTotalBytes?.takeIf { it > 0 } ?: attachmentTotalBytes.takeIf { it > 0 }
        }

    val uploadLabel: String
        get() {
            if (!uploading) return ""
            val fraction = uploadFraction ?: return "上传中…"
            return "上传中 ${(fraction * 100).toInt()}%"
        }

    val showsUploadProgress: Boolean
        get() = uploading && attachments.isNotEmpty()

    /**
     * Per-file status derived from the real aggregate byte counter. Connectors upload
     * sequentially, so a file is uploaded once its own byte range is covered, and the file
     * whose range contains the current offset is the one in flight. With no measurable bytes
     * every chip stays honestly "uploading" instead of faking an order.
     */
    val attachmentStatuses: List<ComposeAttachmentStatusV2>
        get() {
            if (attachments.isEmpty()) return emptyList()
            if (!uploading) {
                return attachments.map {
                    if (it.failed) ComposeAttachmentStatusV2.Failed else ComposeAttachmentStatusV2.Ready
                }
            }
            val uploaded = uploadedBytes
                ?: return attachments.map {
                    if (it.failed) ComposeAttachmentStatusV2.Failed
                    else ComposeAttachmentStatusV2.Uploading
                }
            var offset = 0L
            var activeAssigned = false
            return attachments.map { chip ->
                val end = offset + chip.attachment.bytes.size
                offset = end
                when {
                    chip.failed -> ComposeAttachmentStatusV2.Failed
                    uploaded >= end -> ComposeAttachmentStatusV2.Uploaded
                    // Uploads are sequential: the first file without all bytes sent is
                    // the one the connector is working on now, the rest wait their turn.
                    !activeAssigned -> {
                        activeAssigned = true
                        ComposeAttachmentStatusV2.Uploading
                    }

                    else -> ComposeAttachmentStatusV2.Queued
                }
            }
        }

    /** Files one post may carry for the selected source; 0 when it takes none. */
    val attachmentLimit: Int
        get() = selectedSource?.attachmentLimit ?: 0

    val canAddAttachment: Boolean
        get() = !submitting &&
            success == null &&
            selectedSource?.supportsAttachments == true &&
            attachments.size < attachmentLimit

    val failedAttachmentCount: Int
        get() = attachments.count { it.failed }

    val hasChannels: Boolean
        get() = channelGroups.any { it.channels.isNotEmpty() }

    val characterCount: Int
        get() = body.length

    val characterCountLabel: String
        get() = "$characterCount / ${ComposeLimitsV2.BODY_MAX_LENGTH}"

    /** True when the form holds anything worth persisting or confirming. */
    val hasDraftContent: Boolean
        get() = title.isNotBlank() || body.isNotBlank() || attachments.isNotEmpty() || poll != null

    /** Unsaved input that a back/cancel must confirm before leaving. */
    val hasUnsavedInput: Boolean
        get() = success == null && hasDraftContent

    /** `2 个附件 · 3.4 MB`; null when nothing is attached. */
    val attachmentSummaryLabel: String?
        get() = if (attachments.isEmpty()) {
            null
        } else {
            "${attachments.size} 个附件 · ${attachmentSizeLabelV2(attachmentTotalBytes.toInt())}"
        }

    val draftStatusLabel: String
        get() = when (draftStatus) {
            ComposeDraftStatusV2.Untouched -> ""
            ComposeDraftStatusV2.Unsaved -> "草稿未保存"
            ComposeDraftStatusV2.Saving -> "草稿保存中…"
            ComposeDraftStatusV2.Saved -> "草稿已保存"
            ComposeDraftStatusV2.Error -> draftError?.let { "草稿保存失败：$it" } ?: "草稿保存失败"
            ComposeDraftStatusV2.Submitting -> "正在发布…"
            ComposeDraftStatusV2.Submitted -> "已发布"
        }

    /** Submit needs a capable source, a channel, a body, a title when required and a valid poll. */
    val canSubmit: Boolean
        get() = !submitting &&
            !uploading &&
            success == null &&
            selectedSource?.supportsTopicCreation == true &&
            selectedChannelId != null &&
            body.isNotBlank() &&
            (!requiresTitle || title.isNotBlank()) &&
            body.length <= ComposeLimitsV2.BODY_MAX_LENGTH &&
            title.length <= ComposeLimitsV2.TITLE_MAX_LENGTH &&
            attachments.size <= attachmentLimit &&
            attachments.none { it.failed } &&
            (poll == null || poll.toDraft().isValid) &&
            (poll == null || supportsPollCreation)

    fun channel(channelId: String): ComposeChannelV2? =
        channelGroups.firstNotNullOfOrNull { group ->
            group.channels.firstOrNull { it.id == channelId }
        }

    fun groupOf(channelId: String): ComposeChannelGroupV2? =
        channelGroups.firstOrNull { group -> group.channels.any { it.id == channelId } }
}
