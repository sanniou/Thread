package ai.saniou.thread.v2.inbox

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Executes [InboxEffectV2]s and owns Inbox state.
 *
 * [start] subscribes to the bounded repository flow once; every DB change
 * (mark-read, delete, undo/restore) re-emits through it, so the store never has
 * to invent rows. Optimistic state in the reducer covers the latency between the
 * user action and the next emission.
 */
class InboxStoreV2(
    private val dependencies: InboxDependenciesV2,
    private val scope: CoroutineScope,
    initialState: InboxStateV2 = InboxStateV2(),
    private val limit: Int = 50,
) {
    private val mutableState = MutableStateFlow(initialState)
    val state: StateFlow<InboxStateV2> = mutableState.asStateFlow()

    private var collectJob: Job? = null

    fun start() {
        if (collectJob?.isActive == true) return
        collectJob = scope.launch {
            dependencies.observe(limit)
                .catch { error ->
                    dispatch(InboxEventV2.LoadFailed(error.message ?: "加载收件箱失败"))
                }
                .collect { items -> dispatch(InboxEventV2.Loaded(items)) }
        }
    }

    fun stop() {
        collectJob?.cancel()
        collectJob = null
    }

    fun dispatch(event: InboxEventV2) {
        val reduction = InboxReducerV2.reduce(mutableState.value, event)
        if (reduction.state != mutableState.value) mutableState.value = reduction.state
        reduction.effects.forEach(::execute)
    }

    private fun execute(effect: InboxEffectV2) {
        when (effect) {
            is InboxEffectV2.OpenItem -> dependencies.openItem(effect.item)
            is InboxEffectV2.PersistRead -> scope.launch {
                dependencies.markRead(effect.id)
                    .onFailure { dispatch(InboxEventV2.MarkReadFailed(effect.id, it.message)) }
            }

            InboxEffectV2.PersistAllRead -> scope.launch {
                dependencies.markAllRead()
                    .onFailure { dispatch(InboxEventV2.MarkAllReadFailed(it.message)) }
            }

            is InboxEffectV2.DeleteRow -> scope.launch {
                dependencies.delete(effect.item.id)
                    .onFailure { dispatch(InboxEventV2.DeleteFailed(effect.item.id, it.message)) }
            }

            is InboxEffectV2.RestoreRow -> scope.launch {
                dependencies.restore(effect.event)
            }

            is InboxEffectV2.Notify -> Unit
        }
    }
}
