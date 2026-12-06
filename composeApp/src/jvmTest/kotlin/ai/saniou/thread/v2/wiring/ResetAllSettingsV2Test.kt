package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.settings.NetworkDohProviderV2
import ai.saniou.thread.v2.settings.NetworkSettingsV2
import ai.saniou.thread.v2.settings.NetworkSettingsKeysV2
import ai.saniou.thread.v2.settings.StoragePreferencesV2
import kotlin.reflect.KType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The app-config reset and the storage preference write through the real adapter.
 *
 * The network half is asserted on the *keys the engine reads* (via the production
 * [DomainNetworkSettingsV2] over the same repository), not on a fake's echo: after a
 * reset the persisted provider must be back to `off` and the appearance repository
 * must have been reset exactly once.
 */
class ResetAllSettingsV2Test {

    @Test
    fun resetRestoresAppearanceAndThePersistedNetworkKeys() = runBlocking {
        val settings = MapSettingsRepository()
        val appearance = RecordingAppearanceRepository()
        val network = DomainNetworkSettingsV2(settingsRepository = settings)
        val port = DomainSettingsDependenciesV2(
            appearanceRepository = appearance,
            sourceRepository = EmptySourceRepository,
            networkSettings = network,
            settingsRepository = settings,
        )

        // Pre-reset state: a custom provider and a bigger timeout are stored.
        network.save(
            NetworkSettingsV2(
                provider = NetworkDohProviderV2.Cloudflare,
                timeoutConnectMillis = 20_000L,
            ),
        ).getOrThrow()
        assertEquals("cloudflare", settings.values[NetworkSettingsKeysV2.PROVIDER])

        port.resetAll().getOrThrow()

        assertEquals(1, appearance.resetCount)
        assertEquals("off", settings.values[NetworkSettingsKeysV2.PROVIDER])
        val reloaded = port.loadNetworkSettings().getOrThrow()
        assertEquals(NetworkDohProviderV2.Off, reloaded.provider)
        assertEquals(15_000L, reloaded.timeoutConnectMillis)
        assertEquals(60_000L, reloaded.timeoutRequestMillis)
        assertEquals("", reloaded.customUrl)
        assertEquals(NetworkSettingsV2.Default.rateConcurrency, reloaded.rateConcurrency)
    }

    @Test
    fun storagePreferenceRoundTripsThroughTheAdapterAndItsRealKey() = runBlocking {
        val settings = MapSettingsRepository()
        val port = DomainSettingsDependenciesV2(
            appearanceRepository = RecordingAppearanceRepository(),
            sourceRepository = EmptySourceRepository,
            settingsRepository = settings,
        )

        assertFalse(port.loadStoragePreferences().getOrThrow().clearImageCacheOnExit)

        port.saveStoragePreferences(StoragePreferencesV2(clearImageCacheOnExit = true)).getOrThrow()

        assertEquals(
            true,
            settings.values[StoragePreferencesV2.CLEAR_ON_EXIT_KEY],
            "the toggle must persist as the Boolean the desktop exit hook reads",
        )
        assertTrue(port.loadStoragePreferences().getOrThrow().clearImageCacheOnExit)
    }

    private class MapSettingsRepository : SettingsRepository {
        val values = mutableMapOf<String, Any?>()

        override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
            values[key] = value
        }

        override suspend fun <T : Any> getValue(key: String, type: KType): T? =
            @Suppress("UNCHECKED_CAST")
            values[key] as? T

        override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> =
            flowOf(
                @Suppress("UNCHECKED_CAST")
                values[key] as? T,
            )
    }

    private class RecordingAppearanceRepository : AppearanceRepository {
        private val preferences = MutableStateFlow(AppearancePreferences())
        var resetCount: Int = 0
            private set

        override fun observe(): Flow<AppearancePreferences> = preferences

        override suspend fun save(preferences: AppearancePreferences) {
            this.preferences.value = preferences
        }

        override suspend fun reset() {
            resetCount += 1
            preferences.value = AppearancePreferences()
        }
    }

    private object EmptySourceRepository : SourceRepository {
        override suspend fun getAggregatedFeed(
            page: Int,
            sourceIds: Set<String>?,
        ): Result<AggregatedFeedPage> = Result.failure(IllegalStateException("no sources"))

        override fun getAvailableSources(): List<Source> = emptyList()

        override fun observeAvailableSources(): Flow<List<Source>> = flowOf(emptyList())

        override fun getSource(sourceId: String): Source? = null
    }
}
