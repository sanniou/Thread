package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.feature.settings.NetworkProxyType
import ai.saniou.thread.feature.settings.NetworkSettingsKeys
import ai.saniou.thread.feature.settings.NetworkSettings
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
class DomainNetworkProxySettingsTest {

    @Test
    fun loadReadsThePersistedProxy() = runTest {
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeProxySettingsRepository(
                mapOf(
                    NetworkSettingsKeys.PROXY_TYPE to "socks",
                    NetworkSettingsKeys.PROXY_HOST to "10.0.0.2",
                    NetworkSettingsKeys.PROXY_PORT to 1080,
                ),
            ),
        )

        val loaded = adapter.load().getOrThrow()

        assertEquals(NetworkProxyType.Socks, loaded.proxyType)
        assertEquals("10.0.0.2", loaded.proxyHost)
        assertEquals(1080, loaded.proxyPort)
    }

    @Test
    fun anUnknownProxyTypeLoadsAsOff() = runTest {
        val adapter = DomainNetworkSettings(
            settingsRepository = FakeProxySettingsRepository(
                mapOf(NetworkSettingsKeys.PROXY_TYPE to "http3"),
            ),
        )

        assertEquals(NetworkProxyType.Off, adapter.load().getOrThrow().proxyType)
    }

    @Test
    fun saveWritesTheThreeProxyKeys() = runTest {
        val repository = FakeProxySettingsRepository()
        val adapter = DomainNetworkSettings(settingsRepository = repository)

        adapter.save(
            NetworkSettings(
                proxyType = NetworkProxyType.Http,
                proxyHost = " 127.0.0.1 ",
                proxyPort = 7890,
            ),
        ).getOrThrow()

        assertEquals("http", repository.values[NetworkSettingsKeys.PROXY_TYPE])
        assertEquals("127.0.0.1", repository.values[NetworkSettingsKeys.PROXY_HOST])
        assertEquals(7890, repository.values[NetworkSettingsKeys.PROXY_PORT] as Int?)
        assertTrue(repository.writes.any { it.first == NetworkSettingsKeys.PROXY_PORT })
    }

    @Test
    fun anInvalidProxyIsRejectedBeforeAnyWrite() = runTest {
        val repository = FakeProxySettingsRepository()
        val adapter = DomainNetworkSettings(settingsRepository = repository)

        val result = adapter.save(
            NetworkSettings(
                proxyType = NetworkProxyType.Http,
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
        val adapter = DomainNetworkSettings(settingsRepository = repository)

        adapter.save(NetworkSettings(proxyType = NetworkProxyType.Off)).getOrThrow()

        assertEquals("off", repository.values[NetworkSettingsKeys.PROXY_TYPE])
        assertEquals("", repository.values[NetworkSettingsKeys.PROXY_HOST])
        assertEquals(0, repository.values[NetworkSettingsKeys.PROXY_PORT] as Int?)
        assertTrue(repository.writes.none { it.first == NetworkSettingsKeys.PROXY_HOST && it.second != "" })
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
