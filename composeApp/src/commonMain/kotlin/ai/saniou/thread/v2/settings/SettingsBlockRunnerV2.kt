package ai.saniou.thread.v2.settings

import ai.saniou.thread.domain.model.block.BlockHideMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

/**
 * Executes the 屏蔽规则 slice's effects.
 *
 * Own runner and own mutex, for the same reason backup and storage have theirs: a slow rule
 * write must not block an appearance save, and a failed write must not roll anything else back.
 * Every path ends by feeding the repository's own answer back into the reducer, so the list on
 * screen is what the store actually holds — never an optimistic row.
 */
internal class SettingsBlockRunnerV2(
    private val dependencies: SettingsDependenciesV2,
    private val scope: CoroutineScope,
    private val dispatch: (SettingsEventV2) -> Unit,
) {
    private val mutex = Mutex()

    fun execute(effect: SettingsEffectV2) {
        when (effect) {
            SettingsEffectV2.LoadBlocks -> load()
            is SettingsEffectV2.BlockWrite -> write(effect.write)
            else -> Unit
        }
    }

    private fun load() {
        scope.launch {
            mutex.withLock {
                dependencies.blockRules().fold(
                    onSuccess = { state ->
                        dispatch(
                            SettingsBlockEventV2.BlocksLoaded(
                                rules = state.rules,
                                hideMode = state.hideMode,
                            ),
                        )
                    },
                    onFailure = { error -> dispatch(SettingsBlockEventV2.BlocksLoadFailed(messageOf(error))) },
                )
            }
        }
    }

    private fun write(write: SettingsBlockEffectV2) {
        scope.launch {
            mutex.withLock {
                val result = try {
                    when (write) {
                        is SettingsBlockEffectV2.AddKeyword ->
                            dependencies.addKeywordRule(write.keywords, write.scope)
                        is SettingsBlockEffectV2.AddUser ->
                            dependencies.addUserRule(write.userName, write.scope)
                        is SettingsBlockEffectV2.RemoveRule -> dependencies.removeBlockRule(write.id)
                        is SettingsBlockEffectV2.SaveHideMode ->
                            dependencies.saveBlockHideMode(write.mode)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    Result.failure(error)
                }
                result.fold(
                    onSuccess = { state ->
                        dispatch(
                            SettingsBlockEventV2.BlockWriteSucceeded(
                                rules = state.rules,
                                hideMode = state.hideMode,
                            ),
                        )
                    },
                    onFailure = { error ->
                        dispatch(SettingsBlockEventV2.BlockWriteFailed(messageOf(error)))
                    },
                )
            }
        }
    }

    private fun messageOf(error: Throwable): String = error.message ?: "屏蔽规则写入失败"
}

/** The mode the settings section shows when the port has no stored value yet. */
internal val FallbackBlockHideMode: BlockHideMode = BlockHideMode.TIP
