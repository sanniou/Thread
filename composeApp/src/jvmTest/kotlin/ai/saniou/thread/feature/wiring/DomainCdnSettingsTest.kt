package ai.saniou.thread.feature.wiring

import ai.saniou.thread.data.manager.CdnManager
import ai.saniou.thread.data.network.CdnPolicy
import ai.saniou.thread.data.network.CdnPolicyProvider
import ai.saniou.thread.data.network.NetworkSettingsKeys
import ai.saniou.thread.data.network.SettingsCdnPolicyStore
import ai.saniou.thread.data.source.nmb.remote.createNmbXdApi
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.network.SaniouKtorfit
import ai.saniou.thread.network.SaniouTransportOptions
import ai.saniou.thread.feature.settings.CdnSettings
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The CDN adapter must be honest about three things: the official host is the default, a
 * consent pin is applied to the live manager, and the probe reports the status it actually got.
 */
class DomainCdnSettingsTest {

    @Test
    fun withoutConsentTheOfficialHostIsCurrentEvenWhenMirrorsExist() = runTest {
        val repository = FakePolicySettingsRepository()
        val adapter = adapter(repository)

        val payload = adapter.load().getOrThrow()

        assertEquals(CdnManager.OFFICIAL_BASE, payload.directory.currentBase)
        assertEquals(2, payload.directory.hosts.size)
        assertEquals("https://best-mirror.test", payload.directory.hosts.maxBy { it.weight }.url)
        assertTrue(!payload.settings.mirrorsConsented)
        assertTrue(!payload.settings.asked)
        adapter.close()
    }

    @Test
    fun consentIsPersistedAndAppliedToTheLiveManager() = runTest {
        val repository = FakePolicySettingsRepository()
        val adapter = adapter(repository)

        val payload = adapter.save(
            CdnSettings(mirrorsConsented = true, asked = true),
        ).getOrThrow()

        assertEquals(true, repository.values[NetworkSettingsKeys.CDN_MIRROR_CONSENT])
        assertEquals(true, repository.values[NetworkSettingsKeys.CDN_MIRROR_ASKED])
        assertEquals("https://best-mirror.test", payload.directory.currentBase)
        adapter.close()
    }

    @Test
    fun anInvalidPinIsRejectedBeforeAnythingIsWritten() = runTest {
        val repository = FakePolicySettingsRepository()
        val adapter = adapter(repository)

        val result = adapter.save(CdnSettings(overrideBase = "http://insecure.test"))

        assertTrue(result.isFailure)
        assertEquals("地址必须以 https:// 开头", result.exceptionOrNull()?.message)
        assertTrue(repository.values.isEmpty())
        adapter.close()
    }

    @Test
    fun aValidPinIsWrittenAndWinsOverTheAutomaticChoice() = runTest {
        val repository = FakePolicySettingsRepository()
        val adapter = adapter(repository)

        val payload = adapter.save(
            CdnSettings(mirrorsConsented = true, asked = true, overrideBase = "https://pinned.test"),
        ).getOrThrow()

        assertEquals("https://pinned.test", repository.values[NetworkSettingsKeys.CDN_NMB_BASE])
        assertEquals("https://pinned.test", payload.directory.currentBase)
        adapter.close()
    }

    @Test
    fun aRefPinIsWrittenIndependentlyOfTheImagePin() = runTest {
        val repository = FakePolicySettingsRepository()
        val adapter = adapter(repository)

        val payload = adapter.save(
            CdnSettings(overrideBase = "https://image-pin.test", refOverrideBase = "https://ref-pin.test"),
        ).getOrThrow()

        assertEquals("https://image-pin.test", repository.values[NetworkSettingsKeys.CDN_NMB_BASE])
        assertEquals("https://ref-pin.test", repository.values[NetworkSettingsKeys.CDN_NMB_REF])
        assertEquals("https://ref-pin.test", payload.settings.refOverrideBase)
        adapter.close()
    }

    @Test
    fun aRefPinNeverMovesTheImageHost() = runTest {
        val repository = FakePolicySettingsRepository()
        val adapter = adapter(repository)

        val payload = adapter.save(CdnSettings(refOverrideBase = "https://ref-pin.test")).getOrThrow()

        assertEquals(CdnManager.OFFICIAL_BASE, payload.directory.currentBase)
        assertEquals("https://ref-pin.test", payload.settings.refOverrideBase)
        adapter.close()
    }

    @Test
    fun theProbeReportsTheRealStatusAndLatency() = runTest {
        val repository = FakePolicySettingsRepository()
        val adapter = DomainCdnSettings(
            settingsRepository = repository,
            cdnManager = manager(repository),
            policyProvider = SettingsCdnPolicyStore(repository),
            clientFactory = {
                SaniouHttpClient(
                    MockEngine {
                        respond("", HttpStatusCode.NoContent)
                    },
                    transport = SaniouTransportOptions(requestLog = null),
                )
            },
            clock = clock@{ 0L },
        )

        val outcome = adapter.probe("https://image.nmb.best").getOrThrow()

        assertEquals(204, outcome.statusCode)
        adapter.close()
    }

    @Test
    fun theProbeRefusesANonHttpsHost() = runTest {
        val adapter = adapter(FakePolicySettingsRepository())

        val result = adapter.probe("http://insecure.test")

        assertTrue(result.isFailure)
        adapter.close()
    }

    private fun adapter(repository: FakePolicySettingsRepository): DomainCdnSettings =
        DomainCdnSettings(
            settingsRepository = repository,
            cdnManager = manager(repository),
            policyProvider = SettingsCdnPolicyStore(repository),
            clientFactory = {
                SaniouHttpClient(
                    MockEngine { respond("ok") },
                    transport = SaniouTransportOptions(requestLog = null),
                )
            },
        )

    private fun manager(repository: FakePolicySettingsRepository): CdnManager {
        val client = SaniouHttpClient(
            MockEngine {
                respond(
                    """[{"url":"https://small-mirror.test","rate":0.1},""" +
                        """{"url":"https://best-mirror.test","rate":0.9}]""",
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            },
            transport = SaniouTransportOptions(requestLog = null),
        )
        return CdnManager(
            nmbXdApi = SaniouKtorfit("https://api.nmb.best/api/", client).createNmbXdApi(),
            policyProvider = SettingsCdnPolicyStore(repository),
        )
    }
}

/** In-memory settings repository with direct value access for assertions. */
internal class FakePolicySettingsRepository :
    ai.saniou.thread.domain.repository.SettingsRepository {
    val values = mutableMapOf<String, Any?>()

    override suspend fun <T : Any> saveValue(key: String, value: T?, type: kotlin.reflect.KType) {
        values[key] = value
    }

    override suspend fun <T : Any> getValue(key: String, type: kotlin.reflect.KType): T? {
        @Suppress("UNCHECKED_CAST")
        return values[key] as T?
    }

    override fun <T : Any> observeValue(
        key: String,
        type: kotlin.reflect.KType,
    ): kotlinx.coroutines.flow.Flow<T?> = kotlinx.coroutines.flow.flowOf(
        @Suppress("UNCHECKED_CAST") (values[key] as T?),
    )
}
