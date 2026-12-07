package ai.saniou.thread.v2.app

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The background refresh gate.
 *
 * The bug it fixes is real: the desktop loop ticks immediately on start, so
 * quitting and relaunching refreshed everything again — including the reader
 * schedule, which is the expensive part.
 */
class RefreshGateV2Test {

    private fun gate(
        now: () -> Long,
        intervalMillis: Long = 15 * 60 * 1000L,
        store: MutableSettings? = MutableSettings(),
    ) = PersistedRefreshGateV2(settings = store, intervalMillis = intervalMillis, now = now)

    @Test
    fun theFirstTickOfAFreshInstallIsAllowed() = runTest {
        assertTrue(gate(now = { 1_000L }).allow())
    }

    @Test
    fun aRestartInsideTheIntervalSkipsTheTick() = runTest {
        val store = MutableSettings()
        val clock = longArrayOf(0L)
        val first = gate(now = { clock[0] }, store = store)
        first.record()

        // Restart 30 s later: the previous session already refreshed.
        clock[0] = 30_000L
        val second = gate(now = { clock[0] }, store = store)
        assertEquals(false, second.allow())
    }

    @Test
    fun aRestartAfterTheIntervalRunsAgain() = runTest {
        val store = MutableSettings()
        val clock = longArrayOf(0L)
        gate(now = { clock[0] }, store = store).record()

        clock[0] = 15 * 60 * 1000L + 1L
        assertTrue(gate(now = { clock[0] }, store = store).allow())
    }

    @Test
    fun aClockThatMovedBackwardsStillRefreshes() = runTest {
        val store = MutableSettings()
        // Recorded at a future time (VM restore, timezone correction).
        gate(now = { 9_000_000L }, store = store).record()
        // Now the clock reads earlier than the stored value.
        assertTrue(
            gate(now = { 1_000L }, store = store).allow(),
            "a backwards clock must not stall refresh forever",
        )
    }

    @Test
    fun aHostWithNoSettingsStoreRefreshesEveryTime() = runTest {
        val storeless = PersistedRefreshGateV2(settings = null, intervalMillis = 1L, now = { 0L })
        assertTrue(storeless.allow())
        storeless.record()
        assertTrue(storeless.allow())
    }

    @Test
    fun aGatedRefreshRunsTheTickAndRecordsOnlyWhenItActuallyRan() = runTest {
        val store = MutableSettings()
        val clock = longArrayOf(0L)
        var ticks = 0

        runGatedRefreshV2(gate(now = { clock[0] }, store = store)) { ticks += 1 }
        assertEquals(1, ticks)
        assertEquals(0L, store.values[LastBackgroundTickKeyV2])
        // (record() stores the clock value, not a boolean.)

        // Still inside the interval: the tick must not run again.
        clock[0] = 1_000L
        runGatedRefreshV2(gate(now = { clock[0] }, store = store)) { ticks += 1 }
        assertEquals(1, ticks)
    }

    @Test
    fun aSkippedTickDoesNotOverwriteTheRecordedTime() = runTest {
        val store = MutableSettings()
        val clock = longArrayOf(0L)
        runGatedRefreshV2(gate(now = { clock[0] }, store = store)) { }
        clock[0] = 5_000L
        runGatedRefreshV2(gate(now = { clock[0] }, store = store)) { }
        assertEquals(0L, store.values[LastBackgroundTickKeyV2])
        // (record() stores the clock value, not a boolean.)
    }
}

/** In-memory settings store; the gate only ever reads/writes one Long key. */
internal class MutableSettings(
    val values: MutableMap<String, Any> = mutableMapOf(),
) : ai.saniou.thread.domain.repository.SettingsRepository {
    override suspend fun <T : Any> saveValue(
        key: String,
        value: T?,
        type: kotlin.reflect.KType,
    ) {
        if (value == null) values.remove(key) else values[key] = value
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: kotlin.reflect.KType): T? =
        values[key] as T?

    override fun <T : Any> observeValue(
        key: String,
        type: kotlin.reflect.KType,
    ): kotlinx.coroutines.flow.Flow<T?> = kotlinx.coroutines.flow.flowOf(
        @Suppress("UNCHECKED_CAST") (values[key] as T?),
    )
}
