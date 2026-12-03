package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.v2.settings.NetworkProxyTypeV2
import ai.saniou.thread.v2.settings.NetworkSettingsKeysV2
import ai.saniou.thread.v2.settings.NetworkSettingsV2
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.reflect.KType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The adapter is the only writer of the proxy keys; the engine policy store is the
 * reader. These tests pin the exact keys and the validate-before-write rule so the two
 * sides cannot drift.
 */
class DomainNetworkProxySettingsV2Test {

    @Test
    fun loadReadsThePersistedProxy() = runTest {
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeProxySettingsRepository(
                mapOf(
                    NetworkSettingsKeysV2.PROXY_TYPE to "socks",
                    NetworkSettingsKeysV2.PROXY_HOST to "10.0.0.2",
                    NetworkSettingsKeysV2.PROXY_PORT to 1080,
                ),
            ),
        )

        val loaded = adapter.load().getOrThrow()

        assertEquals(NetworkProxyTypeV2.Socks, loaded.proxyType)
        assertEquals("10.0.0.2", loaded.proxyHost)
        assertEquals(1080, loaded.proxyPort)
    }

    @Test
    fun anUnknownProxyTypeLoadsAsOff() = runTest {
        val adapter = DomainNetworkSettingsV2(
            settingsRepository = FakeProxySettingsRepository(
                mapOf(NetworkSettingsKeysV2.PROXY_TYPE to "http3"),
            ),
        )

        assertEquals(NetworkProxyTypeV2.Off, adapter.load().getOrThrow().proxyType)
    }

    @Test
    fun saveWritesTheThreeProxyKeys() = runTest {
        val repository = FakeProxySettingsRepository()
        val adapter = DomainNetworkSettingsV2(settingsRepository = repository)

        adapter.save(
            NetworkSettingsV2(
                proxyType = NetworkProxyTypeV2.Http,
                proxyHost = " 127.0.0.1 ",
                proxyPort = 7890,
            ),
        ).getOrThrow()

        assertEquals("http", repository.values[NetworkSettingsKeysV2.PROXY_TYPE])
        assertEquals("127.0.0.1", repository.values[NetworkSettingsKeysV2.PROXY_HOST])
        assertEquals(7890, repository.values[NetworkSettingsKeysV2.PROXY_PORT] as Int?)
        assertTrue(repository.writes.any { it.first == NetworkSettingsKeysV2.PROXY_PORT })
    }

    @Test
    fun anInvalidProxyIsRejectedBeforeAnyWrite() = runTest {
        val repository = FakeProxySettingsRepository()
        val adapter = DomainNetworkSettingsV2(settingsRepository = repository)

        val result = adapter.save(
            NetworkSettingsV2(
                proxyType = NetworkProxyTypeV2.Http,
                proxyHost = "",
                proxyPort = 0,
            ),
        )

        assertTrue(result.isFailure)
        assertEquals("请输入代理主机", result.exceptionOrNull()?.message)
        assertTrue(repository.writes.isEmpty(), "validation must happen before the first write")
    }

    @Test
    fun aDisabledProxySavesEmptyValues() = runTest {
        val repository = FakeProxySettingsRepository()
        val adapter = DomainNetworkSettingsV2(settingsRepository = repository)

        adapter.save(NetworkSettingsV2(proxyType = NetworkProxyTypeV2.Off)).getOrThrow()

        assertEquals("off", repository.values[NetworkSettingsKeysV2.PROXY_TYPE])
        assertEquals("", repository.values[NetworkSettingsKeysV2.PROXY_HOST])
        assertEquals(0, repository.values[NetworkSettingsKeysV2.PROXY_PORT] as Int?)
        assertTrue(repository.writes.none { it.first == NetworkSettingsKeysV2.PROXY_HOST && it.second != "" })
    }
}

/** In-memory repository; records the key write order like the real one. */
private class FakeProxySettingsRepository(
    seed: Map<String, Any?> = emptyMap(),
) : SettingsRepository {

    val values: MutableMap<String, Any?> = seed.toMutableMap()
    val writes: MutableList<Pair<String, Any?>> = mutableListOf()

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        writes += key to value
        values[key] = value
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: KType): T? = values[key] as T?

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
        flowOf(values[key] as T?)
}
