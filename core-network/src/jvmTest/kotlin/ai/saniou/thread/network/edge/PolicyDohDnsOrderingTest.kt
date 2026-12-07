package ai.saniou.thread.network.edge

import ai.saniou.thread.network.EdgeSelectionPolicy
import ai.saniou.thread.network.NetworkPolicy
import ai.saniou.thread.network.NetworkPolicyProvider
import ai.saniou.thread.network.PolicyDohDns
import ai.saniou.thread.network.doh.DohHostLookup
import kotlinx.coroutines.test.runTest
import okhttp3.Dns
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The engine seam: a disabled setting must not probe at all, an enabled one must hand
 * OkHttp the measured order, and every failure path must return the resolver's list.
 */
class PolicyDohDnsOrderingTest {

    private val first = "10.0.0.1"
    private val second = "10.0.0.2"

    private class FakeLookup(var answers: List<String>?) : DohHostLookup {
        override suspend fun resolve(hostname: String): List<String>? = answers
    }

    private class CountingProber(var latencies: Map<String, Long?> = emptyMap()) : EdgeProber {
        var calls: Int = 0
            private set

        override suspend fun probe(host: String, address: String, timeoutMillis: Long): Long? {
            calls += 1
            return latencies[address]
        }
    }

    private fun provider(
        policy: NetworkPolicy,
        selector: MeasuredEdgeSelector?,
    ): NetworkPolicyProvider = object : NetworkPolicyProvider {
        override fun current(): NetworkPolicy = policy
        override fun edgeSelector(): MeasuredEdgeSelector? = selector
    }

    private fun dns(
        answers: List<String>,
        policy: NetworkPolicy,
        selector: MeasuredEdgeSelector?,
    ) = PolicyDohDns(
        resolver = FakeLookup(answers),
        policy = provider(policy, selector),
        system = neverSystem,
    )

    private fun literal(address: String): InetAddress = InetAddress.getByName(address)

    private val neverSystem: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            error("system resolver must not be consulted")
    }

    private val fixedSystem: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> = listOf(literal(first))
    }

    @Test
    fun aDisabledSettingReturnsTheResolverListUntouched() = runTest {
        val prober = CountingProber(mapOf(first to 90L, second to 5L))
        val selector = MeasuredEdgeSelector(prober)

        val result = dns(
            answers = listOf(first, second),
            policy = NetworkPolicy.System,
            selector = selector,
        ).lookup("linux.do")

        assertEquals(listOf(literal(first), literal(second)), result)
        assertEquals(0, prober.calls, "off must never reach the prober")
    }

    @Test
    fun anEnabledSettingReturnsTheMeasuredOrder() = runTest {
        val prober = CountingProber(mapOf(first to 90L, second to 5L))
        val selector = MeasuredEdgeSelector(prober)

        val result = dns(
            answers = listOf(first, second),
            policy = NetworkPolicy(edgeSelection = EdgeSelectionPolicy(enabled = true)),
            selector = selector,
        ).lookup("linux.do")

        assertEquals(listOf(literal(second), literal(first)), result)
        assertEquals(2, prober.calls)
    }

    @Test
    fun anEnabledSettingWithoutASelectorLeavesTheListAlone() = runTest {
        val result = dns(
            answers = listOf(first, second),
            policy = NetworkPolicy(edgeSelection = EdgeSelectionPolicy(enabled = true)),
            selector = null,
        ).lookup("linux.do")

        assertEquals(listOf(literal(first), literal(second)), result)
    }

    @Test
    fun aFailingRaceFallsBackToTheResolverOrder() = runTest {
        val selector = MeasuredEdgeSelector(EdgeProber { _, _, _ -> error("network down") })

        val result = dns(
            answers = listOf(first, second),
            policy = NetworkPolicy(edgeSelection = EdgeSelectionPolicy(enabled = true)),
            selector = selector,
        ).lookup("linux.do")

        assertEquals(listOf(literal(first), literal(second)), result)
    }

    @Test
    fun aSuppressedRaceLeavesTheListAlone() = runTest {
        val prober = CountingProber(mapOf(first to 90L, second to 5L))
        val selector = MeasuredEdgeSelector(prober, suppression = { "tailscale0" })

        val result = dns(
            answers = listOf(first, second),
            policy = NetworkPolicy(
                edgeSelection = EdgeSelectionPolicy(enabled = true, pauseOnVpn = true),
            ),
            selector = selector,
        ).lookup("linux.do")

        assertEquals(listOf(literal(first), literal(second)), result)
        assertEquals(0, prober.calls)
    }

    @Test
    fun anEmptyDohAnswerStillUsesTheSystemResolver() = runTest {
        val dns = PolicyDohDns(
            resolver = FakeLookup(emptyList()),
            policy = provider(
                NetworkPolicy(edgeSelection = EdgeSelectionPolicy(enabled = true)),
                null,
            ),
            system = fixedSystem,
        )

        assertEquals(listOf(literal(first)), dns.lookup("linux.do"))
    }
}
