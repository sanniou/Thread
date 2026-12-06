package ai.saniou.thread.network.doh

import ai.saniou.thread.network.NetworkPolicyProvider
import ai.saniou.thread.network.SaniouHttpClient
import io.ktor.client.HttpClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** The seam [DohHostResolver] exposes to a platform engine; `null` means "use the platform resolver". */
fun interface DohHostLookup {
    suspend fun resolve(hostname: String): List<String>?
}

/**
 * Bridges the app's [NetworkPolicyProvider] into a blocking platform resolver (OkHttp's
 * `Dns` on JVM/Android).
 *
 * - Reads the policy on every lookup, so changing the provider in Settings applies to the
 *   next connection without rebuilding clients or restarting the app.
 * - Returns `null` whenever DoH is off, the host is an IP literal, or resolution failed /
 *   returned no address records. Callers then fall back to the platform resolver, which is
 *   exactly the pre-DoH behaviour.
 * - Reuses one [JsonDohResolver] per provider chain, so its TTL cache survives across
 *   lookups. The chain changes only when the persisted setting changes.
 * - The DoH probe client is a plain [SaniouHttpClient] (system DNS); it must never use this
 *   resolver or the bootstrap would recurse.
 */
class DohHostResolver(
    private val policy: NetworkPolicyProvider,
    private val clientFactory: () -> HttpClient = { SaniouHttpClient() },
    private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) : DohHostLookup {
    private val lock = Mutex()
    private var cachedChain: List<DohProvider>? = null
    private var cachedResolver: DohResolver? = null
    private var probeClient: HttpClient? = null

    /** Address literals for [hostname], or `null` to use the platform resolver. */
    override suspend fun resolve(hostname: String): List<String>? {
        val chain = policy.current().doh.providers
        if (chain.isEmpty()) return null
        if (DohHostname.isIpLiteral(hostname)) return null
        val resolver = resolverFor(chain)
        val answers = withTimeoutOrNull(timeoutMillis) {
            resolver.resolve(hostname, DohRecordType.A)
        }?.getOrNull() ?: return null
        return answers.addressData().takeIf { it.isNotEmpty() }
    }

    /**
     * Cache contents of the resolver the engine is currently using, or an empty list when
     * no lookup has happened yet (or the chain is DoH-off).
     */
    suspend fun cacheEntries(): List<DohCacheEntry> =
        (cachedResolver as? JsonDohResolver)?.cacheEntries().orEmpty()

    /** Drops every cached answer; the next connection resolves again. */
    suspend fun clearCache() {
        (cachedResolver as? JsonDohResolver)?.clearCache()
    }

    /** Releases the probe client if a lookup ever created one. Idempotent. */
    fun close() {
        probeClient?.let { runCatching { it.close() } }
        probeClient = null
        cachedResolver = null
        cachedChain = null
    }

    private suspend fun resolverFor(chain: List<DohProvider>): DohResolver = lock.withLock {
        cachedResolver?.let { existing ->
            if (cachedChain == chain) return existing
        }
        val client = probeClient ?: clientFactory().also { probeClient = it }
        val created = JsonDohResolver(
            httpClient = client,
            providers = chain,
            health = policy.dohHealth(),
        )
        cachedChain = chain
        cachedResolver = created
        return created
    }

    companion object {
        /** Bounded so a dead provider cannot hang OkHttp's dispatcher thread forever. */
        const val DEFAULT_TIMEOUT_MILLIS: Long = 5_000
    }
}
