package ai.saniou.thread.v2.intake

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Settings key holding the fingerprints the user said "不再提示" to. */
const val ClipboardSuppressedKeyV2: String = "clipboard_suppressed_links_v1"

/**
 * Holds [ClipboardIntakeStateV2] and persists only the suppression list.
 *
 * The offer itself is deliberately *not* persisted: a link offered before the app
 * closed must not reappear on the next launch as if the user had just copied it.
 *
 * A null [settings] keeps suppressions in memory for the session, which is the
 * honest behaviour of a host with no store — the card still works, it just cannot
 * promise to remember.
 */
class ClipboardIntakeStoreV2(
    private val settings: SettingsRepository?,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(ClipboardIntakeStateV2())
    val state: StateFlow<ClipboardIntakeStateV2> = mutableState.asStateFlow()

    fun start() {
        val repository = settings ?: return
        scope.launch {
            val stored = runCatching {
                repository.getValue<List<String>>(ClipboardSuppressedKeyV2)
            }.getOrNull().orEmpty()
            if (stored.isNotEmpty()) {
                dispatch(ClipboardIntakeEventV2.RestoreSuppressed(stored.toSet()))
            }
        }
    }

    fun dispatch(event: ClipboardIntakeEventV2) {
        val previous = mutableState.value
        val next = ClipboardIntakeReducerV2.reduce(previous, event)
        mutableState.value = next
        // Only a suppression changes what has to survive a restart.
        if (next.suppressed != previous.suppressed) persist(next.suppressed)
    }

    private fun persist(suppressed: Set<String>) {
        val repository = settings ?: return
        scope.launch {
            runCatching { repository.saveValue(ClipboardSuppressedKeyV2, suppressed.toList()) }
        }
    }
}
