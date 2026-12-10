package ai.saniou.thread.feature.channels

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Executes [ChannelForumEffect]s for [ChannelStore].
 *
 * Extracted so the store keeps one job per core read and this file owns the forum-family jobs,
 * cancellation and the write-then-re-read of the notification level.
 */
internal class ChannelForumEffects(
    private val dependencies: ChannelDependencies,
    private val scope: CoroutineScope,
    private val dispatch: (ChannelEvent) -> Unit,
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

    fun execute(effect: ChannelForumEffect) {
        when (effect) {
            is ChannelForumEffect.LoadRules -> loadRules(effect)
            is ChannelForumEffect.LoadRoster -> loadRoster(effect)
            is ChannelForumEffect.LoadNotifyLevel -> loadNotifyLevel(effect)
            is ChannelForumEffect.SaveNotifyLevel -> saveNotifyLevel(effect)
            is ChannelForumEffect.SignOne -> signOne(effect)
            is ChannelForumEffect.SignAll -> signAll(effect)
            is ChannelForumEffect.PersistSort -> persistSort(effect)
            is ChannelForumEffect.PersistAutoSign -> persistAutoSign(effect)
            is ChannelForumEffect.PersistPin -> persistPin(effect)
            is ChannelForumEffect.ReloadPreferences -> loadPreferences(effect.sourceId)
        }
    }

    fun loadPreferences(sourceId: String) {
        preferencesJob?.cancel()
        preferencesJob = scope.launch {
            val preferences = dependencies.channelPreferences(sourceId)
            dispatch(ChannelForumEvent.PreferencesLoaded(sourceId, preferences))
        }
    }

    fun loadRules(effect: ChannelForumEffect.LoadRules) {
        rulesJob?.cancel()
        rulesJob = scope.launch {
            dependencies.forumRules(effect.sourceId, effect.channelId).fold(
                onSuccess = { detail ->
                    dispatch(ChannelForumEvent.RulesLoaded(effect.channelId, detail))
                },
                onFailure = { error ->
                    dispatch(
                        ChannelForumEvent.RulesFailed(
                            channelId = effect.channelId,
                            message = error.message ?: "读取吧规失败",
                        ),
                    )
                },
            )
        }
    }

    fun loadRoster(effect: ChannelForumEffect.LoadRoster) {
        rosterJob?.cancel()
        rosterJob = scope.launch {
            dependencies.channelRoster(effect.sourceId, effect.channelId).fold(
                onSuccess = { roster ->
                    dispatch(ChannelForumEvent.RosterLoaded(effect.channelId, roster))
                },
                onFailure = { error ->
                    dispatch(
                        ChannelForumEvent.RosterFailed(
                            channelId = effect.channelId,
                            message = error.message ?: "读取吧务名单失败",
                        ),
                    )
                },
            )
        }
    }

    fun loadNotifyLevel(effect: ChannelForumEffect.LoadNotifyLevel) {
        notifyJob?.cancel()
        notifyJob = scope.launch {
            dependencies.channelNotifyLevel(effect.sourceId, effect.channelId).fold(
                onSuccess = { level ->
                    dispatch(ChannelForumEvent.NotifyLevelLoaded(effect.channelId, level))
                },
                onFailure = { error ->
                    dispatch(
                        ChannelForumEvent.NotifyLevelFailed(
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
    fun saveNotifyLevel(effect: ChannelForumEffect.SaveNotifyLevel) {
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
                                ChannelForumEvent.NotifyLevelSaved(effect.channelId, level),
                            )
                        },
                        onFailure = { error ->
                            dispatch(
                                ChannelForumEvent.NotifyLevelSaveFailed(
                                    "已保存，但重新读取失败：${error.message ?: "未知错误"}",
                                ),
                            )
                        },
                    )
                },
                onFailure = { error ->
                    dispatch(
                        ChannelForumEvent.NotifyLevelSaveFailed(
                            error.message ?: "设置订阅级别失败",
                        ),
                    )
                },
            )
        }
    }

    fun signOne(effect: ChannelForumEffect.SignOne) {
        signJob?.cancel()
        signJob = scope.launch {
            dependencies.signChannel(
                effect.sourceId,
                effect.channelId,
                effect.channelName,
            ).fold(
                onSuccess = { result -> dispatch(ChannelForumEvent.SignFinished(result)) },
                onFailure = { error ->
                    dispatch(ChannelForumEvent.SignFailed(error.message ?: "签到失败"))
                },
            )
        }
    }

    fun signAll(effect: ChannelForumEffect.SignAll) {
        batchSignJob?.cancel()
        batchSignJob = scope.launch {
            dependencies.signAllChannels(
                sourceId = effect.sourceId,
                slowMode = effect.slowMode,
            ) { progress ->
                dispatch(ChannelForumEvent.BatchSignProgressEvent(progress))
            }.fold(
                onSuccess = { result -> dispatch(ChannelForumEvent.BatchSignFinished(result)) },
                onFailure = { error ->
                    dispatch(ChannelForumEvent.BatchSignFailed(error.message ?: "一键签到失败"))
                },
            )
        }
    }

    /**
     * Pin/sort are local preferences, but a local write can still fail (no settings store, a
     * read-only database). The chip is optimistic, so a failure must both say so and re-read
     * the persisted set: a page that keeps the pin would be showing a value nobody stored.
     */
    fun persistSort(effect: ChannelForumEffect.PersistSort) {
        scope.launch {
            dependencies.saveChannelSort(effect.sourceId, effect.channelId, effect.sort)
                .onFailure { error ->
                    dispatch(
                        ChannelForumEvent.PreferencesSaveFailed(
                            error.message ?: "排序未保存",
                        ),
                    )
                }
        }
    }

    /** A failed auto-sign write re-reads preferences so the chip reflects the stored value. */
    fun persistAutoSign(effect: ChannelForumEffect.PersistAutoSign) {
        scope.launch {
            dependencies.saveChannelAutoSign(effect.sourceId, effect.enabled)
                .onFailure { error ->
                    dispatch(
                        ChannelForumEvent.PreferencesSaveFailed(
                            error.message ?: "自动签到设置未保存",
                        ),
                    )
                }
        }
    }

    fun persistPin(effect: ChannelForumEffect.PersistPin) {
        scope.launch {
            dependencies.saveChannelPin(effect.sourceId, effect.channelId, effect.pinned)
                .onFailure { error ->
                    dispatch(
                        ChannelForumEvent.PreferencesSaveFailed(
                            error.message ?: "置顶未保存",
                        ),
                    )
                }
        }
    }
}
