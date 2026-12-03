package ai.saniou.thread.v2.compose

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.forum.PostAttachment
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
    /** The source accepts a composer poll (Discourse `[poll]` block); replies never do. */
    val supportsPollCreation: Boolean = false,
)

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

/** The persisted payload of one channel draft; attachments and polls travel with it. */
data class ComposeDraftV2(
    val title: String = "",
    val body: String = "",
    val attachment: PostAttachment? = null,
    val poll: PostPollDraft? = null,
) {
    val isEmpty: Boolean
        get() = title.isBlank() && body.isBlank() && attachment == null && poll == null
}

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
    val attachment: PostAttachment? = null,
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
            val total = uploadTotalBytes ?: return null
            if (total <= 0) return null
            val uploaded = uploadedBytes ?: return 0f
            return (uploaded.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
        }

    val uploadLabel: String
        get() {
            if (!uploading) return ""
            val fraction = uploadFraction ?: return "上传中…"
            return "上传中 ${(fraction * 100).toInt()}%"
        }

    val showsUploadProgress: Boolean
        get() = uploading && attachment != null

    val hasChannels: Boolean
        get() = channelGroups.any { it.channels.isNotEmpty() }

    val characterCount: Int
        get() = body.length

    val characterCountLabel: String
        get() = "$characterCount / ${ComposeLimitsV2.BODY_MAX_LENGTH}"

    /** True when the form holds anything worth persisting or confirming. */
    val hasDraftContent: Boolean
        get() = title.isNotBlank() || body.isNotBlank() || attachment != null || poll != null

    /** Unsaved input that a back/cancel must confirm before leaving. */
    val hasUnsavedInput: Boolean
        get() = success == null && hasDraftContent

    /** `report.pdf · 1.2 MB` for the attachment chip; null when nothing is attached. */
    val attachmentLabel: String?
        get() = attachment?.let { "${it.fileName} · ${attachmentSizeLabelV2(it.bytes.size)}" }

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
            (poll == null || poll.toDraft().isValid) &&
            (poll == null || supportsPollCreation)

    fun channel(channelId: String): ComposeChannelV2? =
        channelGroups.firstNotNullOfOrNull { group ->
            group.channels.firstOrNull { it.id == channelId }
        }

    fun groupOf(channelId: String): ComposeChannelGroupV2? =
        channelGroups.firstOrNull { group -> group.channels.any { it.id == channelId } }
}

/** Page events. Every mutation flows through [ComposeReducerV2]. */
sealed interface ComposeEventV2 {
    data class SourcesLoaded(
        val sources: List<ComposeSourceV2>,
        val preferredSourceId: String? = null,
        val preferredChannelId: String? = null,
    ) : ComposeEventV2

    data class SourcesFailed(val message: String) : ComposeEventV2

    data class SelectSource(val sourceId: String) : ComposeEventV2

    data class ChannelsLoaded(
        val sourceId: String,
        val groups: List<ComposeChannelGroupV2>,
    ) : ComposeEventV2

    data class ChannelsFailed(val sourceId: String, val message: String) : ComposeEventV2

    data class SelectChannel(val channelId: String) : ComposeEventV2

    data object RefreshChannels : ComposeEventV2

    data class TitleChanged(val title: String) : ComposeEventV2

    data class BodyChanged(val body: String) : ComposeEventV2

    /** Rendered preview toggle; never mutates the draft text, attachment or poll. */
    data object TogglePreview : ComposeEventV2

    /** Adds an empty poll or removes the poll entirely. */
    data object TogglePoll : ComposeEventV2

    data class PollQuestionChanged(val question: String) : ComposeEventV2

    data class PollOptionChanged(val index: Int, val text: String) : ComposeEventV2

    data object PollOptionAdded : ComposeEventV2

    data class PollOptionRemoved(val index: Int) : ComposeEventV2

    data class PollMultipleChoiceChanged(val multiple: Boolean) : ComposeEventV2

    /** Days until close; null keeps the poll open indefinitely. */
    data class PollDurationChanged(val days: Int?) : ComposeEventV2

    /** A stored draft for the current source/channel; only applied while the form is blank. */
    data class DraftLoaded(
        val sourceId: String,
        val channelId: String,
        val draft: ComposeDraftV2,
    ) : ComposeEventV2

    data object DraftSaveStarted : ComposeEventV2

    data object DraftSaved : ComposeEventV2

    data class DraftSaveFailed(val message: String) : ComposeEventV2

    /** Explicit "清除草稿": clears the form and deletes the persisted copy. */
    data object ClearDraft : ComposeEventV2

    data object PickAttachment : ComposeEventV2

    data class AttachmentPicked(val attachment: PostAttachment) : ComposeEventV2

    data object AttachmentRemoved : ComposeEventV2

    data class AttachmentPickFailed(val message: String) : ComposeEventV2

    data object Submit : ComposeEventV2

    /** Real upload byte progress; ignored when it belongs to an older submit attempt. */
    data class AttachmentUploadProgress(
        val attemptId: Long,
        val uploadedBytes: Long,
        val totalBytes: Long,
    ) : ComposeEventV2

    /** [attemptId] 0 is a legacy/test event and applies to the current attempt. */
    data class SubmitSucceeded(
        val result: ComposeResultV2,
        val attemptId: Long = 0,
    ) : ComposeEventV2

    data class SubmitFailed(
        val message: String,
        val attemptId: Long = 0,
    ) : ComposeEventV2

    /** Back/cancel intent: asks for confirmation when there is unsaved input. */
    data object CancelRequested : ComposeEventV2

    data object DiscardConfirmed : ComposeEventV2

    data object DiscardDismissed : ComposeEventV2

    /** Retry the failed read: sources when the catalog is empty, channels otherwise. */
    data object Retry : ComposeEventV2
}

/** One-shot side effects executed by [ComposeStoreV2]; the reducer stays pure. */
sealed interface ComposeEffectV2 {
    data object LoadSources : ComposeEffectV2

    data class LoadChannels(val sourceId: String) : ComposeEffectV2

    data class RefreshChannels(val sourceId: String) : ComposeEffectV2

    data class Submit(
        val sourceId: String,
        val channelId: String,
        val title: String,
        val body: String,
        val attachment: PostAttachment? = null,
        val poll: PostPollDraft? = null,
    ) : ComposeEffectV2

    /** Debounced by the store (800 ms); an empty payload discards the stored copy. */
    data class PersistDraft(
        val sourceId: String,
        val channelId: String,
        val draft: ComposeDraftV2,
    ) : ComposeEffectV2

    data class DiscardDraft(
        val sourceId: String,
        val channelId: String,
    ) : ComposeEffectV2

    data object PickAttachment : ComposeEffectV2

    /** Success: the host opens the created topic (or goes back when [result] has no id). */
    data class Finished(val result: ComposeResultV2) : ComposeEffectV2

    /** Cancel/discard: the host pops the Compose route. */
    data object Cancelled : ComposeEffectV2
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

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class ComposeReductionV2(
    val state: ComposeStateV2,
    val effects: List<ComposeEffectV2> = emptyList(),
)
