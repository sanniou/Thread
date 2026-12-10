package ai.saniou.thread.feature.wiring

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The local 我的关注 store: ordered, per source, and absent on a fresh install.
 *
 * This crosses the real settings key format (`v2.channel.favorites.<source>`) instead of a
 * fake predicate, so a rename or a dropped line is caught here.
 */
class ChannelPreferencesStoreTest {

    @Test
    fun aFreshInstallHasNoFavoritesAndKeepsOtherSourcesIsolated() = runTest {
        val repository = FakeSettingsRepository()

        assertTrue(ChannelPreferencesStore.read(repository, "nmb").favoriteChannelIds.isEmpty())
        assertTrue(ChannelPreferencesStore.read(repository, "tieba").favoriteChannelIds.isEmpty())
    }

    @Test
    fun addRemoveAndReorderWriteTheReaderOrder() = runTest {
        val repository = FakeSettingsRepository()

        ChannelPreferencesStore.saveFavorite(repository, "nmb", "1", true).getOrThrow()
        ChannelPreferencesStore.saveFavorite(repository, "nmb", "2", true).getOrThrow()
        ChannelPreferencesStore.saveFavorite(repository, "nmb", "3", true).getOrThrow()
        assertEquals(
            listOf("1", "2", "3"),
            ChannelPreferencesStore.read(repository, "nmb").favoriteChannelIds,
        )

        ChannelPreferencesStore.moveFavorite(repository, "nmb", "3", up = true).getOrThrow()
        assertEquals(
            listOf("1", "3", "2"),
            ChannelPreferencesStore.read(repository, "nmb").favoriteChannelIds,
        )

        ChannelPreferencesStore.saveFavorite(repository, "nmb", "3", false).getOrThrow()
        assertEquals(
            listOf("1", "2"),
            ChannelPreferencesStore.read(repository, "nmb").favoriteChannelIds,
        )
    }

    @Test
    fun movingOutsideTheListFailsInsteadOfInventingAnOrder() = runTest {
        val repository = FakeSettingsRepository()

        val missing = ChannelPreferencesStore.moveFavorite(repository, "nmb", "9", up = true)

        assertTrue(missing.isFailure)
        assertTrue(
            missing.exceptionOrNull()?.message?.contains("不在我的关注") == true,
        )
    }
}
