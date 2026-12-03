package ai.saniou.thread.network

import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * JVM/Android engine wiring: the policy must reach OkHttp's `Dns`/`ProxySelector`, and
 * the capability flags must describe the real library versions (ECH is absent).
 */
class EnginePolicyWiringTest {

    @Test
    fun anHttpProxyIsAppliedAsAnUnresolvedSocketAddress() {
        val selector = PolicyProxySelector(
            fixedPolicy(NetworkPolicy(proxy = HttpProxyConfig(HttpProxyType.Http, "proxy.test", 8080))),
            system = ProxySelector.of(InetSocketAddress("127.0.0.1", 1)),
        )

        val proxies = selector.select(URI("https://linux.do/"))

        assertEquals(1, proxies.size)
        assertEquals(Proxy.Type.HTTP, proxies[0].type())
        val address = proxies[0].address() as InetSocketAddress
        assertEquals("proxy.test", address.hostString)
        assertEquals(8080, address.port)
        assertTrue(address.isUnresolved)
    }

    @Test
    fun aSocksProxyKeepsItsType() {
        val selector = PolicyProxySelector(
            fixedPolicy(NetworkPolicy(proxy = HttpProxyConfig(HttpProxyType.Socks, "10.0.0.2", 1080))),
            system = ProxySelector.of(InetSocketAddress("127.0.0.1", 1)),
        )

        val proxy = selector.select(URI("https://linux.do/")).single()

        assertEquals(Proxy.Type.SOCKS, proxy.type())
        assertEquals(1080, (proxy.address() as InetSocketAddress).port)
    }

    @Test
    fun proxyOffDelegatesToTheSystemSelector() {
        val systemProxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("system.test", 3128))
        val selector = PolicyProxySelector(
            fixedPolicy(NetworkPolicy.System),
            system = object : ProxySelector() {
                override fun select(uri: URI?): List<Proxy> = listOf(systemProxy)
                override fun connectFailed(uri: URI?, sa: java.net.SocketAddress?, ioe: java.io.IOException?) = Unit
            },
        )

        assertEquals(listOf(systemProxy), selector.select(URI("https://linux.do/")))
    }

    @Test
    fun theOkHttpEngineDeclaresItsRealCapabilities() {
        val capabilities = networkEngineCapabilities

        assertEquals("OkHttp", capabilities.engineName)
        assertTrue(capabilities.dohDns)
        assertTrue(capabilities.proxy)
        // Verified: Ktor 3.6.2 / OkHttp 4.12.0 expose no ECH setting.
        assertFalse(capabilities.ech)
    }

    @Test
    fun aPolicyWithoutProxyNeverProducesAProxy() {
        val selector = PolicyProxySelector(fixedPolicy(NetworkPolicy.System), system = null)

        assertEquals(listOf(Proxy.NO_PROXY), selector.select(URI("https://linux.do/")))
    }
}

private fun fixedPolicy(policy: NetworkPolicy): NetworkPolicyProvider =
    object : NetworkPolicyProvider {
        override fun current(): NetworkPolicy = policy
    }
