package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.manager.CdnManager
import ai.saniou.thread.data.network.CdnPolicy
import ai.saniou.thread.data.network.CdnPolicyProvider
import ai.saniou.thread.data.network.NetworkSettingsKeys
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.v2.settings.CdnDirectoryV2
import ai.saniou.thread.v2.settings.CdnHostV2
import ai.saniou.thread.v2.settings.CdnPayloadV2
import ai.saniou.thread.v2.settings.CdnProbeOutcomeV2
import ai.saniou.thread.v2.settings.CdnSettingsV2
import ai.saniou.thread.v2.settings.NetworkValidationV2
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlin.time.Clock

/**
 * Production 图片来源 (CDN) port.
 *
 * The mirror list is not invented: [CdnManager.initialize] asks the source API and keeps the
 * published hosts with their `rate`. What is applied is decided by the persisted consent triple
 * (official by default, mirrors only after an explicit yes, a user pin always wins), and every
 * save calls [CdnManager.reloadPolicy] so the next image request uses the new host.
 *
 * [probe] performs one real GET against the host and reports the status/latency it got. A host
 * that cannot be reached is a failure with the transport message; there is no "probably fine".
 */
class DomainCdnSettingsV2(
    private val settingsRepository: SettingsRepository,
    private val cdnManager: CdnManager,
    private val policyProvider: CdnPolicyProvider? = null,
    private val clientFactory: () -> HttpClient = { SaniouHttpClient() },
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val lazyClient = lazy(clientFactory)

    suspend fun load(): Result<CdnPayloadV2> = runCatching {
        // Real API read; on failure the manager keeps the official host and the list stays empty.
        cdnManager.initialize()
        cdnManager.reloadPolicy()
        payload()
    }

    /**
     * Validates, persists and applies. Order matters: the repository write is what the policy
     * provider reads, so `reloadPolicy` must run after it or the old value would be applied.
     */
    suspend fun save(settings: CdnSettingsV2): Result<CdnPayloadV2> = runCatching {
        NetworkValidationV2.validateCdnHostBase(settings.overrideBase)?.let {
            throw IllegalArgumentException(it)
        }
        settingsRepository.saveValue(
            NetworkSettingsKeys.CDN_MIRROR_CONSENT,
            settings.mirrorsConsented,
        )
        settingsRepository.saveValue(NetworkSettingsKeys.CDN_MIRROR_ASKED, settings.asked)
        settingsRepository.saveValue(NetworkSettingsKeys.CDN_NMB_BASE, settings.overrideBase.trim())
        // The mirror list may not have been fetched yet (a save can be the first action after
        // a cold start); initialize() is idempotent and never throws, so consent can be applied
        // before the list exists instead of silently falling back to the official host.
        cdnManager.initialize()
        cdnManager.reloadPolicy()
        payload()
    }

    /** Real request against [url]; status `null` only when no HTTP response arrived. */
    suspend fun probe(url: String): Result<CdnProbeOutcomeV2> = runCatching {
        val base = url.trim().removeSuffix("/")
        NetworkValidationV2.validateCdnHostBase(base)?.let { throw IllegalArgumentException(it) }
        val startedAt = clock()
        val response = lazyClient.value.get("$base/")
        // Consume the body so the connection is released and the tunnel is proven end to end.
        response.bodyAsText()
        CdnProbeOutcomeV2(
            statusCode = response.status.value,
            latencyMillis = (clock() - startedAt).coerceAtLeast(0),
            message = response.status.value.toString(),
        )
    }

    fun close() {
        if (lazyClient.isInitialized()) runCatching { lazyClient.value.close() }
    }

    private suspend fun payload(): CdnPayloadV2 {
        val policy = currentPolicy()
        val current = cdnManager.currentCdnUrl.value
        val hosts = cdnManager.availableMirrors().map { path ->
            CdnHostV2(
                url = path.url,
                weight = path.rate,
                isCurrent = path.url.trimEnd('/') == current,
            )
        }
        return CdnPayloadV2(
            directory = CdnDirectoryV2(
                officialBase = CdnManager.OFFICIAL_BASE,
                hosts = hosts,
                currentBase = current,
            ),
            settings = CdnSettingsV2(
                mirrorsConsented = policy.mirrorsConsented,
                asked = policy.asked,
                overrideBase = policy.nmbOverrideBase.orEmpty(),
            ),
        )
    }

    private suspend fun currentPolicy(): CdnPolicy =
        runCatching { policyProvider?.current() }.getOrNull()
            ?: CdnPolicy(
                mirrorsConsented = readBoolean(NetworkSettingsKeys.CDN_MIRROR_CONSENT) == true,
                asked = readBoolean(NetworkSettingsKeys.CDN_MIRROR_ASKED) == true,
                nmbOverrideBase = readString(NetworkSettingsKeys.CDN_NMB_BASE),
            )

    private suspend fun readBoolean(key: String): Boolean? =
        runCatching { settingsRepository.getValue<Boolean>(key) }.getOrNull()

    private suspend fun readString(key: String): String? =
        runCatching { settingsRepository.getValue<String>(key) }.getOrNull()
}
