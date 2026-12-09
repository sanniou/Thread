package ai.saniou.thread.feature.social

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Executes [SocialSourcesEffect]s against [SocialDependencies].
 *
 * Every successful mutation is followed by a real reload of the account list and
 * [onSourcesChanged], so the timeline behind the sheet re-reads its enabled scope
 * instead of keeping a stale selected source. Failures stay in the sheet state and
 * are never turned into a success.
 */
class SocialSourcesStore(
    private val dependencies: SocialDependencies,
    private val scope: CoroutineScope,
    initialState: SocialSourcesState = SocialSourcesState(),
    private val onSourcesChanged: () -> Unit = {},
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SocialSourcesState> = mutableState.asStateFlow()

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

    fun dispatch(event: SocialSourcesEvent) {
        val reduction = SocialSourcesReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: SocialSourcesEffect) {
        when (effect) {
            SocialSourcesEffect.Load -> load()
            is SocialSourcesEffect.Save -> save(effect.draft)
            is SocialSourcesEffect.SetEnabled -> setEnabled(effect.id, effect.enabled)
            is SocialSourcesEffect.Remove -> remove(effect.id)
        }
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = scope.launch {
            runCatching { dependencies.sourceAccounts() }.fold(
                onSuccess = { accounts ->
                    dispatch(SocialSourcesEvent.Loaded(accounts))
                },
                onFailure = { error ->
                    dispatch(
                        SocialSourcesEvent.LoadFailed(error.message ?: "加载社交来源失败"),
                    )
                },
            )
        }
    }

    private fun save(draft: SocialSourceDraft) {
        scope.launch {
            dependencies.saveSource(draft).fold(
                onSuccess = { account ->
                    dispatch(SocialSourcesEvent.SaveSucceeded(account))
                    onSourcesChanged()
                    load()
                },
                onFailure = { error ->
                    dispatch(
                        SocialSourcesEvent.SaveFailed(error.message ?: "保存社交来源失败"),
                    )
                },
            )
        }
    }

    private fun setEnabled(id: String, enabled: Boolean) {
        scope.launch {
            dependencies.setSourceEnabled(id, enabled).fold(
                onSuccess = {
                    dispatch(SocialSourcesEvent.ToggleSucceeded(id, enabled))
                    onSourcesChanged()
                    load()
                },
                onFailure = { error ->
                    dispatch(
                        SocialSourcesEvent.ToggleFailed(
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
                    dispatch(SocialSourcesEvent.RemoveSucceeded(id))
                    onSourcesChanged()
                    load()
                },
                onFailure = { error ->
                    dispatch(
                        SocialSourcesEvent.RemoveFailed(
                            id = id,
                            message = error.message ?: "删除社交来源失败",
                        ),
                    )
                },
            )
        }
    }
}
