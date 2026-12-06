package ai.saniou.thread.network

import de.jensklingenberg.ktorfit.Ktorfit
import de.jensklingenberg.ktorfit.converter.FlowConverterFactory
import de.jensklingenberg.ktorfit.ktorfit
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.compression.ContentEncodingConfig
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.logging.LoggingFormat
import io.ktor.client.request.header
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

fun SaniouKtorfit(
    baseUrl: String,
    networkPolicy: NetworkPolicyProvider? = null,
    sourceId: String? = null,
    transport: SaniouTransportOptions = SaniouTransportOptions(),
    clientConfig: HttpClientConfig<*>.() -> Unit = {}
): Ktorfit = SaniouKtorfit(
    baseUrl = baseUrl,
    httpClient = SaniouHttpClient(networkPolicy, sourceId, transport, clientConfig),
)

/** Injectable client boundary used by runtime connectors and recorded contract fixtures. */
fun SaniouKtorfit(baseUrl: String, httpClient: HttpClient): Ktorfit = ktorfit {
    baseUrl(baseUrl)
    httpClient(httpClient)
    converterFactories(
        FlowConverterFactory(),
        SaniouResponseConverterFactory(),
        WireConverterFactory()
    )
}

/**
 * The app's Ktor client.
 *
 * [networkPolicy] is the data-layer collaborator that owns DoH resolution, proxying and
 * provider health; when it is `null` (probes, tests, fixtures) the client uses the plain
 * platform engine, so a DoH probe can never recurse through its own resolver.
 */
fun SaniouHttpClient(
    networkPolicy: NetworkPolicyProvider? = null,
    sourceId: String? = null,
    transport: SaniouTransportOptions = SaniouTransportOptions(),
    clientConfig: HttpClientConfig<*>.() -> Unit = {},
): HttpClient {
    val engine = networkPolicy?.let(::createSaniouHttpEngine) ?: createSaniouHttpEngineWithoutPolicy()
    return HttpClient(engine) {
        installSaniouDefaults(networkPolicy, sourceId, transport)
        clientConfig()
    }
}

/** Allows JVM contract tests to run the exact production client against Ktor MockEngine. */
fun SaniouHttpClient(
    engine: HttpClientEngine,
    networkPolicy: NetworkPolicyProvider? = null,
    sourceId: String? = null,
    transport: SaniouTransportOptions = SaniouTransportOptions(),
    clientConfig: HttpClientConfig<*>.() -> Unit = {},
): HttpClient = HttpClient(engine) {
    installSaniouDefaults(networkPolicy, sourceId, transport)
    clientConfig()
}

/**
 * Transport-only client for callers that must not install the JSON/logging stack (the reader's
 * feed fetch). It still gets timeouts, rate limiting, the redirect guard and the request log,
 * because those are transport concerns and a feed refresh must not be the one path that can
 * ignore the user's network settings.
 */
fun SaniouBareHttpClient(
    networkPolicy: NetworkPolicyProvider? = null,
    sourceId: String? = null,
    transport: SaniouTransportOptions = SaniouTransportOptions(),
): HttpClient = HttpClient(
    networkPolicy?.let(::createSaniouHttpEngine) ?: createSaniouHttpEngineWithoutPolicy()
) {
    installSaniouTransportGuards(networkPolicy, sourceId, transport)
}

private fun HttpClientConfig<*>.installSaniouDefaults(
    networkPolicy: NetworkPolicyProvider?,
    sourceId: String?,
    transport: SaniouTransportOptions,
) {
    installSaniouTransportGuards(networkPolicy, sourceId, transport)

    install(ContentEncoding) {
        mode = ContentEncodingConfig.Mode.All
        gzip()
        deflate()
    }

    install(ContentNegotiation) {
        json(Json {
            prettyPrint = true
            isLenient = true
            ignoreUnknownKeys = true
        })
        val wireConverter = WireContentConverter()
        register(ContentType.Application.ProtoBuf, wireConverter)
        register(ContentType.Application.OctetStream, wireConverter)
    }
    install(DefaultRequest) {
        header(HttpHeaders.ContentType, ContentType.Application.Json)
    }
    install(Logging) {
        format = LoggingFormat.OkHttp
        logger = object : Logger {
            override fun log(message: String) {
                println(message)
            }
        }
        level = LogLevel.INFO
        sanitizeHeader { header ->
            header == HttpHeaders.Authorization ||
                header == HttpHeaders.Cookie ||
                header == HttpHeaders.SetCookie ||
                header.equals("User-Api-Key", ignoreCase = true)
        }
    }
}

/**
 * Installs the transport guard chain. Kept separate so the bare client (feed fetch) gets the
 * same protection without the JSON/logging stack.
 */
private fun HttpClientConfig<*>.installSaniouTransportGuards(
    networkPolicy: NetworkPolicyProvider?,
    sourceId: String?,
    transport: SaniouTransportOptions,
) {
    // Ktor's HttpRedirect plugin would follow a chain on its own (and the OkHttp engine would
    // do it before Ktor ever sees the 3xx), which would bypass the hop limit and the
    // cross-host credential stripping. Both are disabled; SaniouNetworkGuard is the only
    // follower.
    followRedirects = false
    install(SaniouNetworkGuard) {
        policy = networkPolicy
        this.sourceId = sourceId
        redirectPolicy = transport.redirectPolicy
        requestLog = transport.requestLog
        scheduler = transport.scheduler
        consentGate = transport.consentGate
        clock = transport.clock
    }
    // Empty config on purpose: the guard writes the capability per request from the live
    // policy, so a value edited in Settings applies to the next request.
    install(HttpTimeout)
}
