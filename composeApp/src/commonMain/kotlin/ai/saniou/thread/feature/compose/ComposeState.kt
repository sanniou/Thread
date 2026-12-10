package ai.saniou.thread.feature.compose

import ai.saniou.coreui.components.theme.ThreadSource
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
data class ComposeValidation(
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
data class MentionValidation(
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
data class ComposeResult(
    val topicId: String? = null,
    val postId: String? = null,
    val message: String? = null,
    val sourceId: String = "",
)

/** Channel catalog phase for the selected source. */
enum class ComposeChannelsPhase { Idle, Loading, Refreshing, Ready, Error }

/**
 * Honest draft status. Drafts are persisted through [ComposeDependencies] only when a
 * host supplies a store; without one the surface stays [Untouched]/[Unsaved] and never
 * claims a save that did not happen.
 */
enum class ComposeDraftStatus { Untouched, Unsaved, Saving, Saved, Error, Conflict, Submitting, Submitted }

/**
 * A 409 on the server draft: the version this client tried to write is stale.
 *
 * [base] is the last version this session synced with the server; null means the session
 * never saw it and the dialog must not pretend to know it. [canForce] is the connector's
 * own answer to "can I overwrite the server draft", not the page's guess.
 */
@Immutable
data class ComposeDraftConflict(
    val base: ComposeDraft? = null,
    val local: ComposeDraft = ComposeDraft(),
    val remote: ComposeDraft = ComposeDraft(),
    val remoteSequence: Int = 0,
    val canForce: Boolean = false,
) {
    /**
     * Field-level merge needs all three versions. Without [base] there is no way to tell
     * an untouched field from an edited one, so merging would silently replace the local
     * text: only 保留本地 / 用服务器版本 are honest then.
     */
    val canMerge: Boolean
        get() = canForce && base != null
}

/**
 * Poll editor state. Null on [ComposeState.poll] means "no poll"; an existing value
 * keeps its options while the user edits so switching preview never loses input.
 */
@Immutable
data class ComposePoll(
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
fun PostPollDraft.toComposerPoll(): ComposePoll = ComposePoll(
    question = question,
    options = options,
    multiple = multiple,
    durationDays = durationDays,
    minSelections = minSelections,
    maxSelections = maxSelections,
    chartType = chartType,
)

/** Field limits the server does not publish: the title width and the poll option width. */
object ComposeLimits {
    /** A title is a heading, not a post; 120 is the presentation cap both surfaces share. */
    const val TITLE_MAX_LENGTH: Int = 120
}

/**
 * The single immutable state of the Compose surface.
 *
 * Every derived value the page renders is computed here so the page holds no
 * business rules: title visibility follows the selected source, submit eligibility
 * follows the capability gate plus the text fields, and the dirty flag drives the
 * unsaved-changes confirm.
 */
@Immutable
data class ComposeState(
    val sources: List<ComposeSource> = emptyList(),
    val selectedSourceId: String? = null,
    val channelGroups: List<ComposeChannelGroup> = emptyList(),
    val selectedChannelId: String? = null,
    val channelsPhase: ComposeChannelsPhase = ComposeChannelsPhase.Idle,
    val channelsError: String? = null,
    val title: String = "",
    val body: String = "",
    val submitting: Boolean = false,
    val error: String? = null,
    val validation: ComposeValidation = ComposeValidation(),
    val success: ComposeResult? = null,
    val draftStatus: ComposeDraftStatus = ComposeDraftStatus.Untouched,
    val draftError: String? = null,
    /** A stored draft found on open, offered for restore; the form stays untouched until chosen. */
    val pendingDraft: ComposeDraft? = null,
    /** Where [pendingDraft] came from; null when nothing was offered. */
    val pendingDraftOrigin: ComposeDraftOrigin? = null,
    /** A real server conflict waiting for the reader's choice; autosave is held while set. */
    val draftConflict: ComposeDraftConflict? = null,
    /** Recorded restore decision for the current stored draft (see [ComposeDraftDecision]). */
    val draftDecision: ComposeDraftDecision? = null,
    val attachments: List<ComposeAttachment> = emptyList(),
    /** Visible notice about the list: limit reached, duplicate, or a source-switch clamp. */
    val attachmentNotice: String? = null,
    val poll: ComposePoll? = null,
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
    /**
     * Per-post watermark toggle; only rendered where the source declares one.
     *
     * Starts `true` for a watermark-capable source: the reference clients default to
     * stamping (Tieba `pic_water_type=2`, NMB `water=1`).
     */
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
    val phrases: ComposerPhraseLibrary = ComposerPhraseLibrary.Default,
    /** `@` autocomplete results for the open token. */
    val people: List<ComposerPerson> = emptyList(),
    val peopleQuery: String = "",
    /** `#` autocomplete results for the open token. */
    val tagSuggestions: List<String> = emptyList(),
    val tagQuery: String = "",
    /** Stored channel drafts listed by the draft manager. */
    val draftRecords: List<ComposeDraftRecord> = emptyList(),
    val draftListOpen: Boolean = false,
    val draftListLoading: Boolean = false,
    val draftListError: String? = null,
) {
    val selectedSource: ComposeSource?
        get() = selectedSourceId?.let { id -> sources.firstOrNull { it.id == id } }

    val selectedChannel: ComposeChannel?
        get() = selectedChannelId?.let(::channel)

    val requiresTitle: Boolean
        get() = selectedSource?.requiresTitle == true

    /** The title field exists only when the selected source models a topic title. */
    val showsTitleField: Boolean
        get() = requiresTitle

    val channels: List<ComposeChannel>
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
    val toolAvailability: ComposerToolAvailability
        get() = selectedSource?.let { source ->
            ComposerToolAvailability(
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
        } ?: ComposerToolAvailability(phrases = false)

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
    val attachmentStatuses: List<ComposeAttachmentStatus>
        get() {
            if (attachments.isEmpty()) return emptyList()
            if (!uploading) {
                return attachments.map {
                    if (it.failed) ComposeAttachmentStatus.Failed else ComposeAttachmentStatus.Ready
                }
            }
            val uploaded = uploadedBytes
                ?: return attachments.map {
                    if (it.failed) ComposeAttachmentStatus.Failed
                    else ComposeAttachmentStatus.Uploading
                }
            var offset = 0L
            var activeAssigned = false
            return attachments.map { chip ->
                val end = offset + chip.attachment.bytes.size
                offset = end
                when {
                    chip.failed -> ComposeAttachmentStatus.Failed
                    uploaded >= end -> ComposeAttachmentStatus.Uploaded
                    // Uploads are sequential: the first file without all bytes sent is
                    // the one the connector is working on now, the rest wait their turn.
                    !activeAssigned -> {
                        activeAssigned = true
                        ComposeAttachmentStatus.Uploading
                    }

                    else -> ComposeAttachmentStatus.Queued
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
            "${attachments.size} 个附件 · ${attachmentSizeLabel(attachmentTotalBytes.toInt())}"
        }

    val draftStatusLabel: String
        get() = when (draftStatus) {
            ComposeDraftStatus.Untouched -> ""
            ComposeDraftStatus.Unsaved -> "草稿未保存"
            ComposeDraftStatus.Saving -> "草稿保存中…"
            ComposeDraftStatus.Saved -> "草稿已保存"
            ComposeDraftStatus.Error -> draftError?.let { "草稿保存失败：$it" } ?: "草稿保存失败"
            ComposeDraftStatus.Conflict -> "草稿冲突，等待处理"
            ComposeDraftStatus.Submitting -> "正在发布…"
            ComposeDraftStatus.Submitted -> "已发布"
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
            title.length <= ComposeLimits.TITLE_MAX_LENGTH &&
            attachments.size <= attachmentLimit &&
            attachments.none { it.failed } &&
            (poll == null || poll.toDraft().isValid) &&
            (poll == null || supportsPollCreation)

    fun channel(channelId: String): ComposeChannel? =
        channelGroups.firstNotNullOfOrNull { group ->
            group.channels.firstOrNull { it.id == channelId }
        }

    fun groupOf(channelId: String): ComposeChannelGroup? =
        channelGroups.firstOrNull { group -> group.channels.any { it.id == channelId } }
}
