package ai.saniou.thread.feature.channels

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
data class ChannelPreferences(
    val pinnedChannelIds: Set<String> = emptySet(),
    /** Per-channel persisted ordering; the key is the channel id inside this one source. */
    val sorts: Map<String, ChannelTopicSort> = emptyMap(),
    /** Local 我的关注, kept in the reader's own order (not the catalog order). */
    val favoriteChannelIds: List<String> = emptyList(),
    /** Daily automatic 一键签到, read by the background worker through the same setting. */
    val autoSignEnabled: Boolean = false,
)

/** Lifecycle shared by the forum-family sheets (rules / roster / notify level). */
enum class ChannelSheetPhase { Idle, Loading, Ready, Error }

enum class ChannelSignPhase { Idle, Signing }

/** Open 版规 sheet; non-null exactly when the sheet is on screen. */
@Immutable
data class ChannelRulesSheet(
    val channelId: String,
    val phase: ChannelSheetPhase = ChannelSheetPhase.Loading,
    val detail: ForumRuleDetail? = null,
    val error: String? = null,
)

/** Open 吧务 roster sheet. */
@Immutable
data class ChannelRosterSheet(
    val channelId: String,
    val phase: ChannelSheetPhase = ChannelSheetPhase.Loading,
    val roster: ChannelRoster? = null,
    val error: String? = null,
)

/** Open subscription-level sheet; [pendingLevelId] marks a write in flight. */
@Immutable
data class ChannelNotifySheet(
    val channelId: String,
    val phase: ChannelSheetPhase = ChannelSheetPhase.Loading,
    val level: ChannelNotifyLevel? = null,
    val pendingLevelId: Int? = null,
    val error: String? = null,
)

enum class ChannelBatchSignPhase { Idle, Running, Done, Error }

/** One-key sign job; the sheet exists only while the job or its result does. */
@Immutable
data class ChannelBatchSignSheet(
    val phase: ChannelBatchSignPhase = ChannelBatchSignPhase.Idle,
    val slowMode: Boolean = true,
    val progress: ChannelSignProgress? = null,
    val result: ChannelSignBatchResult? = null,
    val error: String? = null,
)

/**
 * Forum-family state carried by the Channels page: the browse axes (sort/essence), the sign
 * state, the pinned ids and the sheets.
 *
 * It lives in its own type so [ChannelState] stays the page's core list state; the reducer
 * that mutates it is [ChannelForumReducer], and every network read is a
 * [ChannelForumEffect].
 */
@Immutable
data class ChannelForumsState(
    /** Source the loaded [pinnedChannelIds]/[sorts] belong to. */
    val preferencesSourceId: String? = null,
    val pinnedChannelIds: Set<String> = emptySet(),
    /** Locally favorite board ids, in the reader's chosen order. */
    val favoriteChannelIds: List<String> = emptyList(),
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
    val signPhase: ChannelSignPhase = ChannelSignPhase.Idle,
    /** The reader's persisted 「每日自动签到」 choice (source-wide, not per forum). */
    val autoSignEnabled: Boolean = false,
    val rules: ChannelRulesSheet? = null,
    val roster: ChannelRosterSheet? = null,
    val notify: ChannelNotifySheet? = null,
    val batchSign: ChannelBatchSignSheet? = null,
) {
    val isRulesOpen: Boolean get() = rules != null
    val isRosterOpen: Boolean get() = roster != null
    val isNotifyOpen: Boolean get() = notify != null
    val isBatchSignOpen: Boolean get() = batchSign != null

    fun isPinned(channelId: String): Boolean = channelId in pinnedChannelIds

    fun isFavorite(channelId: String): Boolean = channelId in favoriteChannelIds

    /** Selected ordering for [channelId], falling back to the source's default. */
    fun sortFor(channelId: String): ChannelTopicSort =
        sorts[channelId] ?: ChannelTopicSort.ReplyTime

    /** A new channel starts on its own persisted ordering and drops the previous filters. */
    fun forChannelSelection(channelId: String): ChannelForumsState = copy(
        sort = sortFor(channelId),
        classifyId = null,
        classifies = emptyList(),
        signedIn = null,
        signStreakDays = null,
        signPhase = ChannelSignPhase.Idle,
        rules = null,
        roster = null,
        notify = null,
        batchSign = null,
    )

    fun withPreferences(sourceId: String, preferences: ChannelPreferences): ChannelForumsState =
        copy(
            preferencesSourceId = sourceId,
            pinnedChannelIds = preferences.pinnedChannelIds,
            favoriteChannelIds = preferences.favoriteChannelIds,
            sorts = preferences.sorts,
            autoSignEnabled = preferences.autoSignEnabled,
        )
}

/** Forum-family events. Kept apart so the core list reducer stays readable. */
sealed interface ChannelForumEvent : ChannelEvent {
    data class SetSort(val sort: ChannelTopicSort) : ChannelForumEvent

    /** Toggles the persisted daily 签到 worker; refused for a source without a sign connector. */
    data object ToggleAutoSign : ChannelForumEvent

    /** null selects 「全部」. */
    data class SetClassify(val classifyId: String?) : ChannelForumEvent

    data class MetaLoaded(val channelId: String, val meta: ChannelBrowseMeta) : ChannelForumEvent

    data class PreferencesLoaded(
        val sourceId: String,
        val preferences: ChannelPreferences,
    ) : ChannelForumEvent

    /**
     * A local pin/sort write did not land.
     *
     * The optimistic chip is not the truth any more: the store dispatches this, then re-reads
     * the persisted preferences so the page stops showing a pin that was never saved. The
     * message goes through the page's own banner, which is where every other forum failure
     * already lands.
     */
    data class PreferencesSaveFailed(val message: String) : ChannelForumEvent

    /** Dismiss of the preference banner (pin/sort write failure). */
    data object DismissPreferencesError : ChannelForumEvent

    data object OpenRules : ChannelForumEvent
    data object CloseRules : ChannelForumEvent
    data object RetryRules : ChannelForumEvent
    data class RulesLoaded(val channelId: String, val detail: ForumRuleDetail) : ChannelForumEvent
    data class RulesFailed(val channelId: String, val message: String) : ChannelForumEvent

    data object OpenRoster : ChannelForumEvent
    data object CloseRoster : ChannelForumEvent
    data object RetryRoster : ChannelForumEvent
    data class RosterLoaded(val channelId: String, val roster: ChannelRoster) : ChannelForumEvent
    data class RosterFailed(val channelId: String, val message: String) : ChannelForumEvent

    data object OpenNotifyLevel : ChannelForumEvent
    data object CloseNotifyLevel : ChannelForumEvent
    data object RetryNotifyLevel : ChannelForumEvent
    data class NotifyLevelLoaded(
        val channelId: String,
        val level: ChannelNotifyLevel,
    ) : ChannelForumEvent
    data class NotifyLevelFailed(val channelId: String, val message: String) : ChannelForumEvent
    data class SelectNotifyLevel(val levelId: Int) : ChannelForumEvent
    data class NotifyLevelSaved(
        val channelId: String,
        val level: ChannelNotifyLevel,
    ) : ChannelForumEvent
    data class NotifyLevelSaveFailed(val message: String) : ChannelForumEvent

    data object SignChannel : ChannelForumEvent
    data class SignFinished(val result: ChannelSignResult) : ChannelForumEvent
    data class SignFailed(val message: String) : ChannelForumEvent

    data object OpenBatchSign : ChannelForumEvent
    data object CloseBatchSign : ChannelForumEvent
    data object ToggleBatchSlowMode : ChannelForumEvent
    data object StartBatchSign : ChannelForumEvent
    data class BatchSignProgressEvent(val progress: ChannelSignProgress) : ChannelForumEvent
    data class BatchSignFinished(val result: ChannelSignBatchResult) : ChannelForumEvent
    data class BatchSignFailed(val message: String) : ChannelForumEvent

    data class TogglePin(val channelId: String) : ChannelForumEvent
}

/** Forum-family side effects executed by [ChannelStore]. */
sealed interface ChannelForumEffect : ChannelEffect {
    data class LoadRules(val sourceId: String, val channelId: String) : ChannelForumEffect
    data class LoadRoster(val sourceId: String, val channelId: String) : ChannelForumEffect
    data class LoadNotifyLevel(val sourceId: String, val channelId: String) : ChannelForumEffect
    data class SaveNotifyLevel(
        val sourceId: String,
        val channelId: String,
        val levelId: Int,
    ) : ChannelForumEffect
    data class SignOne(
        val sourceId: String,
        val channelId: String,
        val channelName: String,
    ) : ChannelForumEffect
    data class SignAll(val sourceId: String, val slowMode: Boolean) : ChannelForumEffect
    data class PersistSort(
        val sourceId: String,
        val channelId: String,
        val sort: ChannelTopicSort,
    ) : ChannelForumEffect
    data class PersistAutoSign(val sourceId: String, val enabled: Boolean) : ChannelForumEffect
    data class PersistPin(
        val sourceId: String,
        val channelId: String,
        val pinned: Boolean,
    ) : ChannelForumEffect

    /** Re-reads the stored pins/sorts after a failed write, so the page stops lying. */
    data class ReloadPreferences(val sourceId: String) : ChannelForumEffect
}
