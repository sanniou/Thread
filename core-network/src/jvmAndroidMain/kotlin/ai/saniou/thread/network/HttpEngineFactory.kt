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
        dns = PolicyDohDns(DohHostResolver(policy))
        config {
            proxySelector(PolicyProxySelector(policy))
        }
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
