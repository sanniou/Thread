package ai.saniou.thread.v2.settings

import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.network.doh.DohHealthSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The narrow port the Settings page needs.
 *
 * The production adapter ([ai.saniou.thread.v2.wiring.DomainSettingsDependenciesV2])
 * delegates to `AppearanceRepository`, `SourceRepository` and — for the network
 * slice — `SettingsRepository` plus a real `JsonDohResolver`; tests and previews
 * supply fakes. `save`/`reset`/`saveNetworkSettings` return [Result] so the page can
 * roll back an optimistic change instead of pretending it persisted.
 *
 * The network methods are separate from the appearance ones because they have
 * different lifecycles: appearance is one domain object with a live observation,
 * while network values are independent keys that are only read on demand.
 */
interface SettingsDependenciesV2 {
    fun observe(): Flow<AppearancePreferences>

    suspend fun save(preferences: AppearancePreferences): Result<Unit>

    suspend fun reset(): Result<Unit>

    /** Enabled source catalog in catalog order; never a fabricated list. */
    fun sources(): List<SourceSettingV2>

    /**
     * Reads the persisted network keys (DoH, CDN and proxy). Values that are absent or unreadable
     * fall back to [NetworkSettingsV2.Default] rather than failing the whole page.
     */
    suspend fun loadNetworkSettings(): Result<NetworkSettingsV2>

    /** Writes the network keys; all-or-nothing from the page's point of view. */
    suspend fun saveNetworkSettings(settings: NetworkSettingsV2): Result<Unit>

    /**
     * Real engine resolution attempts recorded by the shared [ai.saniou.thread.network.doh.DohHealthStore]:
     * last provider, latency and per-provider health. `emptyFlow` for fakes/previews so
     * the page simply has no engine line rather than a fabricated one.
     */
    fun observeDohHealth(): Flow<DohHealthSnapshot> = emptyFlow()

    /**
     * Resolves [DOH_TEST_HOSTNAME]'s A record through [provider] and reports the
     * addresses with the measured round-trip. [customUrl] is used only when
     * [provider] is [NetworkDohProviderV2.Custom]; [NetworkDohProviderV2.Off] fails.
     */
    suspend fun testDoh(
        provider: NetworkDohProviderV2,
        customUrl: String,
    ): Result<DohTestResult>

    /**
     * Releases adapter-owned resources (the DoH HTTP client). Default is a no-op so
     * stateless fakes and previews need no lifecycle bookkeeping; safe to call twice.
     */
    fun close() {}
}
