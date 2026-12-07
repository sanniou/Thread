package ai.saniou.thread.v2.update

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Executes [UpdateEffectV2]s and owns the update slice's state.
 *
 * One in-flight check and one in-flight transfer at a time: the reducer already refuses a
 * second one, and holding the job here means [stop] really cancels the socket rather than
 * leaving a download writing into a disposed composition.
 */
class UpdateStoreV2(
    private val dependencies: UpdateDependenciesV2,
    private val scope: CoroutineScope,
    initialState: UpdateUiStateV2 = UpdateUiStateV2(),
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<UpdateUiStateV2> = mutableState.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var policyJob: Job? = null
    private var stopped = false

    fun start() {
        if (stopped) return
        policyJob = scope.launch {
            dependencies.observePolicy().collect { policy ->
                dispatch(UpdateEventV2.PolicySaved(policy))
            }
        }
    }

    fun stop() {
        if (stopped) return
        stopped = true
        checkJob?.cancel()
        checkJob = null
        // A download that is still running must be cancelled through the port so the partial
        // file is deleted; cancelling the coroutine alone would leave it on disk.
        if (downloadJob?.isActive == true) dependencies.cancelDownload()
        downloadJob?.cancel()
        downloadJob = null
        policyJob?.cancel()
        policyJob = null
    }

    fun dispatch(event: UpdateEventV2) {
        if (stopped) return
        val reduction = UpdateReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: UpdateEffectV2) {
        when (effect) {
            UpdateEffectV2.Check -> runCheck()
            is UpdateEffectV2.SavePolicy -> savePolicy(effect.policy)
            is UpdateEffectV2.Download -> runDownload(effect.release)
            UpdateEffectV2.Cancel -> {
                dependencies.cancelDownload()
                downloadJob?.cancel()
                downloadJob = null
            }

            is UpdateEffectV2.OpenPackage -> openPackage(effect.path)
            is UpdateEffectV2.CopyDownloadLink -> copyDownloadLink(effect.url)
        }
    }

    private fun runCheck() {
        checkJob?.cancel()
        checkJob = scope.launch {
            val result = try {
                dependencies.check()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                ai.saniou.thread.domain.model.update.UpdateCheckResult.Failed(
                    error.message ?: "检查更新失败",
                )
            }
            dispatch(UpdateEventV2.CheckFinished(result))
        }
    }

    private fun savePolicy(policy: ai.saniou.thread.domain.model.update.UpdatePolicy) {
        scope.launch {
            dependencies.setPolicy(policy).fold(
                onSuccess = { dispatch(UpdateEventV2.PolicySaved(policy)) },
                onFailure = { error ->
                    dispatch(UpdateEventV2.PolicyFailed(error.message ?: "更新策略保存失败"))
                },
            )
        }
    }

    private fun runDownload(release: ai.saniou.thread.domain.model.update.UpdateRelease) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val result = try {
                dependencies.download(release) { received, total ->
                    dispatch(UpdateEventV2.DownloadProgressed(received, total))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
            result.fold(
                onSuccess = { path -> dispatch(UpdateEventV2.DownloadFinished(path)) },
                onFailure = { error ->
                    dispatch(UpdateEventV2.DownloadFailed(error.message ?: "下载失败"))
                },
            )
        }
    }

    private fun copyDownloadLink(url: String) {
        val message = dependencies.copyText(url).fold(
            onSuccess = { "下载链接已复制" },
            onFailure = { error -> error.message?.takeIf { it.isNotBlank() } ?: "复制下载链接失败" },
        )
        dispatch(UpdateEventV2.CopyDownloadLinkSettled(message))
    }

    private fun openPackage(path: String) {
        scope.launch {
            val result = try {
                dependencies.openPackage(path)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
            result.fold(
                onSuccess = { message -> dispatch(UpdateEventV2.OpenPackageFinished(message)) },
                onFailure = { error ->
                    dispatch(UpdateEventV2.OpenPackageFailed(error.message ?: "无法打开安装包"))
                },
            )
        }
    }
}
