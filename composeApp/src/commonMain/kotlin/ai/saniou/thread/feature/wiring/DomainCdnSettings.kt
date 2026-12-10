package ai.saniou.thread.feature.wiring

import ai.saniou.thread.data.manager.CdnManager
import ai.saniou.thread.data.network.CdnPolicy
import ai.saniou.thread.data.network.CdnPolicyProvider
import ai.saniou.thread.data.network.NetworkSettingsKeys
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.network.SaniouHttpClient
import ai.saniou.thread.feature.settings.CdnDirectory
import ai.saniou.thread.feature.settings.CdnHost
import ai.saniou.thread.feature.settings.CdnPayload
import ai.saniou.thread.feature.settings.CdnProbeOutcome
import ai.saniou.thread.feature.settings.CdnSettings
import ai.saniou.thread.feature.settings.NetworkValidation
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
class DomainCdnSettings(
    private val settingsRepository: SettingsRepository,
    private val cdnManager: CdnManager,
    private val policyProvider: CdnPolicyProvider? = null,
    private val clientFactory: () -> HttpClient = { SaniouHttpClient() },
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val lazyClient = lazy(clientFactory)

    suspend fun load(): Result<CdnPayload> = runCatching {
        // Real API read; on failure the manager keeps the official host and the list stays empty.
        cdnManager.initialize()
        cdnManager.reloadPolicy()
        payload()
    }

    /**
     * Validates, persists and applies. Order matters: the repository write is what the policy
     * provider reads, so `reloadPolicy` must run after it or the old value would be applied.
     */
    suspend fun save(settings: CdnSettings): Result<CdnPayload> = runCatching {
        NetworkValidation.validateCdnHostBase(settings.overrideBase)?.let {
            throw IllegalArgumentException(it)
        }
        NetworkValidation.validateCdnHostBase(settings.refOverrideBase)?.let {
            throw IllegalArgumentException(it)
        }
        settingsRepository.saveValue(
            NetworkSettingsKeys.CDN_MIRROR_CONSENT,
            settings.mirrorsConsented,
        )
        settingsRepository.saveValue(NetworkSettingsKeys.CDN_MIRROR_ASKED, settings.asked)
        settingsRepository.saveValue(NetworkSettingsKeys.CDN_NMB_BASE, settings.overrideBase.trim())
        settingsRepository.saveValue(
            NetworkSettingsKeys.CDN_NMB_REF,
            settings.refOverrideBase.trim(),
        )
        // The mirror list may not have been fetched yet (a save can be the first action after
        // a cold start); initialize() is idempotent and never throws, so consent can be applied
        // before the list exists instead of silently falling back to the official host.
        cdnManager.initialize()
        cdnManager.reloadPolicy()
        payload()
    }

    /** Real request against [url]; status `null` only when no HTTP response arrived. */
    suspend fun probe(url: String): Result<CdnProbeOutcome> = runCatching {
        val base = url.trim().removeSuffix("/")
        NetworkValidation.validateCdnHostBase(base)?.let { throw IllegalArgumentException(it) }
        val startedAt = clock()
        val response = lazyClient.value.get("$base/")
        // Consume the body so the connection is released and the tunnel is proven end to end.
        response.bodyAsText()
        CdnProbeOutcome(
            statusCode = response.status.value,
            latencyMillis = (clock() - startedAt).coerceAtLeast(0),
            message = response.status.value.toString(),
        )
    }

    fun close() {
        if (lazyClient.isInitialized()) runCatching { lazyClient.value.close() }
    }

    private suspend fun payload(): CdnPayload {
        val policy = currentPolicy()
        val current = cdnManager.currentCdnUrl.value
        val hosts = cdnManager.availableMirrors().map { path ->
            CdnHost(
                url = path.url,
                weight = path.rate,
                isCurrent = path.url.trimEnd('/') == current,
            )
        }
        return CdnPayload(
            directory = CdnDirectory(
                officialBase = CdnManager.OFFICIAL_BASE,
                hosts = hosts,
                currentBase = current,
            ),
            settings = CdnSettings(
                mirrorsConsented = policy.mirrorsConsented,
                asked = policy.asked,
                overrideBase = policy.nmbOverrideBase.orEmpty(),
                refOverrideBase = policy.refOverrideBase.orEmpty(),
            ),
        )
    }

    private suspend fun currentPolicy(): CdnPolicy =
        runCatching { policyProvider?.current() }.getOrNull()
            ?: CdnPolicy(
                mirrorsConsented = readBoolean(NetworkSettingsKeys.CDN_MIRROR_CONSENT) == true,
                asked = readBoolean(NetworkSettingsKeys.CDN_MIRROR_ASKED) == true,
                nmbOverrideBase = readString(NetworkSettingsKeys.CDN_NMB_BASE),
                refOverrideBase = readString(NetworkSettingsKeys.CDN_NMB_REF),
            )

    private suspend fun readBoolean(key: String): Boolean? =
        runCatching { settingsRepository.getValue<Boolean>(key) }.getOrNull()

    private suspend fun readString(key: String): String? =
        runCatching { settingsRepository.getValue<String>(key) }.getOrNull()
}
