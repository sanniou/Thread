package ai.saniou.thread.network

import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.api.Send
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.setBody
import io.ktor.client.request.takeFrom
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.client.utils.EmptyContent
import io.ktor.http.content.OutgoingContent
import io.ktor.http.takeFrom
import kotlinx.coroutines.CancellationException
import kotlin.time.Clock

/**
 * Transport behaviour a client is built with. Redirect policy, log and scheduler are seams
 * so a contract test can observe them without rebuilding the plugin chain; production always
 * uses the defaults.
 */
data class SaniouTransportOptions(
    val redirectPolicy: NetworkRedirectPolicy = NetworkRedirectPolicy.Default,
    val requestLog: NetworkRequestLog? = NetworkRequestLog.shared,
    val scheduler: RequestScheduler = GlobalRequestScheduler.instance,
    val consentGate: ThirdPartyConsentGate = ThirdPartyConsentGate.AllowAll,
    val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
)

/** Configuration of [SaniouNetworkGuard]; one instance per Ktor client. */
class SaniouGuardConfig {
    /** Live policy provider; `null` for probe clients that must not consult the settings. */
    var policy: NetworkPolicyProvider? = null

    /** Source id of the client, used for per-source timeouts and the request log. */
    var sourceId: String? = null

    var redirectPolicy: NetworkRedirectPolicy = NetworkRedirectPolicy.Default

    var requestLog: NetworkRequestLog? = NetworkRequestLog.shared

    var scheduler: RequestScheduler = GlobalRequestScheduler.instance

    /**
     * Last line of defence for third-party consent: every request, including redirect hops and
     * background refreshes, is refused here when the user has not agreed to reach that host.
     */
    var consentGate: ThirdPartyConsentGate = ThirdPartyConsentGate.AllowAll

    var clock: () -> Long = { Clock.System.now().toEpochMilliseconds() }
}

/**
 * The one transport plugin every production client installs.
 *
 * It owns the four capabilities the audit found missing, in one place so a new client cannot
 * silently opt out of them:
 *
 * 1. **Timeouts** — `HttpTimeout` is installed with an empty config and this plugin writes the
 *    capability from the live policy on every request. That is what makes a Settings change
 *    apply to the *next* request instead of the next app start, and it is why the contract
 *    assert reads the capability at the engine boundary rather than the stored number.
 *    A request whose body is a one-shot stream (upload/download) keeps connect/socket
 *    timeouts but gets no whole-call budget: a large upload must not be killed mid-flight.
 *
 * 2. **Rate limiting** — every request (and every redirect hop) passes through
 *    [RequestScheduler] for its host, so the per-host concurrency/window cannot be bypassed
 *    by a page that fans out. The permit is held until response headers arrive; a streaming
 *    body is read by the caller after the permit is released, which is the only point a
 *    Ktor plugin can release it.
 *
 * 3. **Redirect policy** — the engine's own follower is disabled, so this handler sees every
 *    3xx. It follows at most [NetworkRedirectPolicy.maxHops], never downgrades https→http,
 *    never replays a body it cannot replay (307/308 + body), converts 301/302/303 to GET and
 *    strips `Authorization`/`Cookie`/`Proxy-Authorization` when the host changes. A chain
 *    that trips a limit returns the last 3xx to the caller instead of throwing.
 *
 * 4. **Request log** — one bounded, redacted entry per hop, for Settings → 网络 → 诊断.
 */
val SaniouNetworkGuard = createClientPlugin("SaniouNetworkGuard", ::SaniouGuardConfig) {
    val policy = pluginConfig.policy
    val sourceId = pluginConfig.sourceId
    val redirectPolicy = pluginConfig.redirectPolicy
    val log = pluginConfig.requestLog
    val scheduler = pluginConfig.scheduler
    val consentGate = pluginConfig.consentGate
    val clock = pluginConfig.clock

    onRequest { request, _ ->
        // Consent is checked here rather than at each call site: a page, a background refresh
        // and an image load all pass through this hook, so a declined service cannot be
        // reached by a code path that forgot to ask.
        consentGate.refusal(request.url.host, sourceId)?.let { reason ->
            throw ConsentRefusedException(request.url.host, reason)
        }
        val timeouts = policy?.current()?.timeoutsFor(sourceId) ?: NetworkTimeouts.Default
        // A streamed body has no predictable duration; only the handshake and idle socket
        // are bounded so a dead host still fails and a large upload still completes.
        val requestBudget = if (request.body.isStreamedBody()) null else timeouts.requestMillis
        // A per-request `timeout { }` is an explicit caller decision (a long upload, a slow
        // search); it wins over the policy for the fields it specifies, and the policy only
        // fills the rest. Without this merge, installing the guard would silently override
        // every call-site timeout in the app.
        val explicit = request.getCapabilityOrNull(HttpTimeoutCapability)
        request.setCapability(
            HttpTimeoutCapability,
            HttpTimeoutConfig(
                requestTimeoutMillis = explicit?.requestTimeoutMillis ?: requestBudget,
                connectTimeoutMillis = explicit?.connectTimeoutMillis ?: timeouts.connectMillis,
                socketTimeoutMillis = explicit?.socketTimeoutMillis ?: timeouts.socketMillis,
            ),
        )
    }

    on(Send) { initial ->
        val rateLimit = policy?.current()?.rateLimit ?: NetworkRateLimit.Default
        var current = initial
        var hops = 0
        while (true) {
            // A redirect can cross to another host, so the gate is re-checked per hop.
            consentGate.refusal(current.url.host, sourceId)?.let { reason ->
                throw ConsentRefusedException(current.url.host, reason)
            }
            val startedAt = clock()
            val call = try {
                scheduler.schedule(current.url.host, rateLimit) { proceed(current) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                log?.record(
                    method = current.method.value,
                    url = current.url.toString(),
                    status = null,
                    durationMillis = clock() - startedAt,
                    error = error.describe(),
                    sourceId = sourceId,
                    hops = hops,
                )
                throw error
            }
            log?.record(
                method = current.method.value,
                url = current.url.toString(),
                status = call.response.status.value,
                durationMillis = clock() - startedAt,
                sourceId = sourceId,
                hops = hops,
            )
            val next = redirectTarget(current, call.response.status, call.response.headers[HttpHeaders.Location])
                ?: return@on call
            if (hops >= redirectPolicy.maxHops) return@on call
            if ((call.response.status.value == 307 || call.response.status.value == 308) &&
                !canReplayBody(current)
            ) {
                return@on call
            }
            val crossHost = !next.host.equals(current.url.host, ignoreCase = true)
            if (crossHost && redirectPolicy.crossHost == CrossHostRedirect.Stop) return@on call
            if (current.url.protocol.name == "https" && next.protocol.name == "http" &&
                !redirectPolicy.allowHttpsDowngrade
            ) {
                return@on call
            }
            // The 3xx body is never needed; releasing its channel frees the connection.
            runCatching { call.response.bodyAsChannel().cancel(CancellationException("redirect")) }
            current = buildRedirectRequest(current, next, crossHost, call.response.status)
            hops += 1
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }
}

/**
 * Redirect target for [status]/[location], or `null` when the response is not a followable
 * redirect. Returning `null` is what makes the caller hand the real response back.
 */
internal fun redirectTarget(
    current: HttpRequestBuilder,
    status: HttpStatusCode,
    location: String?,
): URLBuilder? {
    if (status.value !in REDIRECT_CODES) return null
    val target = location?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val next = URLBuilder(current.url.build())
    return runCatching {
        next.takeFrom(target)
        next
    }.getOrNull()
}

/**
 * Builds the next hop.
 *
 * - `301/302/303` on a non-GET/HEAD method become GET with an empty body (RFC 9110 §15.4;
 *   browsers do the same, and replaying a POST body would duplicate a post).
 * - `307/308` keep the method only when the body is replayable; a streamed body stops here.
 * - Cross-host strips the credentials a foreign host must never receive.
 */
internal fun buildRedirectRequest(
    current: HttpRequestBuilder,
    target: URLBuilder,
    crossHost: Boolean,
    status: HttpStatusCode,
): HttpRequestBuilder {
    val next = HttpRequestBuilder().takeFrom(current)
    next.url.takeFrom(target.toString())
    if ((status.value == 301 || status.value == 302 || status.value == 303) &&
        current.method != HttpMethod.Get && current.method != HttpMethod.Head
    ) {
        next.method = HttpMethod.Get
        next.setBody(EmptyContent)
    }
    if (crossHost) {
        next.headers.remove(HttpHeaders.Authorization)
        next.headers.remove(HttpHeaders.Cookie)
        next.headers.remove(HttpHeaders.ProxyAuthorization)
        next.headers.remove(HttpHeaders.Host)
    }
    return next
}

/**
 * True when [location]/body cannot be replayed. The guard returns the 3xx instead of
 * silently sending a partial body, so a caller sees the server's real answer.
 */
internal fun canReplayBody(request: HttpRequestBuilder): Boolean = !request.body.isStreamedBody()

private fun Any?.isStreamedBody(): Boolean = when (this) {
    is OutgoingContent.ReadChannelContent -> true
    is OutgoingContent.WriteChannelContent -> true
    else -> false
}

private fun Throwable.describe(): String =
    (this::class.simpleName ?: "错误") + (message?.let { ": $it" } ?: "")

private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
