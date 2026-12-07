package ai.saniou.thread.v2.channels

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Executes [ChannelForumEffectV2]s for [ChannelStoreV2].
 *
 * Extracted so the store keeps one job per core read and this file owns the forum-family jobs,
 * cancellation and the write-then-re-read of the notification level.
 */
internal class ChannelForumEffectsV2(
    private val dependencies: ChannelDependenciesV2,
    private val scope: CoroutineScope,
    private val dispatch: (ChannelEventV2) -> Unit,
) {
    private var preferencesJob: Job? = null
    private var rulesJob: Job? = null
    private var rosterJob: Job? = null
    private var notifyJob: Job? = null
    private var signJob: Job? = null
    private var batchSignJob: Job? = null

    fun cancelAll() {
        preferencesJob?.cancel()
        rulesJob?.cancel()
        rosterJob?.cancel()
        notifyJob?.cancel()
        signJob?.cancel()
        batchSignJob?.cancel()
    }

    /** The one-key sheet's dismiss gesture cancels its job. */
    fun cancelBatch() {
        batchSignJob?.cancel()
    }

    fun execute(effect: ChannelForumEffectV2) {
        when (effect) {
            is ChannelForumEffectV2.LoadRules -> loadRules(effect)
            is ChannelForumEffectV2.LoadRoster -> loadRoster(effect)
            is ChannelForumEffectV2.LoadNotifyLevel -> loadNotifyLevel(effect)
            is ChannelForumEffectV2.SaveNotifyLevel -> saveNotifyLevel(effect)
            is ChannelForumEffectV2.SignOne -> signOne(effect)
            is ChannelForumEffectV2.SignAll -> signAll(effect)
            is ChannelForumEffectV2.PersistSort -> persistSort(effect)
            is ChannelForumEffectV2.PersistPin -> persistPin(effect)
            is ChannelForumEffectV2.ReloadPreferences -> loadPreferences(effect.sourceId)
        }
    }

    fun loadPreferences(sourceId: String) {
        preferencesJob?.cancel()
        preferencesJob = scope.launch {
            val preferences = dependencies.channelPreferences(sourceId)
            dispatch(ChannelForumEventV2.PreferencesLoaded(sourceId, preferences))
        }
    }

    fun loadRules(effect: ChannelForumEffectV2.LoadRules) {
        rulesJob?.cancel()
        rulesJob = scope.launch {
            dependencies.forumRules(effect.sourceId, effect.channelId).fold(
                onSuccess = { detail ->
                    dispatch(ChannelForumEventV2.RulesLoaded(effect.channelId, detail))
                },
                onFailure = { error ->
                    dispatch(
                        ChannelForumEventV2.RulesFailed(
                            channelId = effect.channelId,
                            message = error.message ?: "读取吧规失败",
                        ),
                    )
                },
            )
        }
    }

    fun loadRoster(effect: ChannelForumEffectV2.LoadRoster) {
        rosterJob?.cancel()
        rosterJob = scope.launch {
            dependencies.channelRoster(effect.sourceId, effect.channelId).fold(
                onSuccess = { roster ->
                    dispatch(ChannelForumEventV2.RosterLoaded(effect.channelId, roster))
                },
                onFailure = { error ->
                    dispatch(
                        ChannelForumEventV2.RosterFailed(
                            channelId = effect.channelId,
                            message = error.message ?: "读取吧务名单失败",
                        ),
                    )
                },
            )
        }
    }

    fun loadNotifyLevel(effect: ChannelForumEffectV2.LoadNotifyLevel) {
        notifyJob?.cancel()
        notifyJob = scope.launch {
            dependencies.channelNotifyLevel(effect.sourceId, effect.channelId).fold(
                onSuccess = { level ->
                    dispatch(ChannelForumEventV2.NotifyLevelLoaded(effect.channelId, level))
                },
                onFailure = { error ->
                    dispatch(
                        ChannelForumEventV2.NotifyLevelFailed(
                            channelId = effect.channelId,
                            message = error.message ?: "读取订阅级别失败",
                        ),
                    )
                },
            )
        }
    }

    /**
     * Write then re-read. The POST ack carries no level, so the sheet only shows what the
     * server reports after the write; a failed re-read is reported as such, never as success.
     */
    fun saveNotifyLevel(effect: ChannelForumEffectV2.SaveNotifyLevel) {
        notifyJob?.cancel()
        notifyJob = scope.launch {
            dependencies.saveChannelNotifyLevel(
                effect.sourceId,
                effect.channelId,
                effect.levelId,
            ).fold(
                onSuccess = {
                    dependencies.channelNotifyLevel(effect.sourceId, effect.channelId).fold(
                        onSuccess = { level ->
                            dispatch(
                                ChannelForumEventV2.NotifyLevelSaved(effect.channelId, level),
                            )
                        },
                        onFailure = { error ->
                            dispatch(
                                ChannelForumEventV2.NotifyLevelSaveFailed(
                                    "已保存，但重新读取失败：${error.message ?: "未知错误"}",
                                ),
                            )
                        },
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ChannelForumEventV2.NotifyLevelSaveFailed(
                            error.message ?: "设置订阅级别失败",
                        ),
                    )
                },
            )
        }
    }

    fun signOne(effect: ChannelForumEffectV2.SignOne) {
        signJob?.cancel()
        signJob = scope.launch {
            dependencies.signChannel(
                effect.sourceId,
                effect.channelId,
                effect.channelName,
            ).fold(
                onSuccess = { result -> dispatch(ChannelForumEventV2.SignFinished(result)) },
                onFailure = { error ->
                    dispatch(ChannelForumEventV2.SignFailed(error.message ?: "签到失败"))
                },
            )
        }
    }

    fun signAll(effect: ChannelForumEffectV2.SignAll) {
        batchSignJob?.cancel()
        batchSignJob = scope.launch {
            dependencies.signAllChannels(
                sourceId = effect.sourceId,
                slowMode = effect.slowMode,
            ) { progress ->
                dispatch(ChannelForumEventV2.BatchSignProgressEvent(progress))
            }.fold(
                onSuccess = { result -> dispatch(ChannelForumEventV2.BatchSignFinished(result)) },
                onFailure = { error ->
                    dispatch(ChannelForumEventV2.BatchSignFailed(error.message ?: "一键签到失败"))
                },
            )
        }
    }

    /**
     * Pin/sort are local preferences, but a local write can still fail (no settings store, a
     * read-only database). The chip is optimistic, so a failure must both say so and re-read
     * the persisted set: a page that keeps the pin would be showing a value nobody stored.
     */
    fun persistSort(effect: ChannelForumEffectV2.PersistSort) {
        scope.launch {
            dependencies.saveChannelSort(effect.sourceId, effect.channelId, effect.sort)
                .onFailure { error ->
                    dispatch(
                        ChannelForumEventV2.PreferencesSaveFailed(
                            error.message ?: "排序未保存",
                        ),
                    )
                }
        }
    }

    fun persistPin(effect: ChannelForumEffectV2.PersistPin) {
        scope.launch {
            dependencies.saveChannelPin(effect.sourceId, effect.channelId, effect.pinned)
                .onFailure { error ->
                    dispatch(
                        ChannelForumEventV2.PreferencesSaveFailed(
                            error.message ?: "置顶未保存",
                        ),
                    )
                }
        }
    }
}
