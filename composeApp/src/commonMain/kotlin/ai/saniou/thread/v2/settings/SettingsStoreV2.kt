package ai.saniou.thread.v2.settings

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Executes [SettingsEffectV2]s and owns Settings state.
 *
 * Observation starts once and stays alive for the holder's scope, so preferences
 * saved from the legacy settings surface are still applied while v2 is open.
 * Persistence is serialized with a [Mutex]; revision checks live in the reducer.
 */
class SettingsStoreV2(
    private val dependencies: SettingsDependenciesV2,
    private val scope: CoroutineScope,
    initialState: SettingsStateV2 = SettingsStateV2(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SettingsStateV2> = mutableState.asStateFlow()

    private var observation: Job? = null
    private val saveMutex = Mutex()

    fun start() {
        if (observation != null) return
        observation = scope.launch {
            dependencies.observe()
                .catch { error ->
                    dispatch(
                        SettingsEventV2.PreferencesFailed(
                            error.message ?: "读取外观设置失败",
                        ),
                    )
                }
                .collect { preferences ->
                    dispatch(SettingsEventV2.PreferencesLoaded(preferences))
                }
        }
        dispatch(SettingsEventV2.SourcesRequested)
    }

    fun dispatch(event: SettingsEventV2) {
        val reduction = SettingsReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: SettingsEffectV2) {
        when (effect) {
            is SettingsEffectV2.Save -> persist(effect)
            is SettingsEffectV2.Reset -> reset(effect)
            SettingsEffectV2.LoadSources -> loadSources()
        }
    }

    private fun persist(effect: SettingsEffectV2.Save) {
        scope.launch {
            saveMutex.withLock {
                val result = runCatching { dependencies.save(effect.preferences) }
                    .getOrElse { Result.failure(it) }
                result.fold(
                    onSuccess = {
                        dispatch(
                            SettingsEventV2.SaveSucceeded(
                                revision = effect.revision,
                                saved = SettingsSnapshotV2(
                                    effect.preferences,
                                    effect.themeSelection,
                                ),
                            ),
                        )
                    },
                    onFailure = { error ->
                        dispatch(
                            SettingsEventV2.SaveFailed(
                                revision = effect.revision,
                                message = error.message,
                            ),
                        )
                    },
                )
            }
        }
    }

    private fun reset(effect: SettingsEffectV2.Reset) {
        scope.launch {
            saveMutex.withLock {
                val result = runCatching { dependencies.reset() }
                    .getOrElse { Result.failure(it) }
                result.fold(
                    onSuccess = {
                        dispatch(
                            SettingsEventV2.ResetSucceeded(
                                revision = effect.revision,
                                saved = SettingsSnapshotV2(
                                    effect.preferences,
                                    effect.themeSelection,
                                ),
                            ),
                        )
                    },
                    onFailure = { error ->
                        dispatch(
                            SettingsEventV2.ResetFailed(
                                revision = effect.revision,
                                message = error.message,
                            ),
                        )
                    },
                )
            }
        }
    }

    /** Synchronous by contract: the port returns the already-resolved catalog. */
    private fun loadSources() {
        runCatching { dependencies.sources() }
            .onSuccess { dispatch(SettingsEventV2.SourcesLoaded(it)) }
            .onFailure { error ->
                dispatch(
                    SettingsEventV2.SourcesFailed(
                        error.message ?: "读取来源目录失败",
                    ),
                )
            }
    }
}
