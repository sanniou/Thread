package ai.saniou.thread.data.network

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue

/**
 * How the NMB image host is chosen.
 *
 * NMB's API publishes a list of mirror hosts with a `rate` weight; using one sends every
 * image request to a third party instead of the official host. That is a privacy decision,
 * so it is opt-in:
 *
 * - [mirrorsConsented] is `false` until the user explicitly agrees; an absent key is
 *   "never asked" and [asked] records that the prompt has been shown and answered. The two
 *   are separate on purpose: an explicit decline must not re-ask on every visit.
 * - [nmbOverrideBase] is a host the user picked (or typed); it wins over the automatic
 *   choice so a user can pin a mirror, or the official host, indefinitely.
 * - [refOverrideBase] is the independent host for reference/content HTML fetches; blank
 *   means the default ref host and it never moves images or JSON API calls.
 *
 * The default policy is "official host only", which is exactly the pre-feature behaviour.
 */
data class CdnPolicy(
    val mirrorsConsented: Boolean = false,
    val asked: Boolean = false,
    val nmbOverrideBase: String? = null,
    val refOverrideBase: String? = null,
) {
    companion object {
        val OfficialOnly: CdnPolicy = CdnPolicy()
    }
}

/** Reads the persisted CDN choices; suspend because it reads the settings repository. */
fun interface CdnPolicyProvider {
    suspend fun current(): CdnPolicy

    companion object {
        /**
         * Used by tests and by graphs that never wire Settings: official host, never a
         * mirror. A missing store must not silently enable third-party hosts.
         */
        val OfficialOnly: CdnPolicyProvider = CdnPolicyProvider { CdnPolicy.OfficialOnly }
    }
}

/** Production [CdnPolicyProvider] over the same keys the Settings page writes. */
class SettingsCdnPolicyStore(
    private val settingsRepository: SettingsRepository,
) : CdnPolicyProvider {

    override suspend fun current(): CdnPolicy {
        val consent = readBoolean(NetworkSettingsKeys.CDN_MIRROR_CONSENT)
        return CdnPolicy(
            mirrorsConsented = consent == true,
            asked = readBoolean(NetworkSettingsKeys.CDN_MIRROR_ASKED) == true,
            nmbOverrideBase = readString(NetworkSettingsKeys.CDN_NMB_BASE)?.trim()
                ?.takeIf(String::isNotEmpty),
            refOverrideBase = readString(NetworkSettingsKeys.CDN_NMB_REF)?.trim()
                ?.takeIf(String::isNotEmpty),
        )
    }

    private suspend fun readBoolean(key: String): Boolean? =
        runCatching { settingsRepository.getValue<Boolean>(key) }.getOrNull()

    private suspend fun readString(key: String): String? =
        runCatching { settingsRepository.getValue<String>(key) }.getOrNull()
}
