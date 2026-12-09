package ai.saniou.thread.feature.settings

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The seven-tap unlock and both flags are reducer-level state; the store only
 * serializes the writes. These tests pin the boundary the UI relies on: six taps do
 * nothing, the seventh persists, and a locked dispatcher cannot flip a flag.
 */
class SettingsExperimentalReducerTest {

    private fun tap(state: SettingsExperimental): SettingsExperimental {
        val reduction = SettingsExperimentalReducer.reduce(
            state,
            SettingsExperimentalEvent.VersionTapped,
        )
        return reduction.state
    }

    @Test
    fun sixTapsDoNothingAndTheSeventhUnlocksAndPersists() {
        var state = SettingsExperimental(loaded = true)
        for (tapIndex in 1..SettingsExperimentalReducer.REQUIRED_TAPS - 1) {
            val reduction = SettingsExperimentalReducer.reduce(
                state,
                SettingsExperimentalEvent.VersionTapped,
            )
            assertNull(reduction.save, "a tap below seven must not write")
            state = reduction.state
            assertEquals(tapIndex, state.tapCount, "after tap $tapIndex")
        }
        assertEquals(6, state.tapCount)
        assertEquals(1, state.tapsRemaining)

        val unlock = SettingsExperimentalReducer.reduce(
            state,
            SettingsExperimentalEvent.VersionTapped,
        )
        assertEquals(0, unlock.state.tapCount)
        assertTrue(unlock.state.unlocked)
        assertEquals(0, unlock.state.tapsRemaining)
        assertEquals(
            SettingsExperimentalPreferences(unlocked = true),
            unlock.save?.preferences,
        )
        assertEquals(1L, unlock.save?.revision)
    }

    @Test
    fun togglesDoNothingWhileLocked() {
        val state = SettingsExperimental(loaded = true)
        val ticks = SettingsExperimentalReducer.reduce(
            state,
            SettingsExperimentalEvent.ForceSplitChanged(true),
        )
        assertEquals(state, ticks.state)
        assertNull(ticks.save)
    }

    @Test
    fun unlockedTogglesPersistTheWholePreferenceDocument() {
        val state = SettingsExperimental(unlocked = true, loaded = true)
        val reduction = SettingsExperimentalReducer.reduce(
            state,
            SettingsExperimentalEvent.VerboseFeedbackChanged(true),
        )
        assertTrue(reduction.state.verboseFeedback)
        assertTrue(reduction.state.saving)
        assertEquals(
            SettingsExperimentalPreferences(unlocked = true, verboseFeedback = true),
            reduction.save?.preferences,
        )
    }

    @Test
    fun aFailedWriteRollsBackOnlyTheExperimentalSlice() {
        val state = SettingsExperimental(unlocked = true, loaded = true)
        val pending = SettingsExperimentalReducer.reduce(
            state,
            SettingsExperimentalEvent.ForceSplitChanged(true),
        ).state
        val failed = SettingsExperimentalReducer.reduce(
            pending,
            SettingsExperimentalEvent.SaveFailed(pending.revision, "磁盘只读"),
        )
        assertEquals(false, failed.state.forceSplitIndex)
        assertEquals(false, failed.state.saving)
        assertEquals("磁盘只读", failed.state.error)
    }

    @Test
    fun loadedRowsReachTheControls() {
        val reduction = SettingsExperimentalReducer.reduce(
            SettingsExperimental(),
            SettingsExperimentalEvent.Loaded(
                SettingsExperimentalPreferences(
                    unlocked = true,
                    forceSplitIndex = true,
                    verboseFeedback = true,
                ),
            ),
        )
        assertTrue(reduction.state.loaded)
        assertTrue(reduction.state.controlsEnabled)
        assertTrue(reduction.state.forceSplitIndex)
        assertTrue(reduction.state.verboseFeedback)
    }

    @Test
    fun aStaleSuccessDoesNotClearANewerWrite() {
        val state = SettingsExperimental(unlocked = true, loaded = true)
        val pending = SettingsExperimentalReducer.reduce(
            state,
            SettingsExperimentalEvent.ForceSplitChanged(true),
        ).state
        val stale = SettingsExperimentalReducer.reduce(
            pending,
            SettingsExperimentalEvent.SaveSucceeded(
                revision = pending.revision - 1,
                preferences = SettingsExperimentalPreferences(unlocked = true),
            ),
        )
        assertTrue(stale.state.saving, "a stale revision must not end the in-flight save")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun theStoreWritesThroughThePortAndAdoptsTheAnswer() = runTest {
        val dependencies = FakeSettingsDependencies()
        val store = SettingsExperimentalStore(dependencies, this)
        store.start()
        testScheduler.advanceUntilIdle()
        assertTrue(store.state.value.loaded)

        repeat(SettingsExperimentalReducer.REQUIRED_TAPS) {
            store.dispatch(SettingsExperimentalEvent.VersionTapped)
        }
        testScheduler.advanceUntilIdle()
        assertTrue(store.state.value.unlocked)
        assertEquals(
            SettingsExperimentalPreferences(unlocked = true),
            dependencies.savedExperimental.last(),
        )

        store.dispatch(SettingsExperimentalEvent.ForceSplitChanged(true))
        testScheduler.advanceUntilIdle()
        assertEquals(
            SettingsExperimentalPreferences(unlocked = true, forceSplitIndex = true),
            dependencies.savedExperimental.last(),
        )
        store.stop()
    }
}
