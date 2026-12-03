package ai.saniou.thread.v2.compose

import ai.saniou.coreui.v2.theme.ThreadSourceV2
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
) {
    val isValid: Boolean
        get() = source == null && channel == null && title == null && body == null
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

/** Honest draft status: this surface does not persist drafts yet (see wiring report). */
enum class ComposeDraftStatusV2 { Untouched, Unsaved, Submitting, Submitted }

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

    val hasChannels: Boolean
        get() = channelGroups.any { it.channels.isNotEmpty() }

    val characterCount: Int
        get() = body.length

    val characterCountLabel: String
        get() = "$characterCount / ${ComposeLimitsV2.BODY_MAX_LENGTH}"

    /** Unsaved input that a back/cancel must confirm before discarding. */
    val hasUnsavedInput: Boolean
        get() = success == null && (title.isNotBlank() || body.isNotBlank())

    /** Submit needs a capable source, a channel, a body and a title when required. */
    val canSubmit: Boolean
        get() = !submitting &&
            success == null &&
            selectedSource?.supportsTopicCreation == true &&
            selectedChannelId != null &&
            body.isNotBlank() &&
            (!requiresTitle || title.isNotBlank()) &&
            body.length <= ComposeLimitsV2.BODY_MAX_LENGTH &&
            title.length <= ComposeLimitsV2.TITLE_MAX_LENGTH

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

    data object Submit : ComposeEventV2

    data class SubmitSucceeded(val result: ComposeResultV2) : ComposeEventV2

    data class SubmitFailed(val message: String) : ComposeEventV2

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
    ) : ComposeEffectV2

    /** Success: the host opens the created topic (or goes back when [result] has no id). */
    data class Finished(val result: ComposeResultV2) : ComposeEffectV2

    /** Cancel/discard: the host pops the Compose route. */
    data object Cancelled : ComposeEffectV2
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class ComposeReductionV2(
    val state: ComposeStateV2,
    val effects: List<ComposeEffectV2> = emptyList(),
)
