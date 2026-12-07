package ai.saniou.thread.v2.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ai.saniou.thread.domain.model.consent.ConsentState

/**
 * Executes the 第三方服务 effects of Settings → 网络.
 *
 * Split out of [SettingsStoreV2] like the other slices so the store stays a dispatcher. Two
 * invariants it owns:
 *
 * - **Writes are serialized.** The repository writes two settings keys (asked + consented);
 *   two concurrent answers could interleave and lose one. One mutex, one writer.
 * - **The confirmed state is read back, not guessed.** After a write the runner re-reads
 *   [SettingsDependenciesV2.consentState] and dispatches it, so the row shows what the
 *   transport gate will actually see — including a revocation that removed an id.
 */
internal class SettingsConsentRunnerV2(
    private val dependencies: SettingsDependenciesV2,
    private val scope: CoroutineScope,
    private val dispatch: (SettingsEventV2) -> Unit,
) {
    private val saveMutex = Mutex()
    private var loadJob: Job? = null
    private var stopped = false

    fun execute(effect: SettingsEffectV2) {
        if (stopped) return
        when (effect) {
            SettingsEffectV2.LoadConsent -> load()
            is SettingsEffectV2.SaveConsent -> save(effect)
            else -> Unit
        }
    }

    fun stop() {
        stopped = true
        loadJob?.cancel()
        loadJob = null
    }

    private fun load() {
        if (loadJob != null) return
        loadJob = scope.launch {
            guarded { dependencies.consentState() }.fold(
                onSuccess = { loaded -> dispatch(ConsentEventV2.ConsentLoaded(loaded)) },
                onFailure = { error ->
                    dispatch(
                        ConsentEventV2.ConsentLoadFailed(
                            error.message ?: "读取第三方服务设置失败",
                        ),
                    )
                },
            )
            loadJob = null
        }
    }

    private fun save(effect: SettingsEffectV2.SaveConsent) {
        scope.launch {
            saveMutex.withLock {
                val write = guarded {
                    dependencies.answerConsent(listOf(effect.service), effect.consented)
                }
                write.fold(
                    onSuccess = {
                        // Re-read: a revoke removed an id, and the row must show that, not the
                        // optimistic answer the reader tapped.
                        guarded { dependencies.consentState() }.fold(
                            onSuccess = { state ->
                                dispatch(
                                    ConsentEventV2.ConsentSaveSucceeded(
                                        serviceId = effect.service.id,
                                        revision = effect.revision,
                                        state = state,
                                    ),
                                )
                            },
                            onFailure = { error: Throwable ->
                                dispatch(
                                    ConsentEventV2.ConsentSaveFailed(
                                        serviceId = effect.service.id,
                                        revision = effect.revision,
                                        message = "已保存，但重新读取失败：${error.message ?: "未知错误"}",
                                    ),
                                )
                            },
                        )
                    },
                    onFailure = { error: Throwable ->
                        dispatch(
                            ConsentEventV2.ConsentSaveFailed(
                                serviceId = effect.service.id,
                                revision = effect.revision,
                                message = error.message ?: "第三方服务设置未保存",
                            ),
                        )
                    },
                )
            }
        }
    }

    /** A port that throws is a failure, not a crash; cancellation still propagates. */
    private suspend fun <T> guarded(block: suspend () -> Result<T>): Result<T> = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Throwable) {
        Result.failure(error)
    }
}
