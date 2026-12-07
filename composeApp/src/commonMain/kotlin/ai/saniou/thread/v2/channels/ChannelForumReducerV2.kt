package ai.saniou.thread.v2.channels

import ai.saniou.thread.domain.source.ChannelNotifyLevel
import ai.saniou.thread.domain.source.ChannelRoster
import ai.saniou.thread.domain.source.ChannelSignResult

/**
 * Pure reducer for the forum-family state (`forums`) of the Channels page.
 *
 * It only touches [ChannelForumsStateV2] plus the page's one banner; every read/write is
 * returned as a [ChannelForumEffectV2] and executed by [ChannelStoreV2]. A source whose
 * capability is false never reaches a transition, so no control is rendered against a port
 * that can only fail.
 */
internal object ChannelForumReducerV2 {

    fun reduce(state: ChannelStateV2, event: ChannelForumEventV2): ChannelReductionV2 = when (event) {
        is ChannelForumEventV2.SetSort -> ChannelForumCoreReducerV2.setSort(state, event.sort)
        is ChannelForumEventV2.SetClassify ->
            ChannelForumCoreReducerV2.setClassify(state, event.classifyId)
        is ChannelForumEventV2.MetaLoaded -> ChannelForumCoreReducerV2.metaLoaded(state, event)
        is ChannelForumEventV2.PreferencesLoaded ->
            ChannelForumCoreReducerV2.preferencesLoaded(state, event)
        is ChannelForumEventV2.PreferencesSaveFailed ->
            ChannelForumCoreReducerV2.preferencesSaveFailed(state, event.message)
        ChannelForumEventV2.DismissPreferencesError ->
            ChannelForumCoreReducerV2.dismissPreferencesError(state)

        ChannelForumEventV2.OpenRules -> openRules(state)
        ChannelForumEventV2.CloseRules -> closeRules(state)
        ChannelForumEventV2.RetryRules -> retryRules(state)
        is ChannelForumEventV2.RulesLoaded -> rulesLoaded(state, event)
        is ChannelForumEventV2.RulesFailed -> rulesFailed(state, event)

        ChannelForumEventV2.OpenRoster -> openRoster(state)
        ChannelForumEventV2.CloseRoster -> closeRoster(state)
        ChannelForumEventV2.RetryRoster -> retryRoster(state)
        is ChannelForumEventV2.RosterLoaded -> rosterLoaded(state, event)
        is ChannelForumEventV2.RosterFailed -> rosterFailed(state, event)

        ChannelForumEventV2.OpenNotifyLevel -> openNotifyLevel(state)
        ChannelForumEventV2.CloseNotifyLevel -> state.copy(
            forums = state.forums.copy(notify = null),
        ).reduction()
        ChannelForumEventV2.RetryNotifyLevel -> retryNotifyLevel(state)
        is ChannelForumEventV2.NotifyLevelLoaded -> notifyLevelLoaded(state, event)
        is ChannelForumEventV2.NotifyLevelFailed -> notifyLevelFailed(state, event)
        is ChannelForumEventV2.SelectNotifyLevel -> selectNotifyLevel(state, event.levelId)
        is ChannelForumEventV2.NotifyLevelSaved -> notifyLevelSaved(state, event)
        is ChannelForumEventV2.NotifyLevelSaveFailed -> notifyLevelSaveFailed(state, event)

        ChannelForumEventV2.SignChannel -> signChannel(state)
        is ChannelForumEventV2.SignFinished -> signFinished(state, event.result)
        is ChannelForumEventV2.SignFailed -> state.copy(
            bannerMessage = event.message,
            forums = state.forums.copy(signPhase = ChannelSignPhaseV2.Idle),
        ).reduction()

        ChannelForumEventV2.OpenBatchSign -> openBatchSign(state)
        ChannelForumEventV2.CloseBatchSign -> state.copy(
            forums = state.forums.copy(batchSign = null),
        ).reduction()
        ChannelForumEventV2.ToggleBatchSlowMode -> toggleSlowMode(state)
        ChannelForumEventV2.StartBatchSign -> startBatchSign(state)
        is ChannelForumEventV2.BatchSignProgressEvent -> batchProgress(state, event)
        is ChannelForumEventV2.BatchSignFinished -> batchFinished(state, event)
        is ChannelForumEventV2.BatchSignFailed -> batchFailed(state, event)

        is ChannelForumEventV2.TogglePin ->
            ChannelForumCoreReducerV2.togglePin(state, event.channelId)
    }

    private fun openRules(state: ChannelStateV2): ChannelReductionV2 {
        if (state.selectedSource?.supportsForumRules != true) return state.reduction()
        val channelId = state.selectedChannelId ?: return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                rules = ChannelRulesSheetV2(channelId = channelId),
            ),
        )
        return next.reduction(ChannelForumEffectV2.LoadRules(sourceId, channelId))
    }

    private fun retryRules(state: ChannelStateV2): ChannelReductionV2 {
        val sheet = state.forums.rules ?: return state.reduction()
        if (sheet.phase == ChannelSheetPhaseV2.Loading) return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                rules = sheet.copy(phase = ChannelSheetPhaseV2.Loading, error = null),
            ),
        )
        return next.reduction(ChannelForumEffectV2.LoadRules(sourceId, sheet.channelId))
    }

    private fun closeRules(state: ChannelStateV2): ChannelReductionV2 =
        state.copy(forums = state.forums.copy(rules = null)).reduction()

    private fun rulesLoaded(
        state: ChannelStateV2,
        event: ChannelForumEventV2.RulesLoaded,
    ): ChannelReductionV2 {
        val sheet = state.forums.rules ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                rules = sheet.copy(
                    phase = ChannelSheetPhaseV2.Ready,
                    detail = event.detail,
                    error = null,
                ),
            ),
        ).reduction()
    }

    private fun rulesFailed(
        state: ChannelStateV2,
        event: ChannelForumEventV2.RulesFailed,
    ): ChannelReductionV2 {
        val sheet = state.forums.rules ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                rules = sheet.copy(phase = ChannelSheetPhaseV2.Error, error = event.message),
            ),
        ).reduction()
    }

    private fun openRoster(state: ChannelStateV2): ChannelReductionV2 {
        if (state.selectedSource?.supportsChannelRoster != true) return state.reduction()
        val channelId = state.selectedChannelId ?: return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                roster = ChannelRosterSheetV2(channelId = channelId),
            ),
        )
        return next.reduction(ChannelForumEffectV2.LoadRoster(sourceId, channelId))
    }

    private fun retryRoster(state: ChannelStateV2): ChannelReductionV2 {
        val sheet = state.forums.roster ?: return state.reduction()
        if (sheet.phase == ChannelSheetPhaseV2.Loading) return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                roster = sheet.copy(phase = ChannelSheetPhaseV2.Loading, error = null),
            ),
        )
        return next.reduction(ChannelForumEffectV2.LoadRoster(sourceId, sheet.channelId))
    }

    private fun closeRoster(state: ChannelStateV2): ChannelReductionV2 =
        state.copy(forums = state.forums.copy(roster = null)).reduction()

    private fun rosterLoaded(
        state: ChannelStateV2,
        event: ChannelForumEventV2.RosterLoaded,
    ): ChannelReductionV2 {
        val sheet = state.forums.roster ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                roster = sheet.copy(
                    phase = ChannelSheetPhaseV2.Ready,
                    roster = event.roster,
                    error = null,
                ),
            ),
        ).reduction()
    }

    private fun rosterFailed(
        state: ChannelStateV2,
        event: ChannelForumEventV2.RosterFailed,
    ): ChannelReductionV2 {
        val sheet = state.forums.roster ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                roster = sheet.copy(
                    phase = ChannelSheetPhaseV2.Error,
                    error = event.message,
                ),
            ),
        ).reduction()
    }

    private fun openNotifyLevel(state: ChannelStateV2): ChannelReductionV2 {
        if (state.selectedSource?.supportsChannelNotifyLevel != true) return state.reduction()
        val channelId = state.selectedChannelId ?: return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                notify = ChannelNotifySheetV2(channelId = channelId),
            ),
        )
        return next.reduction(ChannelForumEffectV2.LoadNotifyLevel(sourceId, channelId))
    }

    private fun retryNotifyLevel(state: ChannelStateV2): ChannelReductionV2 {
        val sheet = state.forums.notify ?: return state.reduction()
        if (sheet.phase == ChannelSheetPhaseV2.Loading) return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                notify = sheet.copy(
                    phase = ChannelSheetPhaseV2.Loading,
                    pendingLevelId = null,
                    error = null,
                ),
            ),
        )
        return next.reduction(ChannelForumEffectV2.LoadNotifyLevel(sourceId, sheet.channelId))
    }

    private fun notifyLevelLoaded(
        state: ChannelStateV2,
        event: ChannelForumEventV2.NotifyLevelLoaded,
    ): ChannelReductionV2 {
        val sheet = state.forums.notify ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                notify = sheet.copy(
                    phase = ChannelSheetPhaseV2.Ready,
                    level = event.level,
                    pendingLevelId = null,
                    error = null,
                ),
            ),
        ).reduction()
    }

    private fun notifyLevelFailed(
        state: ChannelStateV2,
        event: ChannelForumEventV2.NotifyLevelFailed,
    ): ChannelReductionV2 {
        val sheet = state.forums.notify ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                notify = sheet.copy(
                    phase = ChannelSheetPhaseV2.Error,
                    pendingLevelId = null,
                    error = event.message,
                ),
            ),
        ).reduction()
    }

    private fun selectNotifyLevel(state: ChannelStateV2, levelId: Int): ChannelReductionV2 {
        val sheet = state.forums.notify ?: return state.reduction()
        if (sheet.phase == ChannelSheetPhaseV2.Loading) return state.reduction()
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
            ChannelForumEffectV2.SaveNotifyLevel(sourceId, sheet.channelId, levelId),
        )
    }

    private fun notifyLevelSaved(
        state: ChannelStateV2,
        event: ChannelForumEventV2.NotifyLevelSaved,
    ): ChannelReductionV2 {
        val sheet = state.forums.notify ?: return state.reduction()
        if (sheet.channelId != event.channelId) return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                notify = sheet.copy(
                    phase = ChannelSheetPhaseV2.Ready,
                    level = event.level,
                    pendingLevelId = null,
                    error = null,
                ),
            ),
        ).reduction()
    }

    private fun notifyLevelSaveFailed(
        state: ChannelStateV2,
        event: ChannelForumEventV2.NotifyLevelSaveFailed,
    ): ChannelReductionV2 {
        val sheet = state.forums.notify ?: return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                notify = sheet.copy(pendingLevelId = null, error = event.message),
            ),
        ).reduction()
    }

    private fun signChannel(state: ChannelStateV2): ChannelReductionV2 {
        if (state.selectedSource?.supportsChannelSign != true) return state.reduction()
        val channel = state.selectedChannel ?: return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        if (state.forums.signPhase == ChannelSignPhaseV2.Signing) return state.reduction()
        val next = state.copy(
            bannerMessage = null,
            forums = state.forums.copy(signPhase = ChannelSignPhaseV2.Signing),
        )
        return next.reduction(
            ChannelForumEffectV2.SignOne(sourceId, channel.id, channel.title),
        )
    }

    private fun signFinished(state: ChannelStateV2, result: ChannelSignResult): ChannelReductionV2 {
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
                signPhase = ChannelSignPhaseV2.Idle,
                signedIn = true,
                signStreakDays = result.streakDays ?: state.forums.signStreakDays,
            ),
        ).reduction()
    }

    private fun openBatchSign(state: ChannelStateV2): ChannelReductionV2 {
        if (state.selectedSource?.supportsChannelSign != true) return state.reduction()
        return state.copy(
            forums = state.forums.copy(batchSign = ChannelBatchSignSheetV2()),
        ).reduction()
    }

    private fun toggleSlowMode(state: ChannelStateV2): ChannelReductionV2 {
        val sheet = state.forums.batchSign ?: return state.reduction()
        if (sheet.phase == ChannelBatchSignPhaseV2.Running) return state.reduction()
        return state.copy(
            forums = state.forums.copy(batchSign = sheet.copy(slowMode = !sheet.slowMode)),
        ).reduction()
    }

    private fun startBatchSign(state: ChannelStateV2): ChannelReductionV2 {
        val sheet = state.forums.batchSign ?: return state.reduction()
        if (sheet.phase == ChannelBatchSignPhaseV2.Running) return state.reduction()
        val sourceId = state.selectedSourceId ?: return state.reduction()
        val next = state.copy(
            forums = state.forums.copy(
                batchSign = sheet.copy(
                    phase = ChannelBatchSignPhaseV2.Running,
                    progress = null,
                    result = null,
                    error = null,
                ),
            ),
        )
        return next.reduction(ChannelForumEffectV2.SignAll(sourceId, sheet.slowMode))
    }

    private fun batchProgress(
        state: ChannelStateV2,
        event: ChannelForumEventV2.BatchSignProgressEvent,
    ): ChannelReductionV2 {
        val sheet = state.forums.batchSign ?: return state.reduction()
        if (sheet.phase != ChannelBatchSignPhaseV2.Running) return state.reduction()
        return state.copy(
            forums = state.forums.copy(batchSign = sheet.copy(progress = event.progress)),
        ).reduction()
    }

    private fun batchFinished(
        state: ChannelStateV2,
        event: ChannelForumEventV2.BatchSignFinished,
    ): ChannelReductionV2 {
        val sheet = state.forums.batchSign ?: return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                batchSign = sheet.copy(
                    phase = ChannelBatchSignPhaseV2.Done,
                    result = event.result,
                    error = null,
                ),
            ),
        ).reduction()
    }

    private fun batchFailed(
        state: ChannelStateV2,
        event: ChannelForumEventV2.BatchSignFailed,
    ): ChannelReductionV2 {
        val sheet = state.forums.batchSign ?: return state.reduction()
        return state.copy(
            forums = state.forums.copy(
                batchSign = sheet.copy(
                    phase = ChannelBatchSignPhaseV2.Error,
                    error = event.message,
                ),
            ),
        ).reduction()
    }
}
