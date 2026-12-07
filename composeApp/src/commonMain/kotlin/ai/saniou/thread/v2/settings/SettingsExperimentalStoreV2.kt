package ai.saniou.thread.v2.settings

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
 * It is deliberately separate from [SettingsStoreV2]: an experimental tap counter or
 * a flag write must not grow the appearance store's dispatch table, and a failed
 * write rolls back only these three booleans.
 */
class SettingsExperimentalStoreV2(
    private val dependencies: SettingsDependenciesV2,
    private val scope: CoroutineScope,
    initialState: SettingsExperimentalV2 = SettingsExperimentalV2(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<SettingsExperimentalV2> = mutableState.asStateFlow()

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
                onSuccess = { dispatch(SettingsExperimentalEventV2.Loaded(it)) },
                onFailure = { error ->
                    dispatch(
                        SettingsExperimentalEventV2.LoadFailed(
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

    fun dispatch(event: SettingsExperimentalEventV2) {
        val reduction = SettingsExperimentalReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.save?.let(::persist)
    }

    private fun persist(save: SettingsExperimentalSaveV2) {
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
                            SettingsExperimentalEventV2.SaveSucceeded(
                                revision = save.revision,
                                preferences = save.preferences,
                            ),
                        )
                    },
                    onFailure = { error ->
                        dispatch(
                            SettingsExperimentalEventV2.SaveFailed(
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
