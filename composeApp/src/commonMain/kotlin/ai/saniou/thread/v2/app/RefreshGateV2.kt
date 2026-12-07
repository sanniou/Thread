package ai.saniou.thread.v2.app

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import kotlinx.coroutines.CancellationException

/**
 * Decides whether a periodic background tick may run now.
 *
 * The whole point is surviving a restart: a process that has just started must not
 * immediately run the refresh it already ran ten seconds before it was closed. The
 * gate owns the timestamp, the caller owns the work.
 */
interface RefreshGateV2 {
    /** True when a tick is due; a gate that cannot read its timestamp allows the tick. */
    suspend fun allow(): Boolean

    /** Records that a tick actually ran, so the next [allow] is measured from now. */
    suspend fun record()
}

/** Settings key holding the last completed tick, in epoch milliseconds. */
const val LastBackgroundTickKeyV2: String = "background_refresh_last_tick_v1"

/**
 * [RefreshGateV2] backed by [SettingsRepository].
 *
 * [now] is injected so a test can move the clock instead of sleeping. A null
 * repository means the host has no settings store: the gate then allows every tick
 * (the old behaviour) rather than pretending to remember a time it cannot persist.
 */
class PersistedRefreshGateV2(
    private val settings: SettingsRepository?,
    private val intervalMillis: Long,
    private val now: () -> Long,
) : RefreshGateV2 {

    override suspend fun allow(): Boolean {
        val repository = settings ?: return true
        val last = try {
            repository.getValue<Long>(LastBackgroundTickKeyV2)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            return true
        } ?: return true
        // A clock that moved backwards (timezone/DST correction, VM restore) must not
        // stall refresh forever: a negative elapsed time counts as due.
        return now() - last >= intervalMillis || now() < last
    }

    override suspend fun record() {
        val repository = settings ?: return
        try {
            repository.saveValue(LastBackgroundTickKeyV2, now())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // A failed write means the next start refreshes once more; never fatal.
        }
    }
}

/**
 * Runs [tick] only when [gate] allows it, then records the run.
 *
 * Kept separate from both the bridge and the cycle so the "did it actually run"
 * rule has one implementation and one test.
 */
suspend fun runGatedRefreshV2(
    gate: RefreshGateV2?,
    tick: suspend () -> Unit,
) {
    if (gate != null && !gate.allow()) return
    tick()
    gate?.record()
}
