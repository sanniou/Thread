package ai.saniou.thread.feature.settings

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
class SettingsStorageReducerTest {

    @Test
    fun destructiveClearAsksFirstAndThenRuns() {
        val state = loadedBackupState()
        val asked = storageReduce(state, SettingsStorageEvent.ClearRequested(StorageAction.ClearHistory))
        assertEquals(StorageAction.ClearHistory, asked.state.storage.pending)
        assertNull(asked.state.storage.running)
        assertTrue(asked.effects.isEmpty(), "opening the confirm sheet must not clear")

        val cancelled = storageReduce(asked.state, SettingsStorageEvent.CancelClear)
        assertNull(cancelled.state.storage.pending)
        assertTrue(cancelled.effects.isEmpty())

        val confirmed = storageReduce(asked.state, SettingsStorageEvent.ConfirmClear)
        assertNull(confirmed.state.storage.pending)
        assertEquals(StorageAction.ClearHistory, confirmed.state.storage.running)
        assertIs<SettingsStorageEffect.Clear>(confirmed.effects.single())
    }

    @Test
    fun imageCacheClearsWithoutAConfirmBecauseItIsRebuildable() {
        val ran = storageReduce(
            loadedBackupState(),
            SettingsStorageEvent.ClearRequested(StorageAction.ClearImageCache),
        )
        assertEquals(StorageAction.ClearImageCache, ran.state.storage.running)
        assertIs<SettingsStorageEffect.Clear>(ran.effects.single())
    }

    @Test
    fun successReplacesTheSnapshotWithThePostClearMeasurement() {
        val running = storageReduce(
            loadedBackupState(),
            SettingsStorageEvent.ClearRequested(StorageAction.ClearImageCache),
        ).state
        val done = storageReduce(
            running,
            SettingsStorageEvent.ClearSucceeded(
                action = StorageAction.ClearImageCache,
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
            SettingsStorageEvent.ClearRequested(StorageAction.ClearDrafts),
        ).state
        val failed = storageReduce(
            running,
            SettingsStorageEvent.ClearFailed(StorageAction.ClearDrafts, "草稿未接线"),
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
        val store = SettingsStore(fake, backgroundScope)

        store.start()
        runCurrent()
        assertEquals(2_000_000L, store.state.value.storage.snapshot?.imageCacheBytes)
        assertEquals(1, fake.storageReads)

        store.dispatch(SettingsStorageEvent.ClearRequested(StorageAction.ClearImageCache))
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
        val store = SettingsStore(fake, backgroundScope)
        store.start()
        runCurrent()

        store.dispatch(SettingsStorageEvent.ClearRequested(StorageAction.ClearHistory))
        store.dispatch(SettingsStorageEvent.ConfirmClear)
        runCurrent()
        assertEquals(1, fake.clearHistoryCalls)
        // 1000 B before, 400 B after: the banner reports the measured delta.
        val historyFeedback = assertNotNull(store.state.value.storage.feedback).message
        assertTrue(historyFeedback.contains("释放 600 B"), historyFeedback)

        // Drafts free rows, not file bytes: the banner reports the count and a 0 B
        // delta measured from the database file.
        fake.storageSizes = listOf(testStorageAfterClear)
        store.dispatch(SettingsStorageEvent.ClearRequested(StorageAction.ClearDrafts))
        store.dispatch(SettingsStorageEvent.ConfirmClear)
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
            loadedBackupState().copy(storage = SettingsStorage(prefsLoaded = true)),
            SettingsStorageEvent.ClearOnExitToggled(true),
        )
        assertTrue(reduction.state.storage.prefs.clearImageCacheOnExit)
        assertTrue(reduction.state.storage.prefsSaving)
        val effect = assertIs<SettingsStorageEffect.SaveStoragePreferences>(
            reduction.effects.single(),
        )
        assertTrue(effect.prefs.clearImageCacheOnExit)
    }

    @Test
    fun confirmedPreferenceBecomesTheRollbackFloor() {
        val toggled = storageReduce(
            loadedBackupState().copy(storage = SettingsStorage(prefsLoaded = true)),
            SettingsStorageEvent.ClearOnExitToggled(true),
        ).state
        val saved = storageReduce(
            toggled,
            SettingsStorageEvent.PreferencesSaved(StoragePreferences(true)),
        ).state
        assertTrue(saved.storage.prefs.clearImageCacheOnExit)
        assertTrue(saved.storage.prefsSaved.clearImageCacheOnExit)
        assertFalse(saved.storage.prefsSaving)
    }

    @Test
    fun aFailedPreferenceWriteRollsBackToTheStoredValue() {
        val toggled = storageReduce(
            loadedBackupState().copy(storage = SettingsStorage(prefsLoaded = true)),
            SettingsStorageEvent.ClearOnExitToggled(true),
        ).state
        val failed = storageReduce(
            toggled,
            SettingsStorageEvent.PreferencesSaveFailed("disk full"),
        ).state
        assertFalse(failed.storage.prefs.clearImageCacheOnExit)
        assertFalse(failed.storage.prefsSaving)
        assertEquals("disk full", failed.storage.prefError)
    }

    @Test
    fun loadingPreferencesKeepsTheStoredValueOnScreen() {
        val loaded = storageReduce(
            loadedSettingsState(),
            SettingsStorageEvent.PreferencesLoaded(StoragePreferences(true)),
        ).state
        assertTrue(loaded.storage.prefs.clearImageCacheOnExit)
        assertTrue(loaded.storage.prefsLoaded)
        assertFalse(loaded.storage.prefsLoading)
    }
}
