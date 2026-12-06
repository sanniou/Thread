package ai.saniou.thread.data.network

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.network.NetworkRateLimit
import ai.saniou.thread.network.NetworkTimeouts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The engine reads timeouts, rate limits and proxy credentials from the same policy
 * snapshot; a mapping bug here silently ignores a saved setting, which is exactly how the
 * audit found "no timeout installed anywhere".
 */
class NetworkPolicyExtensionsTest {

    @Test
    fun storedTimeoutsBecomeThePolicyTimeouts() {
        val policy = SettingsNetworkPolicyStore.buildPolicy(
            SettingsNetworkPolicyStore.RawPolicy(
                providerKey = "off",
                customUrl = "",
                proxyType = "off",
                proxyHost = null,
                proxyPort = 0,
                timeoutConnect = 10_000,
                timeoutRequest = 120_000,
            ),
        )

        assertEquals(10_000, policy.timeouts.connectMillis)
        assertEquals(120_000, policy.timeouts.requestMillis)
        assertEquals(120_000, policy.timeouts.socketMillis)
    }

    @Test
    fun anOutOfRangeTimeoutFallsBackToTheDefault() {
        val policy = SettingsNetworkPolicyStore.buildPolicy(
            SettingsNetworkPolicyStore.RawPolicy(
                providerKey = "off",
                customUrl = "",
                proxyType = "off",
                proxyHost = null,
                proxyPort = 0,
                timeoutConnect = -1,
                timeoutRequest = 999_999,
            ),
        )

        assertEquals(NetworkTimeouts.DEFAULT_CONNECT_MILLIS, policy.timeouts.connectMillis)
        assertEquals(NetworkTimeouts.DEFAULT_REQUEST_MILLIS, policy.timeouts.requestMillis)
    }

    @Test
    fun onlyValidPerSourceOverridesAreApplied() {
        val policy = SettingsNetworkPolicyStore.buildPolicy(
            SettingsNetworkPolicyStore.RawPolicy(
                providerKey = "off",
                customUrl = "",
                proxyType = "off",
                proxyHost = null,
                proxyPort = 0,
                sourceTimeouts = mapOf("tieba" to 120_000, "discourse" to 10),
            ),
        )

        assertEquals(120_000, policy.timeoutsFor("tieba").requestMillis)
        assertEquals(NetworkTimeouts.DEFAULT_REQUEST_MILLIS, policy.timeoutsFor("discourse").requestMillis)
        assertEquals(NetworkTimeouts.DEFAULT_REQUEST_MILLIS, policy.timeoutsFor(null).requestMillis)
    }

    @Test
    fun theRateLimitIsReadFromTheTwoKeys() {
        val policy = SettingsNetworkPolicyStore.buildPolicy(
            SettingsNetworkPolicyStore.RawPolicy(
                providerKey = "off",
                customUrl = "",
                proxyType = "off",
                proxyHost = null,
                proxyPort = 0,
                rateConcurrency = 2,
                rateWindow = 30,
            ),
        )

        assertEquals(2, policy.rateLimit.maxConcurrentPerHost)
        assertEquals(30, policy.rateLimit.maxRequestsPerWindow)
        assertTrue(policy.rateLimit.windowEnabled)
    }

    @Test
    fun anInvalidConcurrencyKeepsTheDefaultLimit() {
        val policy = SettingsNetworkPolicyStore.buildPolicy(
            SettingsNetworkPolicyStore.RawPolicy(
                providerKey = "off",
                customUrl = "",
                proxyType = "off",
                proxyHost = null,
                proxyPort = 0,
                rateConcurrency = 99,
            ),
        )

        assertEquals(NetworkRateLimit.DEFAULT_CONCURRENCY, policy.rateLimit.maxConcurrentPerHost)
    }

    @Test
    fun proxyCredentialsAreAppliedAndAUserlessPasswordIsDropped() {
        val withCredentials = SettingsNetworkPolicyStore.buildPolicy(
            SettingsNetworkPolicyStore.RawPolicy(
                providerKey = "off",
                customUrl = "",
                proxyType = "http",
                proxyHost = "proxy.test",
                proxyPort = 8080,
                proxyUsername = "alice",
                proxyPassword = "s3cret",
            ),
        )
        assertEquals("alice", withCredentials.proxy?.username)
        assertEquals("s3cret", withCredentials.proxy?.password)
        assertTrue(withCredentials.proxy?.hasCredentials == true)

        val passwordOnly = SettingsNetworkPolicyStore.buildPolicy(
            SettingsNetworkPolicyStore.RawPolicy(
                providerKey = "off",
                customUrl = "",
                proxyType = "http",
                proxyHost = "proxy.test",
                proxyPort = 8080,
                proxyPassword = "orphan",
            ),
        )
        assertNull(passwordOnly.proxy?.username)
        assertNull(passwordOnly.proxy?.password)
    }

    @Test
    fun theStoreAppliesTimeoutsAndRateLimitsWithoutARebuild() = runTest {
        val repository = FakePolicyRepository()
        val store = SettingsNetworkPolicyStore(
            settingsRepository = repository,
            scope = CoroutineScope(coroutineContext + SupervisorJob()),
        )

        repository.put(NetworkSettingsKeys.TIMEOUT_CONNECT, 9_000)
        repository.put(NetworkSettingsKeys.TIMEOUT_REQUEST, 45_000)
        repository.put(NetworkSettingsKeys.RATE_CONCURRENCY, 1)
        repository.put(NetworkSettingsKeys.SOURCE_TIMEOUT_PREFIX + "nmb", 90_000)
        advanceUntilIdle()

        assertEquals(9_000, store.current().timeouts.connectMillis)
        assertEquals(45_000, store.current().timeouts.requestMillis)
        assertEquals(1, store.current().rateLimit.maxConcurrentPerHost)
        assertEquals(90_000, store.current().timeoutsFor("nmb").requestMillis)
        store.close()
    }

    @Test
    fun theStoreSharesOneDohResolverAndACacheAdmin() = runTest {
        val store = SettingsNetworkPolicyStore(
            settingsRepository = FakePolicyRepository(),
            scope = CoroutineScope(coroutineContext + SupervisorJob()),
        )

        assertNotNull(store.dohLookup())
        assertTrue(store.entries().isEmpty())
        store.clear()
        store.close()
    }
}

/** Observational fake: mirrors each key in a StateFlow, like the real repository. */
private class FakePolicyRepository : SettingsRepository {
    private val values = mutableMapOf<String, MutableStateFlow<Any?>>()

    fun put(key: String, value: Any?) {
        values.getOrPut(key) { MutableStateFlow(null) }.value = value
    }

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
