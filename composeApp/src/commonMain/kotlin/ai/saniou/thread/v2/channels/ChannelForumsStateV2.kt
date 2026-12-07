package ai.saniou.thread.v2.channels

import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.source.ChannelNotifyLevel
import ai.saniou.thread.domain.source.ChannelRoster
import ai.saniou.thread.domain.source.ChannelSignBatchResult
import ai.saniou.thread.domain.source.ChannelSignResult
import ai.saniou.thread.domain.source.ChannelSignProgress
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.domain.source.ChannelClassify
import ai.saniou.thread.domain.source.ChannelBrowseMeta
import androidx.compose.runtime.Immutable

/** The reader's local channel preferences, as the store loads them per source. */
@Immutable
data class ChannelPreferencesV2(
    val pinnedChannelIds: Set<String> = emptySet(),
    /** Per-channel persisted ordering; the key is the channel id inside this one source. */
    val sorts: Map<String, ChannelTopicSort> = emptyMap(),
)

/** Lifecycle shared by the forum-family sheets (rules / roster / notify level). */
enum class ChannelSheetPhaseV2 { Idle, Loading, Ready, Error }

enum class ChannelSignPhaseV2 { Idle, Signing }

/** Open 版规 sheet; non-null exactly when the sheet is on screen. */
@Immutable
data class ChannelRulesSheetV2(
    val channelId: String,
    val phase: ChannelSheetPhaseV2 = ChannelSheetPhaseV2.Loading,
    val detail: ForumRuleDetail? = null,
    val error: String? = null,
)

/** Open 吧务 roster sheet. */
@Immutable
data class ChannelRosterSheetV2(
    val channelId: String,
    val phase: ChannelSheetPhaseV2 = ChannelSheetPhaseV2.Loading,
    val roster: ChannelRoster? = null,
    val error: String? = null,
)

/** Open subscription-level sheet; [pendingLevelId] marks a write in flight. */
@Immutable
data class ChannelNotifySheetV2(
    val channelId: String,
    val phase: ChannelSheetPhaseV2 = ChannelSheetPhaseV2.Loading,
    val level: ChannelNotifyLevel? = null,
    val pendingLevelId: Int? = null,
    val error: String? = null,
)

enum class ChannelBatchSignPhaseV2 { Idle, Running, Done, Error }

/** One-key sign job; the sheet exists only while the job or its result does. */
@Immutable
data class ChannelBatchSignSheetV2(
    val phase: ChannelBatchSignPhaseV2 = ChannelBatchSignPhaseV2.Idle,
    val slowMode: Boolean = true,
    val progress: ChannelSignProgress? = null,
    val result: ChannelSignBatchResult? = null,
    val error: String? = null,
)

/**
 * Forum-family state carried by the Channels page: the browse axes (sort/essence), the sign
 * state, the pinned ids and the sheets.
 *
 * It lives in its own type so [ChannelStateV2] stays the page's core list state; the reducer
 * that mutates it is [ChannelForumReducerV2], and every network read is a
 * [ChannelForumEffectV2].
 */
@Immutable
data class ChannelForumsStateV2(
    /** Source the loaded [pinnedChannelIds]/[sorts] belong to. */
    val preferencesSourceId: String? = null,
    val pinnedChannelIds: Set<String> = emptySet(),
    val sorts: Map<String, ChannelTopicSort> = emptyMap(),
    /** Ordering sent by the next topic read; persisted per channel. */
    val sort: ChannelTopicSort = ChannelTopicSort.ReplyTime,
    /** Selected essence bucket; null means the whole forum. */
    val classifyId: String? = null,
    /** Essence buckets the source's own forum payload reported. */
    val classifies: List<ChannelClassify> = emptyList(),
    /** Sign state from the forum payload; null when the source did not report it. */
    val signedIn: Boolean? = null,
    val signStreakDays: Int? = null,
    val signPhase: ChannelSignPhaseV2 = ChannelSignPhaseV2.Idle,
    val rules: ChannelRulesSheetV2? = null,
    val roster: ChannelRosterSheetV2? = null,
    val notify: ChannelNotifySheetV2? = null,
    val batchSign: ChannelBatchSignSheetV2? = null,
) {
    val isRulesOpen: Boolean get() = rules != null
    val isRosterOpen: Boolean get() = roster != null
    val isNotifyOpen: Boolean get() = notify != null
    val isBatchSignOpen: Boolean get() = batchSign != null

    fun isPinned(channelId: String): Boolean = channelId in pinnedChannelIds

    /** Selected ordering for [channelId], falling back to the source's default. */
    fun sortFor(channelId: String): ChannelTopicSort =
        sorts[channelId] ?: ChannelTopicSort.ReplyTime

    /** A new channel starts on its own persisted ordering and drops the previous filters. */
    fun forChannelSelection(channelId: String): ChannelForumsStateV2 = copy(
        sort = sortFor(channelId),
        classifyId = null,
        classifies = emptyList(),
        signedIn = null,
        signStreakDays = null,
        signPhase = ChannelSignPhaseV2.Idle,
        rules = null,
        roster = null,
        notify = null,
        batchSign = null,
    )

    fun withPreferences(sourceId: String, preferences: ChannelPreferencesV2): ChannelForumsStateV2 =
        copy(
            preferencesSourceId = sourceId,
            pinnedChannelIds = preferences.pinnedChannelIds,
            sorts = preferences.sorts,
        )
}

/** Forum-family events. Kept apart so the core list reducer stays readable. */
sealed interface ChannelForumEventV2 : ChannelEventV2 {
    data class SetSort(val sort: ChannelTopicSort) : ChannelForumEventV2

    /** null selects 「全部」. */
    data class SetClassify(val classifyId: String?) : ChannelForumEventV2

    data class MetaLoaded(val channelId: String, val meta: ChannelBrowseMeta) : ChannelForumEventV2

    data class PreferencesLoaded(
        val sourceId: String,
        val preferences: ChannelPreferencesV2,
    ) : ChannelForumEventV2

    /**
     * A local pin/sort write did not land.
     *
     * The optimistic chip is not the truth any more: the store dispatches this, then re-reads
     * the persisted preferences so the page stops showing a pin that was never saved. The
     * message goes through the page's own banner, which is where every other forum failure
     * already lands.
     */
    data class PreferencesSaveFailed(val message: String) : ChannelForumEventV2

    /** Dismiss of the preference banner (pin/sort write failure). */
    data object DismissPreferencesError : ChannelForumEventV2

    data object OpenRules : ChannelForumEventV2
    data object CloseRules : ChannelForumEventV2
    data object RetryRules : ChannelForumEventV2
    data class RulesLoaded(val channelId: String, val detail: ForumRuleDetail) : ChannelForumEventV2
    data class RulesFailed(val channelId: String, val message: String) : ChannelForumEventV2

    data object OpenRoster : ChannelForumEventV2
    data object CloseRoster : ChannelForumEventV2
    data object RetryRoster : ChannelForumEventV2
    data class RosterLoaded(val channelId: String, val roster: ChannelRoster) : ChannelForumEventV2
    data class RosterFailed(val channelId: String, val message: String) : ChannelForumEventV2

    data object OpenNotifyLevel : ChannelForumEventV2
    data object CloseNotifyLevel : ChannelForumEventV2
    data object RetryNotifyLevel : ChannelForumEventV2
    data class NotifyLevelLoaded(
        val channelId: String,
        val level: ChannelNotifyLevel,
    ) : ChannelForumEventV2
    data class NotifyLevelFailed(val channelId: String, val message: String) : ChannelForumEventV2
    data class SelectNotifyLevel(val levelId: Int) : ChannelForumEventV2
    data class NotifyLevelSaved(
        val channelId: String,
        val level: ChannelNotifyLevel,
    ) : ChannelForumEventV2
    data class NotifyLevelSaveFailed(val message: String) : ChannelForumEventV2

    data object SignChannel : ChannelForumEventV2
    data class SignFinished(val result: ChannelSignResult) : ChannelForumEventV2
    data class SignFailed(val message: String) : ChannelForumEventV2

    data object OpenBatchSign : ChannelForumEventV2
    data object CloseBatchSign : ChannelForumEventV2
    data object ToggleBatchSlowMode : ChannelForumEventV2
    data object StartBatchSign : ChannelForumEventV2
    data class BatchSignProgressEvent(val progress: ChannelSignProgress) : ChannelForumEventV2
    data class BatchSignFinished(val result: ChannelSignBatchResult) : ChannelForumEventV2
    data class BatchSignFailed(val message: String) : ChannelForumEventV2

    data class TogglePin(val channelId: String) : ChannelForumEventV2
}

/** Forum-family side effects executed by [ChannelStoreV2]. */
sealed interface ChannelForumEffectV2 : ChannelEffectV2 {
    data class LoadRules(val sourceId: String, val channelId: String) : ChannelForumEffectV2
    data class LoadRoster(val sourceId: String, val channelId: String) : ChannelForumEffectV2
    data class LoadNotifyLevel(val sourceId: String, val channelId: String) : ChannelForumEffectV2
    data class SaveNotifyLevel(
        val sourceId: String,
        val channelId: String,
        val levelId: Int,
    ) : ChannelForumEffectV2
    data class SignOne(
        val sourceId: String,
        val channelId: String,
        val channelName: String,
    ) : ChannelForumEffectV2
    data class SignAll(val sourceId: String, val slowMode: Boolean) : ChannelForumEffectV2
    data class PersistSort(
        val sourceId: String,
        val channelId: String,
        val sort: ChannelTopicSort,
    ) : ChannelForumEffectV2
    data class PersistPin(
        val sourceId: String,
        val channelId: String,
        val pinned: Boolean,
    ) : ChannelForumEffectV2

    /** Re-reads the stored pins/sorts after a failed write, so the page stops lying. */
    data class ReloadPreferences(val sourceId: String) : ChannelForumEffectV2
}
