package ai.saniou.thread.feature.intake

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Settings key holding the fingerprints the user said "不再提示" to. */
const val ClipboardSuppressedKey: String = "clipboard_suppressed_links_v1"

/**
 * Holds [ClipboardIntakeState] and persists only the suppression list.
 *
 * The offer itself is deliberately *not* persisted: a link offered before the app
 * closed must not reappear on the next launch as if the user had just copied it.
 *
 * A null [settings] keeps suppressions in memory for the session, which is the
 * honest behaviour of a host with no store — the card still works, it just cannot
 * promise to remember.
 */
class ClipboardIntakeStore(
    private val settings: SettingsRepository?,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(ClipboardIntakeState())
    val state: StateFlow<ClipboardIntakeState> = mutableState.asStateFlow()

    fun start() {
        val repository = settings ?: return
        scope.launch {
            val stored = runCatching {
                repository.getValue<List<String>>(ClipboardSuppressedKey)
            }.getOrNull().orEmpty()
            if (stored.isNotEmpty()) {
                dispatch(ClipboardIntakeEvent.RestoreSuppressed(stored.toSet()))
            }
        }
    }

    fun dispatch(event: ClipboardIntakeEvent) {
        val previous = mutableState.value
        val next = ClipboardIntakeReducer.reduce(previous, event)
        mutableState.value = next
        // Only a suppression changes what has to survive a restart.
        if (next.suppressed != previous.suppressed) persist(next.suppressed)
    }

    private fun persist(suppressed: Set<String>) {
        val repository = settings ?: return
        scope.launch {
            runCatching { repository.saveValue(ClipboardSuppressedKey, suppressed.toList()) }
        }
    }
}
