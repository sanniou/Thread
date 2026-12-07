package ai.saniou.thread.v2.compose

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.domain.model.forum.PollChartType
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
    /** Minimum choices (multiple-choice only); null leaves the server default. */
    val minSelections: Int? = null,
    /** Maximum choices (multiple-choice only); null leaves the server default. */
    val maxSelections: Int? = null,
    val chartType: PollChartType? = null,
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
        minSelections = minSelections.takeIf { multiple },
        maxSelections = maxSelections.takeIf { multiple },
        chartType = chartType,
    )
}

/** Restores the builder from a stored (or already sent) poll. */
fun PostPollDraft.toComposerPollV2(): ComposePollV2 = ComposePollV2(
    question = question,
    options = options,
    multiple = multiple,
    durationDays = durationDays,
    minSelections = minSelections,
    maxSelections = maxSelections,
    chartType = chartType,
)

/** Field limits the server does not publish: the title width and the poll option width. */
object ComposeLimitsV2 {
    /** A title is a heading, not a post; 120 is the presentation cap both surfaces share. */
    const val TITLE_MAX_LENGTH: Int = 120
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
    /** Per-post watermark toggle; only rendered where the source declares one. */
    val water: Boolean = false,
    /** Per-post 原图 choice; only rendered where the source's upload form has `saveOrigin`. */
    val original: Boolean = false,
    /** Optional anonymous display name; empty means "post as the signed-in account". */
    val authorName: String = "",
    /** Dock/page expanded to full height without losing the buffer. */
    val fullscreen: Boolean = false,
    /** The one-time risk notice is on screen (Tieba). */
    val warningOpen: Boolean = false,
    /** The reader confirmed the notice for this composer session. */
    val warningAcknowledged: Boolean = false,
    /** Phrase library loaded from the local store; built-ins are always present. */
    val phrases: ComposerPhraseLibraryV2 = ComposerPhraseLibraryV2.Default,
    /** `@` autocomplete results for the open token. */
    val people: List<ComposerPersonV2> = emptyList(),
    val peopleQuery: String = "",
    /** `#` autocomplete results for the open token. */
    val tagSuggestions: List<String> = emptyList(),
    val tagQuery: String = "",
    /** Stored channel drafts listed by the draft manager. */
    val draftRecords: List<ComposeDraftRecordV2> = emptyList(),
    val draftListOpen: Boolean = false,
    val draftListLoading: Boolean = false,
    val draftListError: String? = null,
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

    fun supportsAttachments(): Boolean =
        selectedSource?.supportsAttachments == true && attachmentLimit > 0

    fun supportsMedia(): Boolean = selectedSource?.supportsMedia == true

    val supportsWatermark: Boolean get() = selectedSource?.supportsWatermark == true

    /** 原图 exists only where the upload form carries the field. */
    val supportsOriginalImage: Boolean get() = selectedSource?.supportsOriginalImage == true

    val supportsAnonymousAuthor: Boolean get() = selectedSource?.supportsAnonymousAuthor == true

    val supportsMedia: Boolean get() = selectedSource?.supportsMedia == true

    val supportsDice: Boolean get() = selectedSource?.supportsDice == true

    val requiresPostWarning: Boolean get() = selectedSource?.requiresPostWarning == true

    /** Body ceiling the source declares; null means no client-enforced maximum. */
    val bodyLimit: Int? get() = selectedSource?.maxPostLength

    val bodyMinLength: Int get() = selectedSource?.minPostLength ?: 0

    /** Every tool the current source may show; the rail and quick panel read this. */
    val toolAvailability: ComposerToolAvailabilityV2
        get() = selectedSource?.let { source ->
            ComposerToolAvailabilityV2(
                markdown = source.markup == ComposerMarkup.Markdown,
                emoticonTokens = source.supportsEmoticonTokens,
                mention = source.supportsMentions,
                hashtag = source.supportsHashtags,
                phrases = true,
                dice = source.supportsDice,
                attachment = source.attachmentLimit > 0,
                media = source.supportsMedia,
                poll = source.supportsPollCreation,
                preview = true,
                fullscreen = true,
                drafts = true,
                warning = source.requiresPostWarning,
                watermark = source.supportsWatermark,
                originalImage = source.supportsOriginalImage,
                author = source.supportsAnonymousAuthor,
            )
        } ?: ComposerToolAvailabilityV2(phrases = false)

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

    /**
     * Counter text. A source that declares a limit shows `n / max`; one that does not shows
     * the plain count instead of a page-invented denominator (`composer.charCount`).
     */
    val characterCountLabel: String
        get() = bodyLimit?.let { "$characterCount / $it" } ?: "$characterCount 字"

    val overLimit: Boolean
        get() = bodyLimit?.let { characterCount > it } == true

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
            body.length >= bodyMinLength &&
            (!requiresTitle || title.isNotBlank()) &&
            (bodyLimit?.let { body.length <= it } ?: true) &&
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
