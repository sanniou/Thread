package ai.saniou.thread.v2.settings

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Settings -> 存储: the reducer gates and the store/port wiring.
 *
 * The size read and the clear both go through the injected port — the fake returns
 * two different measurements (before/after) and counts the calls, so a reducer-only
 * test that never touched the port would fail here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsStorageReducerV2Test {

    @Test
    fun destructiveClearAsksFirstAndThenRuns() {
        val state = loadedBackupState()
        val asked = storageReduce(state, SettingsStorageEventV2.ClearRequested(StorageActionV2.ClearHistory))
        assertEquals(StorageActionV2.ClearHistory, asked.state.storage.pending)
        assertNull(asked.state.storage.running)
        assertTrue(asked.effects.isEmpty(), "opening the confirm sheet must not clear")

        val cancelled = storageReduce(asked.state, SettingsStorageEventV2.CancelClear)
        assertNull(cancelled.state.storage.pending)
        assertTrue(cancelled.effects.isEmpty())

        val confirmed = storageReduce(asked.state, SettingsStorageEventV2.ConfirmClear)
        assertNull(confirmed.state.storage.pending)
        assertEquals(StorageActionV2.ClearHistory, confirmed.state.storage.running)
        assertIs<SettingsStorageEffectV2.Clear>(confirmed.effects.single())
    }

    @Test
    fun imageCacheClearsWithoutAConfirmBecauseItIsRebuildable() {
        val ran = storageReduce(
            loadedBackupState(),
            SettingsStorageEventV2.ClearRequested(StorageActionV2.ClearImageCache),
        )
        assertEquals(StorageActionV2.ClearImageCache, ran.state.storage.running)
        assertIs<SettingsStorageEffectV2.Clear>(ran.effects.single())
    }

    @Test
    fun successReplacesTheSnapshotWithThePostClearMeasurement() {
        val running = storageReduce(
            loadedBackupState(),
            SettingsStorageEventV2.ClearRequested(StorageActionV2.ClearImageCache),
        ).state
        val done = storageReduce(
            running,
            SettingsStorageEventV2.ClearSucceeded(
                action = StorageActionV2.ClearImageCache,
                freedBytes = 600_000,
                clearedItems = null,
                snapshot = testStorageAfterClear,
            ),
        )
        assertNull(done.state.storage.running)
        assertEquals(1_400_000L, done.state.storage.snapshot?.imageCacheBytes)
        assertEquals(600_000L, done.state.storage.lastFreedBytes)
        val feedback = assertNotNull(done.state.storage.feedback)
        assertFalse(feedback.isError)
        assertTrue(feedback.message.contains("释放 585.9 KB"), feedback.message)
    }

    @Test
    fun failureKeepsThePreviousNumbersAndShowsTheMessage() {
        val running = storageReduce(
            loadedBackupState(),
            SettingsStorageEventV2.ClearRequested(StorageActionV2.ClearDrafts),
        ).state
        val failed = storageReduce(
            running,
            SettingsStorageEventV2.ClearFailed(StorageActionV2.ClearDrafts, "草稿未接线"),
        )
        assertNull(failed.state.storage.running)
        assertEquals(testStorageSnapshot, failed.state.storage.snapshot)
        assertEquals(
            "清空草稿失败：草稿未接线",
            assertNotNull(failed.state.storage.feedback).message,
        )
    }

    @Test
    fun storeReadsSizesAndClearsThroughTheInjectedPort() = runTest {
        val fake = FakeMaintenanceDependencies().apply {
            storageSizes = listOf(testStorageSnapshot, testStorageAfterClear)
            clearFreedBytes = Result.success(600_000L)
        }
        val store = SettingsStoreV2(fake, backgroundScope)

        store.start()
        runCurrent()
        assertEquals(2_000_000L, store.state.value.storage.snapshot?.imageCacheBytes)
        assertEquals(1, fake.storageReads)

        store.dispatch(SettingsStorageEventV2.ClearRequested(StorageActionV2.ClearImageCache))
        runCurrent()

        assertEquals(1, fake.clearImageCacheCalls, "the clear must reach the port")
        assertEquals(2, fake.storageReads, "the section must re-measure after the clear")
        assertEquals(1_400_000L, store.state.value.storage.snapshot?.imageCacheBytes)
        assertEquals(600_000L, store.state.value.storage.lastFreedBytes)
        assertNull(store.state.value.storage.running)

        store.stop()
    }

    @Test
    fun historyClearReportsTheDatabaseDeltaAndTheDraftClearReportsItsRowCount() = runTest {
        val fake = FakeMaintenanceDependencies().apply {
            // start() read, then the clear's own before/after reads.
            storageSizes = listOf(
                testStorageSnapshot,
                testStorageSnapshot,
                testStorageAfterClear,
            )
            clearDraftsResult = Result.success(3)
        }
        val store = SettingsStoreV2(fake, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsStorageEventV2.ClearRequested(StorageActionV2.ClearHistory))
        store.dispatch(SettingsStorageEventV2.ConfirmClear)
        runCurrent()
        assertEquals(1, fake.clearHistoryCalls)
        // 1000 B before, 400 B after: the banner reports the measured delta.
        val historyFeedback = assertNotNull(store.state.value.storage.feedback).message
        assertTrue(historyFeedback.contains("释放 600 B"), historyFeedback)

        // Drafts free rows, not file bytes: the banner reports the count and a 0 B
        // delta measured from the database file.
        fake.storageSizes = listOf(testStorageAfterClear)
        store.dispatch(SettingsStorageEventV2.ClearRequested(StorageActionV2.ClearDrafts))
        store.dispatch(SettingsStorageEventV2.ConfirmClear)
        runCurrent()
        assertEquals(1, fake.clearDraftsCalls)
        val draftFeedback = assertNotNull(store.state.value.storage.feedback).message
        assertTrue(draftFeedback.contains("清除 3 项"), draftFeedback)

        store.stop()
    }

    /* --------------------------------------------------------------------- */
    /* 退出时清空图片缓存                                                    */
    /* --------------------------------------------------------------------- */

    @Test
    fun clearOnExitToggleIsOptimisticAndWritesTheStoredPreference() {
        val reduction = storageReduce(
            loadedBackupState().copy(storage = SettingsStorageV2(prefsLoaded = true)),
            SettingsStorageEventV2.ClearOnExitToggled(true),
        )
        assertTrue(reduction.state.storage.prefs.clearImageCacheOnExit)
        assertTrue(reduction.state.storage.prefsSaving)
        val effect = assertIs<SettingsStorageEffectV2.SaveStoragePreferences>(
            reduction.effects.single(),
        )
        assertTrue(effect.prefs.clearImageCacheOnExit)
    }

    @Test
    fun confirmedPreferenceBecomesTheRollbackFloor() {
        val toggled = storageReduce(
            loadedBackupState().copy(storage = SettingsStorageV2(prefsLoaded = true)),
            SettingsStorageEventV2.ClearOnExitToggled(true),
        ).state
        val saved = storageReduce(
            toggled,
            SettingsStorageEventV2.PreferencesSaved(StoragePreferencesV2(true)),
        ).state
        assertTrue(saved.storage.prefs.clearImageCacheOnExit)
        assertTrue(saved.storage.prefsSaved.clearImageCacheOnExit)
        assertFalse(saved.storage.prefsSaving)
    }

    @Test
    fun aFailedPreferenceWriteRollsBackToTheStoredValue() {
        val toggled = storageReduce(
            loadedBackupState().copy(storage = SettingsStorageV2(prefsLoaded = true)),
            SettingsStorageEventV2.ClearOnExitToggled(true),
        ).state
        val failed = storageReduce(
            toggled,
            SettingsStorageEventV2.PreferencesSaveFailed("disk full"),
        ).state
        assertFalse(failed.storage.prefs.clearImageCacheOnExit)
        assertFalse(failed.storage.prefsSaving)
        assertEquals("disk full", failed.storage.prefError)
    }

    @Test
    fun loadingPreferencesKeepsTheStoredValueOnScreen() {
        val loaded = storageReduce(
            loadedSettingsState(),
            SettingsStorageEventV2.PreferencesLoaded(StoragePreferencesV2(true)),
        ).state
        assertTrue(loaded.storage.prefs.clearImageCacheOnExit)
        assertTrue(loaded.storage.prefsLoaded)
        assertFalse(loaded.storage.prefsLoading)
    }
}
