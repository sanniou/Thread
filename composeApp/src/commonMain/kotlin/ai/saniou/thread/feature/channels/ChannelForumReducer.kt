package ai.saniou.thread.feature.channels

import ai.saniou.thread.domain.source.ChannelNotifyLevel
import ai.saniou.thread.domain.source.ChannelRoster
import ai.saniou.thread.domain.source.ChannelSignResult

/**
 * Pure reducer for the forum-family state (`forums`) of the Channels page.
 *
 * It only touches [ChannelForumsState] plus the page's one banner; every read/write is
 * returned as a [ChannelForumEffect] and executed by [ChannelStore]. A source whose
 * capability is false never reaches a transition, so no control is rendered against a port
 * that can only fail.
 */
internal object ChannelForumReducer {

    fun reduce(state: ChannelState, event: ChannelForumEvent): ChannelReduction = when (event) {
        is ChannelForumEvent.SetSort -> ChannelForumCoreReducer.setSort(state, event.sort)
        is ChannelForumEvent.SetClassify ->
            ChannelForumCoreReducer.setClassify(state, event.classifyId)
        is ChannelForumEvent.MetaLoaded -> ChannelForumCoreReducer.metaLoaded(state, event)
        is ChannelForumEvent.PreferencesLoaded ->
            ChannelForumCoreReducer.preferencesLoaded(state, event)
        is ChannelForumEvent.PreferencesSaveFailed ->
            ChannelForumCoreReducer.preferencesSaveFailed(state, event.message)
        ChannelForumEvent.DismissPreferencesError ->
            ChannelForumCoreReducer.dismissPreferencesError(state)
        ChannelForumEvent.ToggleAutoSign -> ChannelForumCoreReducer.toggleAutoSign(state)

        ChannelForumEvent.OpenRules -> openRules(state)
        ChannelForumEvent.CloseRules -> closeRules(state)
        ChannelForumEvent.RetryRules -> retryRules(state)
        is ChannelForumEvent.RulesLoaded -> rulesLoaded(state, event)
        is ChannelForumEvent.RulesFailed -> rulesFailed(state, event)

        ChannelForumEvent.OpenRoster -> openRoster(state)
        ChannelForumEvent.CloseRoster -> closeRoster(state)
        ChannelForumEvent.RetryRoster -> retryRoster(state)
        is ChannelForumEvent.RosterLoaded -> rosterLoaded(state, event)
        is ChannelForumEvent.RosterFailed -> rosterFailed(state, event)

        ChannelForumEvent.OpenNotifyLevel -> openNotifyLevel(state)
        ChannelForumEvent.CloseNotifyLevel -> state.copy(
            forums = state.forums.copy(notify = null),
        ).reduction()
        ChannelForumEvent.RetryNotifyLevel -> retryNotifyLevel(state)
        is ChannelForumEvent.NotifyLevelLoaded -> notifyLevelLoaded(state, event)
        is ChannelForumEvent.NotifyLevelFailed -> notifyLevelFailed(state, event)
        is ChannelForumEvent.SelectNotifyLevel -> selectNotifyLevel(state, event.levelId)
        is ChannelForumEvent.NotifyLevelSaved -> notifyLevelSaved(state, event)
        is ChannelForumEvent.NotifyLevelSaveFailed -> notifyLevelSaveFailed(state, event)

        ChannelForumEvent.SignChannel -> signChannel(state)
        is ChannelForumEvent.SignFinished -> signFinished(state, event.result)
        is ChannelForumEvent.SignFailed -> state.copy(
            bannerMessage = event.message,
            forums = state.forums.copy(signPhase = ChannelSignPhase.Idle),
        ).reduction()

        ChannelForumEvent.OpenBatchSign -> openBatchSign(state)
        ChannelForumEvent.CloseBatchSign -> state.copy(
            forums = state.forums.copy(batchSign = null),
        ).reduction()
        ChannelForumEvent.ToggleBatchSlowMode -> toggleSlowMode(state)
        ChannelForumEvent.StartBatchSign -> startBatchSign(state)
        is ChannelForumEvent.BatchSignProgressEvent -> batchProgress(state, event)
        is ChannelForumEvent.BatchSignFinished -> batchFinished(state, event)
        is ChannelForumEvent.BatchSignFailed -> batchFailed(state, event)

        is ChannelForumEvent.TogglePin ->
            ChannelForumCoreReducer.togglePin(state, event.channelId)
    }

    private fun openRules(state: ChannelState): ChannelReduction {
        if (state.selectedSource?.supportsForumRules != true) return state.reduction()
        val channelId = state.selectedChannelId ?: return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                rules = ChannelRulesSheet(channelId = channelId),
            ),
        )
        return next.reduction(ChannelForumEffect.LoadRules(sourceId, channelId))
    }

    private fun retryRules(state: ChannelState): ChannelReduction {
        val sheet = state.forums.rules ?: return state.reduction()
        if (sheet.phase == ChannelSheetPhase.Loading) return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                rules = sheet.copy(phase = ChannelSheetPhase.Loading, error = null),
            ),
        )
        return next.reduction(ChannelForumEffect.LoadRules(sourceId, sheet.channelId))
    }

    private fun closeRules(state: ChannelState): ChannelReduction =
        state.copy(forums = state.forums.copy(rules = null)).reduction()

    private fun rulesLoaded(
        state: ChannelState,
        event: ChannelForumEvent.RulesLoaded,
    ): ChannelReduction {
        val sheet = state.forums.rules ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                rules = sheet.copy(
                    phase = ChannelSheetPhase.Ready,
                    detail = event.detail,
                    error = null,
                ),
            ),
        ).reduction()
    }

    private fun rulesFailed(
        state: ChannelState,
        event: ChannelForumEvent.RulesFailed,
    ): ChannelReduction {
        val sheet = state.forums.rules ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                rules = sheet.copy(phase = ChannelSheetPhase.Error, error = event.message),
            ),
        ).reduction()
    }

    private fun openRoster(state: ChannelState): ChannelReduction {
        if (state.selectedSource?.supportsChannelRoster != true) return state.reduction()
        val channelId = state.selectedChannelId ?: return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                roster = ChannelRosterSheet(channelId = channelId),
            ),
        )
        return next.reduction(ChannelForumEffect.LoadRoster(sourceId, channelId))
    }

    private fun retryRoster(state: ChannelState): ChannelReduction {
        val sheet = state.forums.roster ?: return state.reduction()
        if (sheet.phase == ChannelSheetPhase.Loading) return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                roster = sheet.copy(phase = ChannelSheetPhase.Loading, error = null),
            ),
        )
        return next.reduction(ChannelForumEffect.LoadRoster(sourceId, sheet.channelId))
    }

    private fun closeRoster(state: ChannelState): ChannelReduction =
        state.copy(forums = state.forums.copy(roster = null)).reduction()

    private fun rosterLoaded(
        state: ChannelState,
        event: ChannelForumEvent.RosterLoaded,
    ): ChannelReduction {
        val sheet = state.forums.roster ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                roster = sheet.copy(
                    phase = ChannelSheetPhase.Ready,
                    roster = event.roster,
                    error = null,
                ),
            ),
        ).reduction()
    }

    private fun rosterFailed(
        state: ChannelState,
        event: ChannelForumEvent.RosterFailed,
    ): ChannelReduction {
        val sheet = state.forums.roster ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                roster = sheet.copy(
                    phase = ChannelSheetPhase.Error,
                    error = event.message,
                ),
            ),
        ).reduction()
    }

    private fun openNotifyLevel(state: ChannelState): ChannelReduction {
        if (state.selectedSource?.supportsChannelNotifyLevel != true) return state.reduction()
        val channelId = state.selectedChannelId ?: return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                notify = ChannelNotifySheet(channelId = channelId),
            ),
        )
        return next.reduction(ChannelForumEffect.LoadNotifyLevel(sourceId, channelId))
    }

    private fun retryNotifyLevel(state: ChannelState): ChannelReduction {
        val sheet = state.forums.notify ?: return state.reduction()
        if (sheet.phase == ChannelSheetPhase.Loading) return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                notify = sheet.copy(
                    phase = ChannelSheetPhase.Loading,
                    pendingLevelId = null,
                    error = null,
                ),
            ),
        )
        return next.reduction(ChannelForumEffect.LoadNotifyLevel(sourceId, sheet.channelId))
    }

    private fun notifyLevelLoaded(
        state: ChannelState,
        event: ChannelForumEvent.NotifyLevelLoaded,
    ): ChannelReduction {
        val sheet = state.forums.notify ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                notify = sheet.copy(
                    phase = ChannelSheetPhase.Ready,
                    level = event.level,
                    pendingLevelId = null,
                    error = null,
                ),
            ),
        ).reduction()
    }

    private fun notifyLevelFailed(
        state: ChannelState,
        event: ChannelForumEvent.NotifyLevelFailed,
    ): ChannelReduction {
        val sheet = state.forums.notify ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                notify = sheet.copy(
                    phase = ChannelSheetPhase.Error,
                    pendingLevelId = null,
                    error = event.message,
                ),
            ),
        ).reduction()
    }

    private fun selectNotifyLevel(state: ChannelState, levelId: Int): ChannelReduction {
        val sheet = state.forums.notify ?: return state.reduction()
        if (sheet.phase == ChannelSheetPhase.Loading) return state.reduction()
        if (sheet.level?.options?.none { it.id == levelId } != false) return state.reduction()
        if (sheet.level?.currentId == levelId && sheet.pendingLevelId == null) {
            return state.reduction()
        }
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                notify = sheet.copy(pendingLevelId = levelId, error = null),
            ),
        )
        return next.reduction(
            ChannelForumEffect.SaveNotifyLevel(sourceId, sheet.channelId, levelId),
        )
    }

    private fun notifyLevelSaved(
        state: ChannelState,
        event: ChannelForumEvent.NotifyLevelSaved,
    ): ChannelReduction {
        val sheet = state.forums.notify ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                notify = sheet.copy(
                    phase = ChannelSheetPhase.Ready,
                    level = event.level,
                    pendingLevelId = null,
                    error = null,
                ),
            ),
        ).reduction()
    }

    private fun notifyLevelSaveFailed(
        state: ChannelState,
        event: ChannelForumEvent.NotifyLevelSaveFailed,
    ): ChannelReduction {
        val sheet = state.forums.notify ?: return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                notify = sheet.copy(pendingLevelId = null, error = event.message),
            ),
        ).reduction()
    }

    private fun signChannel(state: ChannelState): ChannelReduction {
        if (state.selectedSource?.supportsChannelSign != true) return state.reduction()
        val channel = state.selectedChannel ?: return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        if (state.forums.signPhase == ChannelSignPhase.Signing) return state.reduction()
        val next = state.copy(
            bannerMessage = null,
            forums = state.forums.copy(signPhase = ChannelSignPhase.Signing),
        )
        return next.reduction(
            ChannelForumEffect.SignOne(sourceId, channel.id, channel.title),
        )
    }

    private fun signFinished(state: ChannelState, result: ChannelSignResult): ChannelReduction {
        val title = state.selectedChannel?.title
        val message = buildString {
            append(title?.takeIf { it.isNotBlank() } ?: "签到")
            append(" 签到成功")
            result.streakDays?.let { append(" · 连续 $it 天") }
            result.bonusPoints?.let { append(" · +$it 经验") }
            result.rank?.let { append(" · 排名 $it") }
        }
        return state.copy(
            bannerMessage = message,
            forums = state.forums.copy(
                signPhase = ChannelSignPhase.Idle,
                signedIn = true,
                signStreakDays = result.streakDays ?: state.forums.signStreakDays,
            ),
        ).reduction()
    }

    private fun openBatchSign(state: ChannelState): ChannelReduction {
        if (state.selectedSource?.supportsChannelSign != true) return state.reduction()
        return state.copy(
            forums = state.forums.copy(batchSign = ChannelBatchSignSheet()),
        ).reduction()
    }

    private fun toggleSlowMode(state: ChannelState): ChannelReduction {
        val sheet = state.forums.batchSign ?: return state.reduction()
        if (sheet.phase == ChannelBatchSignPhase.Running) return state.reduction()
        return state.copy(
            forums = state.forums.copy(batchSign = sheet.copy(slowMode = !sheet.slowMode)),
        ).reduction()
    }

    private fun startBatchSign(state: ChannelState): ChannelReduction {
        val sheet = state.forums.batchSign ?: return state.reduction()
        if (sheet.phase == ChannelBatchSignPhase.Running) return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                batchSign = sheet.copy(
                    phase = ChannelBatchSignPhase.Running,
                    progress = null,
                    result = null,
                    error = null,
                ),
            ),
        )
        return next.reduction(ChannelForumEffect.SignAll(sourceId, sheet.slowMode))
    }

    private fun batchProgress(
        state: ChannelState,
        event: ChannelForumEvent.BatchSignProgressEvent,
    ): ChannelReduction {
        val sheet = state.forums.batchSign ?: return state.reduction()
        if (sheet.phase != ChannelBatchSignPhase.Running) return state.reduction()
        return state.copy(
            forums = state.forums.copy(batchSign = sheet.copy(progress = event.progress)),
        ).reduction()
    }

    private fun batchFinished(
        state: ChannelState,
        event: ChannelForumEvent.BatchSignFinished,
    ): ChannelReduction {
        val sheet = state.forums.batchSign ?: return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                batchSign = sheet.copy(
                    phase = ChannelBatchSignPhase.Done,
                    result = event.result,
                    error = null,
                ),
            ),
        ).reduction()
    }

    private fun batchFailed(
        state: ChannelState,
        event: ChannelForumEvent.BatchSignFailed,
    ): ChannelReduction {
        val sheet = state.forums.batchSign ?: return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                batchSign = sheet.copy(
                    phase = ChannelBatchSignPhase.Error,
                    error = event.message,
                ),
            ),
        ).reduction()
    }
}
