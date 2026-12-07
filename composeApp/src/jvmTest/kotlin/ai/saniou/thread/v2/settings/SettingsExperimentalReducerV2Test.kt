package ai.saniou.thread.v2.settings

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
class SettingsExperimentalReducerV2Test {

    private fun tap(state: SettingsExperimentalV2): SettingsExperimentalV2 {
        val reduction = SettingsExperimentalReducerV2.reduce(
            state,
            SettingsExperimentalEventV2.VersionTapped,
        )
        return reduction.state
    }

    @Test
    fun sixTapsDoNothingAndTheSeventhUnlocksAndPersists() {
        var state = SettingsExperimentalV2(loaded = true)
        for (tapIndex in 1..SettingsExperimentalReducerV2.REQUIRED_TAPS - 1) {
            val reduction = SettingsExperimentalReducerV2.reduce(
                state,
                SettingsExperimentalEventV2.VersionTapped,
            )
            assertNull(reduction.save, "a tap below seven must not write")
            state = reduction.state
            assertEquals(tapIndex, state.tapCount, "after tap $tapIndex")
        }
        assertEquals(6, state.tapCount)
        assertEquals(1, state.tapsRemaining)

        val unlock = SettingsExperimentalReducerV2.reduce(
            state,
            SettingsExperimentalEventV2.VersionTapped,
        )
        assertEquals(0, unlock.state.tapCount)
        assertTrue(unlock.state.unlocked)
        assertEquals(0, unlock.state.tapsRemaining)
        assertEquals(
            SettingsExperimentalPreferencesV2(unlocked = true),
            unlock.save?.preferences,
        )
        assertEquals(1L, unlock.save?.revision)
    }

    @Test
    fun togglesDoNothingWhileLocked() {
        val state = SettingsExperimentalV2(loaded = true)
        val ticks = SettingsExperimentalReducerV2.reduce(
            state,
            SettingsExperimentalEventV2.ForceSplitChanged(true),
        )
        assertEquals(state, ticks.state)
        assertNull(ticks.save)
    }

    @Test
    fun unlockedTogglesPersistTheWholePreferenceDocument() {
        val state = SettingsExperimentalV2(unlocked = true, loaded = true)
        val reduction = SettingsExperimentalReducerV2.reduce(
            state,
            SettingsExperimentalEventV2.VerboseFeedbackChanged(true),
        )
        assertTrue(reduction.state.verboseFeedback)
        assertTrue(reduction.state.saving)
        assertEquals(
            SettingsExperimentalPreferencesV2(unlocked = true, verboseFeedback = true),
            reduction.save?.preferences,
        )
    }

    @Test
    fun aFailedWriteRollsBackOnlyTheExperimentalSlice() {
        val state = SettingsExperimentalV2(unlocked = true, loaded = true)
        val pending = SettingsExperimentalReducerV2.reduce(
            state,
            SettingsExperimentalEventV2.ForceSplitChanged(true),
        ).state
        val failed = SettingsExperimentalReducerV2.reduce(
            pending,
            SettingsExperimentalEventV2.SaveFailed(pending.revision, "磁盘只读"),
        )
        assertEquals(false, failed.state.forceSplitIndex)
        assertEquals(false, failed.state.saving)
        assertEquals("磁盘只读", failed.state.error)
    }

    @Test
    fun loadedRowsReachTheControls() {
        val reduction = SettingsExperimentalReducerV2.reduce(
            SettingsExperimentalV2(),
            SettingsExperimentalEventV2.Loaded(
                SettingsExperimentalPreferencesV2(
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
        val state = SettingsExperimentalV2(unlocked = true, loaded = true)
        val pending = SettingsExperimentalReducerV2.reduce(
            state,
            SettingsExperimentalEventV2.ForceSplitChanged(true),
        ).state
        val stale = SettingsExperimentalReducerV2.reduce(
            pending,
            SettingsExperimentalEventV2.SaveSucceeded(
                revision = pending.revision - 1,
                preferences = SettingsExperimentalPreferencesV2(unlocked = true),
            ),
        )
        assertTrue(stale.state.saving, "a stale revision must not end the in-flight save")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun theStoreWritesThroughThePortAndAdoptsTheAnswer() = runTest {
        val dependencies = FakeSettingsDependenciesV2()
        val store = SettingsExperimentalStoreV2(dependencies, this)
        store.start()
        testScheduler.advanceUntilIdle()
        assertTrue(store.state.value.loaded)

        repeat(SettingsExperimentalReducerV2.REQUIRED_TAPS) {
            store.dispatch(SettingsExperimentalEventV2.VersionTapped)
        }
        testScheduler.advanceUntilIdle()
        assertTrue(store.state.value.unlocked)
        assertEquals(
            SettingsExperimentalPreferencesV2(unlocked = true),
            dependencies.savedExperimental.last(),
        )

        store.dispatch(SettingsExperimentalEventV2.ForceSplitChanged(true))
        testScheduler.advanceUntilIdle()
        assertEquals(
            SettingsExperimentalPreferencesV2(unlocked = true, forceSplitIndex = true),
            dependencies.savedExperimental.last(),
        )
        store.stop()
    }
}
