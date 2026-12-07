package ai.saniou.thread.network.edge

import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Measures how long one already-resolved address takes to answer.
 *
 * Returns the round trip in milliseconds, or `null` when the candidate did not answer
 * within [timeoutMillis]. Implementations must be side-effect free: a probe is a
 * reachability measurement, never a request for the resource being fetched.
 */
fun interface EdgeProber {
    suspend fun probe(host: String, address: String, timeoutMillis: Long): Long?
}

/** One resolved address and the latency this selector actually measured for it. */
data class EdgeOrderEntry(
    val address: String,
    /** Measured round trip in milliseconds; `null` means "not measured" (never a guess). */
    val latencyMillis: Long?,
)

/** What the diagnostics page shows for one host: the order and when it was measured. */
data class EdgeOrderSnapshot(
    val host: String,
    val entries: List<EdgeOrderEntry>,
    val measuredAtMillis: Long,
    val expiresAtMillis: Long,
) {
    val orderedAddresses: List<String>
        get() = entries.map(EdgeOrderEntry::address)
}

/**
 * Measured edge ordering for one host's resolved address list.
 *
 * The reference races Cloudflare edges inside a bundled Rust gateway
 * (`CFluxDo/core/doh_proxy/src/select.rs`). Thread has no gateway: OkHttp already tries
 * the `Dns` answer in list order, so the honest native equivalent is to measure the
 * candidates we were given and hand them back fastest-first.
 *
 * Contract:
 * - **Never turns a working request into a failing one.** Every probe is bounded by
 *   [probeTimeoutMillis] and the whole race by one more slice; a timeout, an exception or
 *   an empty result returns [addresses] untouched. Nothing is cached in that case, so the
 *   next lookup may try again.
 * - **The cache is keyed by host + policy fingerprint + address set and expires.** A
 *   changed DoH chain, a changed answer set or an elapsed TTL forces a new measurement, so
 *   a winner from a network the user left cannot pin the host forever.
 * - **Off means untouched.** The caller (the engine) only invokes this when the persisted
 *   setting is on; a disabled setting never reaches a probe.
 * - **Suppression wins.** [suppression] returning a reason (a VPN tunnel, see
 *   `VpnGuard`) returns the list untouched and records nothing.
 *
 * The result is sorted stably: measured candidates by latency, then unmeasured ones in
 * their original order, so a host with more addresses than [maxCandidates] still gets a
 * usable answer.
 */
class MeasuredEdgeSelector(
    private val prober: EdgeProber,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    val ttlMillis: Long = DEFAULT_TTL_MILLIS,
    private val probeTimeoutMillis: Long = DEFAULT_PROBE_TIMEOUT_MILLIS,
    private val maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
    private val maxCandidates: Int = DEFAULT_MAX_CANDIDATES,
    private val suppression: () -> String? = { null },
    /** Runs before a measurement; the production wiring refreshes the VPN state here. */
    private val beforeMeasure: () -> Unit = {},
) {
    init {
        require(ttlMillis > 0) { "ttlMillis must be positive, was $ttlMillis" }
        require(probeTimeoutMillis > 0) { "probeTimeoutMillis must be positive" }
        require(maxConcurrency > 0) { "maxConcurrency must be positive" }
        require(maxCandidates > 0) { "maxCandidates must be positive" }
    }

    private data class Cached(
        val policyKey: String,
        val addresses: Set<String>,
        val entries: List<EdgeOrderEntry>,
        val measuredAtMillis: Long,
        val expiresAtMillis: Long,
    )

    private val lock = Mutex()
    private val cache = LinkedHashMap<String, Cached>()

    /**
     * Orders [addresses] for [host]. [policyKey] identifies the resolver configuration
     * that produced them; a different key invalidates the cached order.
     */
    suspend fun order(host: String, addresses: List<String>, policyKey: String): List<String> {
        if (addresses.size < 2) return addresses
        if (suppression() != null) return addresses
        beforeMeasure()
        // Re-check after the refresh hook: the tunnel may have appeared just now.
        if (suppression() != null) return addresses

        val now = clock()
        cachedOrder(host, addresses, policyKey, now)?.let { return it }

        val candidates = addresses.distinct().take(maxCandidates)
        val measured = measure(host, candidates)
        if (measured.none { it.latencyMillis != null }) {
            // Zero real results: leave the list exactly as the resolver produced it.
            return addresses
        }
        val complete = measured + addresses
            .filterNot { it in candidates }
            .map { EdgeOrderEntry(it, latencyMillis = null) }
        // Stable sort keeps unmeasured candidates in resolver order.
        val sorted = complete.sortedBy { it.latencyMillis ?: Long.MAX_VALUE }
        val measuredAt = clock()
        lock.withLock {
            cache[host] = Cached(
                policyKey = policyKey,
                addresses = addresses.toSet(),
                entries = sorted,
                measuredAtMillis = measuredAt,
                expiresAtMillis = measuredAt + ttlMillis,
            )
            dropExpired(measuredAt)
        }
        return reorder(addresses, sorted)
    }

    /** Live, unexpired measurements; the diagnostics row renders exactly this. */
    suspend fun snapshot(): List<EdgeOrderSnapshot> {
        val now = clock()
        return lock.withLock {
            dropExpired(now)
            cache.map { (host, entry) ->
                EdgeOrderSnapshot(
                    host = host,
                    entries = entry.entries,
                    measuredAtMillis = entry.measuredAtMillis,
                    expiresAtMillis = entry.expiresAtMillis,
                )
            }.sortedBy(EdgeOrderSnapshot::host)
        }
    }

    /** Drops every measured order; the next lookup measures again. */
    suspend fun invalidate() {
        lock.withLock { cache.clear() }
    }

    private suspend fun cachedOrder(
        host: String,
        addresses: List<String>,
        policyKey: String,
        now: Long,
    ): List<String>? {
        val entry = lock.withLock { cache[host] } ?: return null
        if (entry.policyKey != policyKey) return null
        if (entry.expiresAtMillis <= now) return null
        if (entry.addresses != addresses.toSet()) return null
        return reorder(addresses, entry.entries)
    }

    private suspend fun measure(host: String, candidates: List<String>): List<EdgeOrderEntry> {
        val gate = Semaphore(maxConcurrency)
        val raced = withTimeoutOrNull(probeTimeoutMillis + RACE_OVERHEAD_MILLIS) {
            coroutineScope {
                candidates.map { address ->
                    async {
                        gate.withPermit {
                            val latency = try {
                                withTimeoutOrNull(probeTimeoutMillis) {
                                    prober.probe(host, address, probeTimeoutMillis)
                                }
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (_: Throwable) {
                                null
                            }
                            EdgeOrderEntry(address, latency)
                        }
                    }
                }.awaitAll()
            }
        }
        return raced ?: candidates.map { EdgeOrderEntry(it, latencyMillis = null) }
    }

    /** Stable sort: measured by latency, then unmeasured in resolver order. */
    private fun reorder(addresses: List<String>, entries: List<EdgeOrderEntry>): List<String> {
        val byAddress = entries.associateBy(EdgeOrderEntry::address)
        return addresses.sortedBy { byAddress[it]?.latencyMillis ?: Long.MAX_VALUE }
    }

    private fun dropExpired(now: Long) {
        val iterator = cache.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value.expiresAtMillis <= now) iterator.remove()
        }
    }

    companion object {
        /** Five minutes: long enough to amortize the race, short enough to follow a network change. */
        const val DEFAULT_TTL_MILLIS: Long = 5 * 60_000

        /** One candidate's budget. The whole race is bounded by this plus the overhead slice. */
        const val DEFAULT_PROBE_TIMEOUT_MILLIS: Long = 600

        const val DEFAULT_MAX_CONCURRENCY: Int = 6
        const val DEFAULT_MAX_CANDIDATES: Int = 6

        /** Slack for scheduling so the outer bound cannot cut a probe that would have answered. */
        private const val RACE_OVERHEAD_MILLIS: Long = 200
    }
}

/**
 * The platform's TCP reachability probe, or `null` when this target cannot race addresses
 * (Darwin/browser engines own resolution and expose no hook).
 */
expect fun platformEdgeProber(): EdgeProber?
