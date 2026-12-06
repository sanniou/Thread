package ai.saniou.thread.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The rate-limit row was "missing" because the app only reacted after a 429. These tests pin
 * the two things a real scheduler must do: cap concurrency per host and space a window, and
 * do it from the client plugin chain rather than from one repository.
 */
class RequestSchedulerTest {

    @Test
    fun concurrencyIsCappedPerHost() = runTest {
        val scheduler = RequestScheduler()
        val inFlight = AtomicCounter()
        val peak = AtomicPeak()
        val gate = CompletableDeferred<Unit>()
        val jobs = (1..6).map {
            async {
                scheduler.schedule("host.test", NetworkRateLimit(maxConcurrentPerHost = 2)) {
                    peak.record(inFlight.increment())
                    gate.await()
                    inFlight.decrement()
                }
            }
        }
        repeat(20) { yield() }

        assertEquals(2, peak.value, "only two requests may be in flight for one host")
        gate.complete(Unit)
        jobs.awaitAll()
        assertEquals(0, inFlight.value)
    }

    @Test
    fun theWindowDelaysTheRequestThatWouldExceedIt() = runTest {
        var now = 0L
        val waits = mutableListOf<Long>()
        val scheduler = RequestScheduler(
            clock = { now },
            delayFor = { millis ->
                waits += millis
                now += millis
            },
        )
        val limit = NetworkRateLimit(
            maxConcurrentPerHost = 4,
            maxRequestsPerWindow = 2,
            windowMillis = 10_000,
        )

        scheduler.schedule("host.test", limit) {}
        scheduler.schedule("host.test", limit) {}
        scheduler.schedule("host.test", limit) {}

        // The third request had to wait for the oldest admission to leave the window.
        assertEquals(listOf(10_000L), waits)
        assertEquals(10_000L, now)
    }

    @Test
    fun hostsAreLimitedIndependently() = runTest {
        var now = 0L
        val waits = mutableListOf<Long>()
        val scheduler = RequestScheduler(
            clock = { now },
            delayFor = { millis -> waits += millis; now += millis },
        )
        val limit = NetworkRateLimit(maxConcurrentPerHost = 4, maxRequestsPerWindow = 1, windowMillis = 5_000)

        scheduler.schedule("a.test", limit) {}
        scheduler.schedule("b.test", limit) {}

        assertTrue(waits.isEmpty(), "a different host must not wait behind another host's window")
    }

    @Test
    fun theClientPluginChainActuallyUsesTheScheduler() = runTest {
        val inFlight = AtomicCounter()
        val peak = AtomicPeak()
        val gate = CompletableDeferred<Unit>()
        val engine = MockEngine {
            peak.record(inFlight.increment())
            gate.await()
            inFlight.decrement()
            respond("ok")
        }
        // A host unique to this test: the production scheduler is process-wide.
        val host = "rate-limit-${System.nanoTime()}.test"
        val policy = policyOf(
            NetworkPolicy(rateLimit = NetworkRateLimit(maxConcurrentPerHost = 2)),
        )
        SaniouHttpClient(engine, policy, "discourse", SaniouTransportOptions(requestLog = null))
            .use { client ->
                val jobs = (1..4).map {
                    async { client.get("https://$host/x").bodyAsText() }
                }
                repeat(20) { yield() }
                assertEquals(2, peak.value)
                gate.complete(Unit)
                jobs.awaitAll()
            }
    }

    @Test
    fun aWindowOfZeroDisablesTheWindow() = runTest {
        val scheduler = RequestScheduler(clock = { 0L }, delayFor = { error("no wait expected") })
        val limit = NetworkRateLimit(maxConcurrentPerHost = 4, maxRequestsPerWindow = 0)

        repeat(50) { scheduler.schedule("host.test", limit) {} }
    }
}

internal class AtomicCounter {
    private val lock = Any()
    private var count = 0

    val value: Int
        get() = synchronized(lock) { count }

    fun increment(): Int = synchronized(lock) { ++count }

    fun decrement(): Int = synchronized(lock) { --count }
}

internal class AtomicPeak {
    private val lock = Any()
    private var peak = 0

    val value: Int
        get() = synchronized(lock) { peak }

    fun record(candidate: Int) = synchronized(lock) {
        if (candidate > peak) peak = candidate
    }
}
