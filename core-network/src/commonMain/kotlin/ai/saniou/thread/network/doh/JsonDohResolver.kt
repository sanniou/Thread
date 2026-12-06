package ai.saniou.thread.network.doh

import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

/**
 * RFC 8484 JSON-over-HTTPS resolver (`GET ?name=&type=A`, `Accept: application/dns-json`).
 *
 * Behaviour:
 * - Providers are tried in list order. Transport failures, non-2xx HTTP responses, malformed
 *   bodies and non-zero DNS statuses other than NXDOMAIN fall through to the next provider.
 *   NXDOMAIN (`Status: 3`) is returned immediately as [DohException.NxDomain] because it is a
 *   real answer, not a provider outage.
 * - Answers are normalized and cached in memory per `host + type`. Cache lifetime is
 *   `min(cacheTtlMillis, smallest answer TTL)`; a zero TTL disables caching for that response.
 *   A status-0 response with no answers (NODATA) is cached for `cacheTtlMillis`, which is the only
 *   negative caching this foundation does — NXDOMAIN itself is never cached.
 * - Nothing is synthesized: an empty `Answer` array is a successful empty result, and no record is
 *   invented from the `Question` section.
 * - With one configured provider its own failure is returned unchanged; with several, the result is
 *   [DohException.AllProvidersFailed] carrying one cause per attempt.
 *
 * Bootstrap constraint: [DohProvider.bootstrapIps] are not used to open sockets, so a provider
 * whose endpoint host is the queried hostname is skipped (it would have to resolve itself before
 * it could answer). Bootstrapping a provider host therefore requires a different provider in the
 * list or system DNS.
 *
 * The caller owns timeouts, retries and the underlying [HttpClient]; this class only adds
 * provider fallback and the in-memory cache. Concurrent [resolve] calls for the same key are not
 * single-flighted, so two cold calls may both hit the network; the cache is still consistent.
 *
 * [health] receives one [DohAttempt] per real provider round trip (cache hits do not record),
 * which is what the Network settings diagnostics shows as the engine's last-used provider and
 * latency.
 */
/** One live DoH cache record, already reduced to what the diagnostics line shows. */
data class DohCacheEntry(
    val hostname: String,
    val recordType: String,
    val remainingTtlMillis: Long,
    val addresses: List<String>,
)

class JsonDohResolver(
    private val httpClient: HttpClient,
    providers: List<DohProvider>,
    private val cacheTtlMillis: Long = DEFAULT_CACHE_TTL_MILLIS,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val maxCacheEntries: Int = DEFAULT_MAX_CACHE_ENTRIES,
    private val health: DohHealthStore = DohHealthStore.NoOp,
) : DohResolver {

    private val providers: List<DohProvider> = providers.toList()

    init {
        require(this.providers.isNotEmpty()) { "At least one DoH provider is required" }
        require(cacheTtlMillis >= 0) { "cacheTtlMillis must not be negative" }
        require(maxCacheEntries > 0) { "maxCacheEntries must be positive" }
    }

    private val cacheLock = Mutex()
    private val cache = LinkedHashMap<String, CacheEntry>()

    override suspend fun resolve(
        hostname: String,
        type: DohRecordType,
    ): Result<List<DohAnswer>> {
        val host = DohHostname.normalize(hostname)
            ?: return Result.failure(DohException.InvalidHostname(hostname))
        val cacheKey = "$host|${type.wireName}"

        cached(cacheKey)?.let { return Result.success(it) }

        val failures = mutableListOf<Throwable>()
        for (provider in providers) {
            if (provider.endpointHostname == host) continue
            val startedAt = now()
            val outcome = query(provider, host, type)
            val elapsed = (now() - startedAt).coerceAtLeast(0L)
            when (outcome) {
                is Outcome.Success -> {
                    health.record(
                        DohAttempt(provider.name, host, true, elapsed, now()),
                    )
                    store(cacheKey, outcome.answers)
                    return Result.success(outcome.answers)
                }
                is Outcome.NxDomain -> {
                    health.record(
                        DohAttempt(
                            provider.name,
                            host,
                            success = false,
                            latencyMillis = elapsed,
                            atEpochMillis = now(),
                            error = "NXDOMAIN",
                        ),
                    )
                    return Result.failure(DohException.NxDomain(host, provider.name))
                }
                is Outcome.Failure -> {
                    health.record(
                        DohAttempt(
                            provider.name,
                            host,
                            success = false,
                            latencyMillis = elapsed,
                            atEpochMillis = now(),
                            error = outcome.error.message ?: outcome.error.toString(),
                        ),
                    )
                    failures += outcome.error
                }
            }
        }

        if (failures.isEmpty()) {
            // Every provider was skipped because it would have to resolve itself.
            return Result.failure(
                DohException.AllProvidersFailed(host, type, emptyList()),
            )
        }
        // A single attempt is its own failure; wrapping it would only hide the real cause.
        if (failures.size == 1) return Result.failure(failures.single())
        return Result.failure(DohException.AllProvidersFailed(host, type, failures))
    }

    /** Drops every cached answer; the next [resolve] goes back to the network. */
    suspend fun clearCache() {
        cacheLock.withLock { cache.clear() }
    }

    /**
     * Live cache contents for the Settings diagnostics: every entry that has not expired yet.
     *
     * This is the same map [resolve] reads, so the count a user sees is the count that is
     * actually answering lookups — no parallel bookkeeping that could drift.
     */
    suspend fun cacheEntries(): List<DohCacheEntry> = cacheLock.withLock {
        val nowMillis = now()
        cache.mapNotNull { (key, entry) ->
            val remaining = entry.expiresAtMillis - nowMillis
            if (remaining <= 0) return@mapNotNull null
            val separator = key.lastIndexOf('|')
            DohCacheEntry(
                hostname = if (separator > 0) key.substring(0, separator) else key,
                recordType = if (separator > 0) key.substring(separator + 1) else "",
                remainingTtlMillis = remaining,
                addresses = entry.answers.addressData(),
            )
        }.sortedBy { it.hostname }
    }

    private suspend fun query(
        provider: DohProvider,
        host: String,
        type: DohRecordType,
    ): Outcome {
        val (status, body) = try {
            val response = httpClient.get(provider.endpoint) {
                url {
                    parameters.append("name", host)
                    parameters.append("type", type.wireName)
                }
                accept(DOH_JSON_CONTENT_TYPE)
            }
            response.status to response.bodyAsText()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            return Outcome.Failure(DohException.TransportError(provider.name, error))
        }

        if (!status.isSuccess()) {
            return Outcome.Failure(DohException.HttpError(provider.name, status.value))
        }

        val payload = try {
            JSON.decodeFromString(DohResponseDto.serializer(), body)
        } catch (error: Throwable) {
            return Outcome.Failure(
                DohException.MalformedResponse(provider.name, "body is not DoH JSON", error),
            )
        }

        return when (val dnsStatus = payload.status) {
            null -> Outcome.Failure(
                DohException.MalformedResponse(provider.name, "missing Status field"),
            )
            0 -> Outcome.Success(
                DohAnswers.normalize(payload.answer.orEmpty()),
            )
            STATUS_NXDOMAIN -> Outcome.NxDomain
            else -> Outcome.Failure(
                DohException.ServerError(provider.name, dnsStatus, payload.comment),
            )
        }
    }

    private suspend fun cached(key: String): List<DohAnswer>? = cacheLock.withLock {
        val entry = cache[key] ?: return@withLock null
        if (entry.expiresAtMillis <= now()) {
            cache.remove(key)
            return@withLock null
        }
        entry.answers
    }

    private suspend fun store(key: String, answers: List<DohAnswer>) {
        val lifetime = cacheLifetimeMillis(answers)
        if (lifetime <= 0) return
        val expiresAt = now() + lifetime
        cacheLock.withLock {
            if (!cache.containsKey(key) && cache.size >= maxCacheEntries) {
                cache.keys.firstOrNull()?.let { cache.remove(it) }
            }
            cache[key] = CacheEntry(answers, expiresAt)
        }
    }

    private fun cacheLifetimeMillis(answers: List<DohAnswer>): Long {
        if (cacheTtlMillis <= 0) return 0
        if (answers.isEmpty()) return cacheTtlMillis
        val smallestTtlMillis = answers.minOf { it.ttl } * 1_000
        return minOf(cacheTtlMillis, smallestTtlMillis)
    }

    private class CacheEntry(val answers: List<DohAnswer>, val expiresAtMillis: Long)

    private sealed interface Outcome {
        class Success(val answers: List<DohAnswer>) : Outcome
        data object NxDomain : Outcome
        class Failure(val error: Throwable) : Outcome
    }

    companion object {
        const val DEFAULT_CACHE_TTL_MILLIS: Long = 60_000
        const val DEFAULT_MAX_CACHE_ENTRIES: Int = 256
        private const val STATUS_NXDOMAIN = 3
        private val DOH_JSON_CONTENT_TYPE = ContentType.parse("application/dns-json")

        private val JSON = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
        }
    }
}

@Serializable
private data class DohResponseDto(
    @SerialName("Status") val status: Int? = null,
    @SerialName("Answer") val answer: List<DohAnswerDto>? = null,
    @SerialName("Comment") val comment: String? = null,
)
