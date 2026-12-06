package ai.saniou.thread.network

import ai.saniou.thread.network.doh.DohHostLookup
import ai.saniou.thread.network.doh.DohHostResolver
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.okhttp.OkHttp
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import kotlinx.coroutines.runBlocking
import okhttp3.Dns

/**
 * Shared JVM/Android engine: both targets use Ktor's OkHttp engine, so the policy wiring
 * lives here once instead of drifting between the two source sets.
 *
 * The two hooks are read per request, not captured once:
 * - [PolicyDohDns.lookup] asks the policy for the current DoH chain on every lookup, so a
 *   provider change applies to the next connection. When DoH is off it delegates to
 *   `Dns.SYSTEM`, which is OkHttp's own default resolver.
 * - [PolicyProxySelector.select] asks the policy for the current proxy on every connection.
 *   When the proxy is off it delegates to the JVM's default selector, preserving the exact
 *   pre-policy behaviour (including a system-configured proxy).
 *
 * ECH is not wired: OkHttp 4.12 exposes no Encrypted Client Hello setting. See
 * [NetworkEngineCapabilities].
 */
actual val HttpEngineFactory: HttpClientEngineFactory<*> = OkHttp

actual fun createSaniouHttpEngine(policy: NetworkPolicyProvider): HttpClientEngine =
    OkHttp.create {
        dns = PolicyDohDns(policy.dohLookup() ?: DohHostResolver(policy))
        config {
            proxySelector(PolicyProxySelector(policy))
            proxyAuthenticator(PolicyProxyAuthenticator(policy))
            disableRedirectFollowing()
        }
    }

actual fun createSaniouHttpEngineWithoutPolicy(): HttpClientEngine =
    OkHttp.create {
        config { disableRedirectFollowing() }
    }

actual val networkEngineCapabilities: NetworkEngineCapabilities = NetworkEngineCapabilities(
    engineName = "OkHttp",
    dohDns = true,
    proxy = true,
    ech = false,
)

/**
 * OkHttp's `Dns` is blocking by contract (it runs on OkHttp's dispatcher threads), so the
 * suspend resolver is bridged with `runBlocking`. The DoH probe client is a separate
 * OkHttp engine with its own threads, so this cannot deadlock against itself.
 */
internal class PolicyDohDns(
    private val resolver: DohHostLookup,
    private val system: Dns = Dns.SYSTEM,
) : Dns {

    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = runCatching { runBlocking { resolver.resolve(hostname) } }
            .getOrNull()
            ?: return system.lookup(hostname)
        val parsed = addresses.mapNotNull { literal ->
            // Literals never trigger a DNS query; a malformed one is simply dropped.
            runCatching { InetAddress.getByName(literal) }.getOrNull()
        }
        return parsed.ifEmpty { system.lookup(hostname) }
    }
}

/**
 * OkHttp follows redirects itself by default; the client-level `SaniouNetworkGuard` is the
 * only follower because it owns the hop limit and the cross-host credential policy.
 */
private fun okhttp3.OkHttpClient.Builder.disableRedirectFollowing() {
    followRedirects(false)
    followSslRedirects(false)
}

/**
 * Answers a proxy 407 with the credentials from the live policy.
 *
 * OkHttp invokes this synchronously on the connection thread and it must not block, so it
 * reads the already-mirrored policy snapshot. Returning `null` means "give up" and lets the
 * 407 surface as a real error instead of retrying forever.
 */
internal class PolicyProxyAuthenticator(
    private val policy: NetworkPolicyProvider,
) : okhttp3.Authenticator {

    override fun authenticate(route: okhttp3.Route?, response: okhttp3.Response): okhttp3.Request? {
        if (response.request.header("Proxy-Authorization") != null) return null
        val config = policy.current().proxy ?: return null
        if (!config.hasCredentials) return null
        val credential = okhttp3.Credentials.basic(
            config.username.orEmpty(),
            config.password.orEmpty(),
        )
        return response.request.newBuilder()
            .header("Proxy-Authorization", credential)
            .build()
    }
}

/**
 * Dynamic forward proxy. `null` policy means "ask the platform", which is exactly what
 * OkHttp's default selector does.
 */
internal class PolicyProxySelector(
    private val policy: NetworkPolicyProvider,
    private val system: ProxySelector? = ProxySelector.getDefault(),
) : ProxySelector() {

    override fun select(uri: URI): List<Proxy> {
        val config = policy.current().proxy
            ?: return system?.select(uri) ?: listOf(Proxy.NO_PROXY)
        val type = when (config.type) {
            HttpProxyType.Http -> Proxy.Type.HTTP
            HttpProxyType.Socks -> Proxy.Type.SOCKS
        }
        return listOf(Proxy(type, InetSocketAddress.createUnresolved(config.host, config.port)))
    }

    override fun connectFailed(uri: URI, sa: SocketAddress, ioe: IOException) {
        system?.connectFailed(uri, sa, ioe)
    }
}
