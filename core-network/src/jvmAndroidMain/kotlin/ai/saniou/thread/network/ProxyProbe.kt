package ai.saniou.thread.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlin.time.Clock

/**
 * OkHttp probe: a dedicated engine with the candidate proxy and basic credentials.
 *
 * It must not go through [SaniouHttpClient] — that client's engine reads the *saved* policy
 * and would test the proxy already in use instead of the one being typed. Redirects are
 * disabled so the reported status is the proxy's first answer.
 */
actual fun platformProxyProbe(): ProxyProbe? = OkHttpProxyProbe()

private class OkHttpProxyProbe : ProxyProbe {

    override suspend fun probe(request: ProxyProbeRequest): ProxyProbeResult {
        val config = request.proxy
        val engine = OkHttp.create {
            config {
                proxy(
                    java.net.Proxy(
                        when (config.type) {
                            HttpProxyType.Http -> java.net.Proxy.Type.HTTP
                            HttpProxyType.Socks -> java.net.Proxy.Type.SOCKS
                        },
                        java.net.InetSocketAddress.createUnresolved(config.host, config.port),
                    ),
                )
                proxyAuthenticator { _, response ->
                    if (response.request.header("Proxy-Authorization") != null) return@proxyAuthenticator null
                    if (!config.hasCredentials) return@proxyAuthenticator null
                    response.request.newBuilder()
                        .header(
                            "Proxy-Authorization",
                            okhttp3.Credentials.basic(
                                config.username.orEmpty(),
                                config.password.orEmpty(),
                            ),
                        )
                        .build()
                }
                followRedirects(false)
                followSslRedirects(false)
                connectTimeout(request.timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
                readTimeout(request.timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
        }
        val client = HttpClient(engine) {
            install(HttpTimeout) {
                requestTimeoutMillis = request.timeoutMillis
                connectTimeoutMillis = request.timeoutMillis
                socketTimeoutMillis = request.timeoutMillis
            }
            expectSuccess = false
        }
        val startedAt = Clock.System.now().toEpochMilliseconds()
        return try {
            val response = client.get(request.url)
            // A body read proves the tunnel carries payload, not only headers.
            response.bodyAsText()
            ProxyProbeResult(
                success = true,
                statusCode = response.status.value,
                latencyMillis = (Clock.System.now().toEpochMilliseconds() - startedAt).coerceAtLeast(0),
                detail = "代理可用：${response.status.value}",
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            ProxyProbeResult(
                success = false,
                statusCode = null,
                latencyMillis = (Clock.System.now().toEpochMilliseconds() - startedAt).coerceAtLeast(0),
                detail = error.describeProbeFailure(),
            )
        } finally {
            client.close()
        }
    }
}

private fun Throwable.describeProbeFailure(): String {
    val name = this::class.simpleName ?: "错误"
    val text = message?.take(160)
    return if (text.isNullOrBlank()) name else "$name: $text"
}
