package ai.saniou.thread.v2.shell

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Raw text slot for the encoded workbench nav state.
 *
 * Desktop backs it with a file under the app storage directory; a host that does
 * not persist navigation simply never provides one. Implementations must not
 * throw on a missing slot ([read] returns null) and [write] failures are treated
 * as "not saved" by [WorkbenchNavPersisterV2] instead of crashing the UI.
 */
interface WorkbenchNavTextStoreV2 {
    fun read(): String?
    fun write(encoded: String)
}

/** Restores persisted navigation, or defaults when the slot is empty/corrupt. */
fun WorkbenchNavTextStoreV2.restoreWorkbenchNavV2(): WorkbenchNavState =
    WorkbenchNavCodecV2.decode(runCatching { read() }.getOrNull())

/**
 * Debounced writer for [WorkbenchNavState].
 *
 * Navigation changes on every keystroke inside the search field and every pane
 * drag frame, so writes are coalesced: the newest state is encoded immediately
 * (cheap, pure) but the file is only touched after [debounceMillis] of quiet.
 * [flush] is the close path and writes the pending state synchronously.
 */
class WorkbenchNavPersisterV2(
    private val scope: CoroutineScope,
    private val store: WorkbenchNavTextStoreV2,
    private val debounceMillis: Long = DefaultDebounceMillis,
) {
    private var pending: Job? = null
    private var latest: String? = null
    private var written: String? = null

    /** Schedules a debounced write; an identical document is a no-op. */
    fun submit(state: WorkbenchNavState) {
        val encoded = WorkbenchNavCodecV2.encode(state)
        if (encoded == latest) return
        latest = encoded
        pending?.cancel()
        pending = scope.launch {
            delay(debounceMillis)
            write(encoded)
        }
    }

    /** Writes the newest submitted state now; safe to call from a close handler. */
    fun flush() {
        pending?.cancel()
        pending = null
        latest?.let(::write)
    }

    private fun write(encoded: String) {
        if (encoded == written) return
        // A failed write keeps `written` stale so the next submit retries it.
        if (runCatching { store.write(encoded) }.isSuccess) written = encoded
    }

    companion object {
        const val DefaultDebounceMillis: Long = 500L
    }
}
