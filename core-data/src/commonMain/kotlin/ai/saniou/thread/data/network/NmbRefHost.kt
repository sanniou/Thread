package ai.saniou.thread.data.network

import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue

/** The host the reference HTML route currently uses when the reader has not pinned one. */
const val NMB_REF_DEFAULT_HOST: String = "https://www.nmbxd1.com"

/**
 * Base host for NMB reference HTML/content fetches.
 *
 * The setting is independent of [CdnPolicy.nmbOverrideBase]: the reference page is an HTML
 * route, not an image or JSON-API host, so a reader who pins an image mirror keeps the
 * reference fetches on the host they chose. A blank/absent value means [NMB_REF_DEFAULT_HOST],
 * which is the host the client used before the setting existed — the change is migration-safe.
 */
fun nmbRefBaseOrDefault(configured: String?): String =
    configured?.trim()?.takeIf(String::isNotEmpty)?.trimEnd('/') ?: NMB_REF_DEFAULT_HOST


/** Reads the persisted ref host through the same store the Settings page writes. */
class SettingsNmbRefBaseProvider(
    private val settingsRepository: SettingsRepository,
) {
    suspend fun baseUrl(): String = nmbRefBaseOrDefault(
        runCatching { settingsRepository.getValue<String>(NetworkSettingsKeys.CDN_NMB_REF) }
            .getOrNull(),
    )
}
