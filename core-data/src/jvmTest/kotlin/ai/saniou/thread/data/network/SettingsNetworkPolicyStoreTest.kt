package ai.saniou.thread.data.network

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.network.EdgeSelectionPolicy
import ai.saniou.thread.network.HttpProxyType
import ai.saniou.thread.network.NetworkPolicy
import ai.saniou.thread.network.doh.DohProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The pure mapping is the contract between Settings keys and the engine policy; a
 * regression here silently disables DoH or applies a proxy nobody asked for.
 */
class SettingsNetworkPolicyStoreTest {

    @Test
    fun defaultsAreTheSystemPolicy() {
        val policy = SettingsNetworkPolicyStore.buildPolicy(null, null, null, null, null)

        assertEquals(NetworkPolicy.System, policy)
        assertNull(policy.proxy)
        assertTrue(policy.doh.providers.isEmpty())
    }

    @Test
    fun aBuiltInProviderBecomesTheHeadOfTheFallbackChain() {
        val policy = SettingsNetworkPolicyStore.buildPolicy("cloudflare", "", "off", "", 0)

        assertEquals(DohProvider.Cloudflare, policy.doh.providers.first())
        assertTrue(policy.doh.providers.size > 1)
        assertEquals(
            policy.doh.providers.size,
            policy.doh.providers.distinctBy { it.endpoint }.size,
        )
        assertNull(policy.proxy)
    }

    @Test
    fun aCustomProviderRequiresAUsableEndpoint() {
        val ok = SettingsNetworkPolicyStore.buildPolicy(
            providerKey = "custom",
            customUrl = "https://dns.example.test/dns-query",
            proxyTypeKey = "off",
            proxyHost = null,
            proxyPort = 0,
        )
        assertEquals("dns.example.test", ok.doh.providers.first().endpointHostname)
        assertEquals("自定义", ok.doh.providers.first().name)

        val invalid = SettingsNetworkPolicyStore.buildPolicy(
            providerKey = "custom",
            customUrl = "http://dns.example.test/dns-query",
            proxyTypeKey = "off",
            proxyHost = null,
            proxyPort = 0,
        )
        assertTrue(invalid.doh.providers.isEmpty(), "a non-https endpoint must not disable the platform path")
    }

    @Test
    fun anHttpProxyIsApplied() {
        val policy = SettingsNetworkPolicyStore.buildPolicy("off", "", "http", "127.0.0.1", 7890)

        val proxy = policy.proxy
        assertEquals(HttpProxyType.Http, proxy?.type)
        assertEquals("127.0.0.1", proxy?.host)
        assertEquals(7890, proxy?.port)
    }

    @Test
    fun aSocksProxyIsApplied() {
        val policy = SettingsNetworkPolicyStore.buildPolicy("off", "", "socks", "10.0.0.2", 1080)

        assertEquals(HttpProxyType.Socks, policy.proxy?.type)
    }

    @Test
    fun anIncompleteProxyFallsBackToNoProxy() {
        assertNull(SettingsNetworkPolicyStore.buildPolicy("off", "", "http", "", 7890).proxy)
        assertNull(SettingsNetworkPolicyStore.buildPolicy("off", "", "http", "127.0.0.1", 0).proxy)
        assertNull(SettingsNetworkPolicyStore.buildPolicy("off", "", "http", "http://x", 80).proxy)
        assertNull(SettingsNetworkPolicyStore.buildPolicy("off", "", "unknown", "x", 80).proxy)
    }

    @Test
    fun measuredOrderingAndTheVpnGuardDefaultOff() {
        val policy = SettingsNetworkPolicyStore.buildPolicy(null, null, null, null, null)

        assertEquals(EdgeSelectionPolicy.Off, policy.edgeSelection)
        assertFalse(policy.edgeSelection.enabled)
        assertFalse(policy.edgeSelection.pauseOnVpn)
    }

    @Test
    fun theEdgeSwitchesComeFromTheirOwnKeys() {
        val policy = SettingsNetworkPolicyStore.buildPolicy(
            SettingsNetworkPolicyStore.RawPolicy(
                providerKey = null,
                customUrl = null,
                proxyType = null,
                proxyHost = null,
                proxyPort = null,
                edgeSelectionEnabled = true,
                vpnGuardEnabled = true,
            ),
        )

        assertEquals(EdgeSelectionPolicy(enabled = true, pauseOnVpn = true), policy.edgeSelection)
    }

    @Test
    fun theStoreAppliesTheEdgeSwitchesFromPersistedKeys() = runTest {
        val repository = FakeNetworkSettingsRepository()
        val store = SettingsNetworkPolicyStore(
            settingsRepository = repository,
            scope = CoroutineScope(coroutineContext + SupervisorJob()),
        )

        repository.put(NetworkSettingsKeys.EDGE_SELECT, true)
        repository.put(NetworkSettingsKeys.VPN_GUARD, true)
        repository.flush()
        advanceUntilIdle()

        assertEquals(EdgeSelectionPolicy(enabled = true, pauseOnVpn = true), store.current().edgeSelection)
        // The live cache starts empty, and clearing it must not throw.
        assertTrue(store.edgeOrders().isEmpty())
        store.clearEdgeOrders()
    }

    @Test
    fun aVpnScanIsRealAndStamped() = runTest {
        val store = SettingsNetworkPolicyStore(
            settingsRepository = FakeNetworkSettingsRepository(),
            scope = CoroutineScope(coroutineContext + SupervisorJob()),
        )

        val snapshot = store.refreshVpn()

        // The JVM detector exists, so the scan must report itself as supported and stamped;
        // whether this host has a tunnel is left to the classifier test.
        assertTrue(snapshot.supported)
        assertTrue(snapshot.checkedAtMillis != null)
        store.close()
    }

    @Test
    fun theStoreAppliesPersistedValuesWithoutARebuild() = runTest {
        val repository = FakeNetworkSettingsRepository()
        // A child scope on the test dispatcher: close() cancels only this scope.
        val store = SettingsNetworkPolicyStore(
            settingsRepository = repository,
            scope = CoroutineScope(coroutineContext + SupervisorJob()),
        )

        assertEquals(NetworkPolicy.System, store.current())

        repository.put(NetworkSettingsKeys.PROVIDER, "google")
        repository.put(NetworkSettingsKeys.PROXY_TYPE, "http")
        repository.put(NetworkSettingsKeys.PROXY_HOST, "proxy.test")
        repository.put(NetworkSettingsKeys.PROXY_PORT, 3128)
        repository.flush()

        advanceUntilIdle()

        assertEquals(DohProvider.Google, store.current().doh.providers.first())
        assertEquals("proxy.test", store.current().proxy?.host)
        assertEquals(3128, store.current().proxy?.port)
        store.close()
    }
}

/** Minimal observable repository: each key is a flow the store can combine. */
private class FakeNetworkSettingsRepository : SettingsRepository {
    private val values = mutableMapOf<String, MutableStateFlow<Any?>>()

    fun put(key: String, value: Any?) {
        values.getOrPut(key) { MutableStateFlow(null) }.value = value
    }

    fun flush() = Unit

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
        values.getOrPut(key) { MutableStateFlow(null) } as Flow<T?>

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        put(key, value)
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: KType): T? =
        values[key]?.value as T?
}
