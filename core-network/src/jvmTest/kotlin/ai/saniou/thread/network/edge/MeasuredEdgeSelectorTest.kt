package ai.saniou.thread.network.edge

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The measured ordering contract: fastest first, cached with a TTL, and a measurement that
 * produces nothing must leave the resolver's list exactly as it was.
 */
class MeasuredEdgeSelectorTest {

    private val a = "10.0.0.1"
    private val b = "10.0.0.2"
    private val c = "10.0.0.3"

    /** Deterministic prober: [latencies] wins, anything missing times out. */
    private class FakeProber(
        var latencies: Map<String, Long?> = emptyMap(),
        var fail: Boolean = false,
    ) : EdgeProber {
        var calls: Int = 0
            private set
        val probed: MutableList<String> = mutableListOf()

        override suspend fun probe(host: String, address: String, timeoutMillis: Long): Long? {
            calls += 1
            probed += address
            if (fail) error("probe exploded")
            return latencies[address]
        }
    }

    private fun selector(
        prober: EdgeProber,
        clock: () -> Long = { 0L },
        ttlMillis: Long = 60_000,
        suppression: () -> String? = { null },
    ) = MeasuredEdgeSelector(
        prober = prober,
        clock = clock,
        ttlMillis = ttlMillis,
        probeTimeoutMillis = 200,
        suppression = suppression,
    )

    @Test
    fun candidatesComeBackFastestFirst() = runTest {
        val prober = FakeProber(mapOf(a to 90L, b to 12L, c to 40L))

        val ordered = selector(prober).order("linux.do", listOf(a, b, c), "doh")

        assertEquals(listOf(b, c, a), ordered)
        assertEquals(3, prober.calls)
    }

    @Test
    fun aCachedOrderIsReusedWithinTheTtl() = runTest {
        var now = 1_000L
        val prober = FakeProber(mapOf(a to 90L, b to 12L))
        val selector = selector(prober, clock = { now })

        assertEquals(listOf(b, a), selector.order("linux.do", listOf(a, b), "doh"))
        now += 59_000
        assertEquals(listOf(b, a), selector.order("linux.do", listOf(a, b), "doh"))

        assertEquals(2, prober.calls, "a fresh entry must not be measured again")
    }

    @Test
    fun anExpiredEntryIsMeasuredAgainAndANewWinnerTakesOver() = runTest {
        var now = 1_000L
        val prober = FakeProber(mapOf(a to 90L, b to 12L))
        val selector = selector(prober, clock = { now })

        assertEquals(listOf(b, a), selector.order("linux.do", listOf(a, b), "doh"))
        prober.latencies = mapOf(a to 5L, b to 80L)
        now += 60_001

        assertEquals(listOf(a, b), selector.order("linux.do", listOf(a, b), "doh"))
        assertEquals(4, prober.calls)
    }

    @Test
    fun aChangedPolicyKeyInvalidatesTheCache() = runTest {
        val prober = FakeProber(mapOf(a to 90L, b to 12L))
        val selector = selector(prober)

        selector.order("linux.do", listOf(a, b), "doh-cloudflare")
        prober.latencies = mapOf(a to 5L, b to 80L)
        val ordered = selector.order("linux.do", listOf(a, b), "doh-google")

        assertEquals(listOf(a, b), ordered)
        assertEquals(4, prober.calls)
    }

    @Test
    fun aChangedAddressSetInvalidatesTheCache() = runTest {
        val prober = FakeProber(mapOf(a to 90L, b to 12L, c to 1L))
        val selector = selector(prober)

        selector.order("linux.do", listOf(a, b), "doh")
        val ordered = selector.order("linux.do", listOf(a, b, c), "doh")

        assertEquals(listOf(c, b, a), ordered)
        assertEquals(5, prober.calls)
    }

    @Test
    fun zeroResultsLeaveTheListUntouchedAndAreNotCached() = runTest {
        val prober = FakeProber(latencies = emptyMap())
        val selector = selector(prober)

        assertEquals(listOf(a, b), selector.order("linux.do", listOf(a, b), "doh"))
        assertEquals(listOf(a, b), selector.order("linux.do", listOf(a, b), "doh"))

        assertEquals(4, prober.calls, "a failed race must retry on the next lookup")
        assertTrue(selector.snapshot().isEmpty(), "nothing measured, nothing claimed")
    }

    @Test
    fun aThrowingProberFallsBackToTheOriginalList() = runTest {
        val prober = FakeProber(fail = true)

        assertEquals(listOf(a, b), selector(prober).order("linux.do", listOf(a, b), "doh"))
    }

    @Test
    fun anUnmeasuredCandidateKeepsItsOriginalPositionAfterMeasuredOnes() = runTest {
        // c has no latency: it must not jump ahead of a measured 90ms candidate.
        val prober = FakeProber(mapOf(a to 90L, b to 12L))

        assertEquals(listOf(b, a, c), selector(prober).order("linux.do", listOf(a, b, c), "doh"))
    }

    @Test
    fun suppressionSkipsTheRaceEntirely() = runTest {
        val prober = FakeProber(mapOf(a to 90L, b to 12L))

        val ordered = selector(prober, suppression = { "tailscale0" })
            .order("linux.do", listOf(a, b), "doh")

        assertEquals(listOf(a, b), ordered)
        assertEquals(0, prober.calls)
    }

    @Test
    fun aSingleAddressIsNeverProbed() = runTest {
        val prober = FakeProber(mapOf(a to 90L))

        assertEquals(listOf(a), selector(prober).order("linux.do", listOf(a), "doh"))
        assertEquals(0, prober.calls)
    }

    @Test
    fun theSnapshotShowsTheOrderAndItsRemainingLife() = runTest {
        var now = 1_000L
        val prober = FakeProber(mapOf(a to 90L, b to 12L))
        val selector = selector(prober, clock = { now }, ttlMillis = 30_000)

        selector.order("linux.do", listOf(a, b), "doh")
        val snapshot = selector.snapshot().single()

        assertEquals("linux.do", snapshot.host)
        assertEquals(listOf(b, a), snapshot.orderedAddresses)
        assertEquals(listOf(12L, 90L), snapshot.entries.map(EdgeOrderEntry::latencyMillis))
        assertEquals(1_000L, snapshot.measuredAtMillis)
        assertEquals(31_000L, snapshot.expiresAtMillis)

        now += 30_001
        assertTrue(selector.snapshot().isEmpty(), "an expired entry is not shown as current")
    }

    @Test
    fun invalidateForcesTheNextLookupToMeasure() = runTest {
        val prober = FakeProber(mapOf(a to 90L, b to 12L))
        val selector = selector(prober)

        selector.order("linux.do", listOf(a, b), "doh")
        selector.invalidate()
        selector.order("linux.do", listOf(a, b), "doh")

        assertEquals(4, prober.calls)
    }
}
