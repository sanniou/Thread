package ai.saniou.thread.feature.settings

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

/**
 * Owns the 实验性 slice: load the persisted rows once, then serialize every save.
 *
 * It is deliberately separate from [SettingsStore]: an experimental tap counter or
 * a flag write must not grow the appearance store's dispatch table, and a failed
 * write rolls back only these three booleans.
 */
class SettingsExperimentalStore(
    private val dependencies: SettingsDependencies,
    private val scope: CoroutineScope,
    initialState: SettingsExperimental = SettingsExperimental(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SettingsExperimental> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var started = false
    private val saveMutex = Mutex()

    fun start() {
        if (started) return
        started = true
        loadJob = scope.launch {
            val result = try {
                dependencies.loadExperimentalPreferences()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                Result.failure(error)
            }
            result.fold(
                onSuccess = { dispatch(SettingsExperimentalEvent.Loaded(it)) },
                onFailure = { error ->
                    dispatch(
                        SettingsExperimentalEvent.LoadFailed(
                            error.message ?: "读取实验性设置失败",
                        ),
                    )
                },
            )
        }
    }

    fun stop() {
        loadJob?.cancel()
        loadJob = null
    }

    fun dispatch(event: SettingsExperimentalEvent) {
        val reduction = SettingsExperimentalReducer.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.save?.let(::persist)
    }

    private fun persist(save: SettingsExperimentalSave) {
        scope.launch {
            saveMutex.withLock {
                val result = try {
                    dependencies.saveExperimentalPreferences(save.preferences)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    Result.failure(error)
                }
                result.fold(
                    onSuccess = {
                        dispatch(
                            SettingsExperimentalEvent.SaveSucceeded(
                                revision = save.revision,
                                preferences = save.preferences,
                            ),
                        )
                    },
                    onFailure = { error ->
                        dispatch(
                            SettingsExperimentalEvent.SaveFailed(
                                revision = save.revision,
                                message = error.message,
                            ),
                        )
                    },
                )
            }
        }
    }
}
