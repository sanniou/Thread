package ai.saniou.thread.v2.social

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [SocialSourcesEffectV2]s against [SocialDependenciesV2].
 *
 * Every successful mutation is followed by a real reload of the account list and
 * [onSourcesChanged], so the timeline behind the sheet re-reads its enabled scope
 * instead of keeping a stale selected source. Failures stay in the sheet state and
 * are never turned into a success.
 */
class SocialSourcesStoreV2(
    private val dependencies: SocialDependenciesV2,
    private val scope: CoroutineScope,
    initialState: SocialSourcesStateV2 = SocialSourcesStateV2(),
    private val onSourcesChanged: () -> Unit = {},
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SocialSourcesStateV2> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var started: Boolean = false

    fun start() {
        if (started) return
        started = true
        load()
    }

    fun stop() {
        loadJob?.cancel()
        loadJob = null
        started = false
    }

    fun dispatch(event: SocialSourcesEventV2) {
        val reduction = SocialSourcesReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: SocialSourcesEffectV2) {
        when (effect) {
            SocialSourcesEffectV2.Load -> load()
            is SocialSourcesEffectV2.Save -> save(effect.draft)
            is SocialSourcesEffectV2.SetEnabled -> setEnabled(effect.id, effect.enabled)
            is SocialSourcesEffectV2.Remove -> remove(effect.id)
        }
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = scope.launch {
            runCatching { dependencies.sourceAccounts() }.fold(
                onSuccess = { accounts ->
                    dispatch(SocialSourcesEventV2.Loaded(accounts))
                },
                onFailure = { error ->
                    dispatch(
                        SocialSourcesEventV2.LoadFailed(error.message ?: "加载社交来源失败"),
                    )
                },
            )
        }
    }

    private fun save(draft: SocialSourceDraftV2) {
        scope.launch {
            dependencies.saveSource(draft).fold(
                onSuccess = { account ->
                    dispatch(SocialSourcesEventV2.SaveSucceeded(account))
                    onSourcesChanged()
                    load()
                },
                onFailure = { error ->
                    dispatch(
                        SocialSourcesEventV2.SaveFailed(error.message ?: "保存社交来源失败"),
                    )
                },
            )
        }
    }

    private fun setEnabled(id: String, enabled: Boolean) {
        scope.launch {
            dependencies.setSourceEnabled(id, enabled).fold(
                onSuccess = {
                    dispatch(SocialSourcesEventV2.ToggleSucceeded(id, enabled))
                    onSourcesChanged()
                    load()
                },
                onFailure = { error ->
                    dispatch(
                        SocialSourcesEventV2.ToggleFailed(
                            id = id,
                            message = error.message ?: "切换社交来源状态失败",
                        ),
                    )
                },
            )
        }
    }

    private fun remove(id: String) {
        scope.launch {
            dependencies.removeSource(id).fold(
                onSuccess = {
                    dispatch(SocialSourcesEventV2.RemoveSucceeded(id))
                    onSourcesChanged()
                    load()
                },
                onFailure = { error ->
                    dispatch(
                        SocialSourcesEventV2.RemoveFailed(
                            id = id,
                            message = error.message ?: "删除社交来源失败",
                        ),
                    )
                },
            )
        }
    }
}
