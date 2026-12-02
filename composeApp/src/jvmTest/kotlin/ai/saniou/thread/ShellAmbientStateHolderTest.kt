package ai.saniou.thread

import ai.saniou.thread.app.ShellAmbientDependencies
import ai.saniou.thread.app.ShellAmbientStateHolder
import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.activity.ActivityItem
import ai.saniou.thread.domain.model.activity.ActivityKind
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ShellAmbientStateHolderTest {

    @Test
    fun defaultsMatchTheDomainDefaults() = runTest {
        val harness = Harness(backgroundScope)

        assertEquals(AppearancePreferences(), harness.state.appearance)
        assertEquals(ActivityCenterSnapshot(), harness.state.activity)
    }

    @Test
    fun observesAppearancePreferences() = runTest {
        val harness = Harness(backgroundScope)
        harness.holder.start()
        runCurrent()

        val preferences = AppearancePreferences(themeMode = ThemeMode.DARK)
        harness.appearance.value = preferences
        runCurrent()

        assertEquals(preferences, harness.state.appearance)
    }

    @Test
    fun observesActivitySnapshotUpdates() = runTest {
        val harness = Harness(backgroundScope)
        harness.holder.start()
        runCurrent()

        val snapshot = ActivityCenterSnapshot(
            items = listOf(
                ActivityItem(
                    id = "a",
                    kind = ActivityKind.REFRESH,
                    state = ActivityState.RUNNING,
                    title = "t",
                    summary = "s",
                    occurredAtEpochMillis = 1L,
                ),
            ),
        )
        harness.activity.value = snapshot
        runCurrent()

        assertEquals(snapshot, harness.state.activity)
    }

    @Test
    fun stopCancelsCollection() = runTest {
        val harness = Harness(backgroundScope)
        harness.holder.start()
        runCurrent()

        val before = ActivityCenterSnapshot(
            items = listOf(
                ActivityItem(
                    id = "a",
                    kind = ActivityKind.REFRESH,
                    state = ActivityState.RUNNING,
                    title = "t",
                    summary = "s",
                    occurredAtEpochMillis = 1L,
                ),
            ),
        )
        harness.activity.value = before
        harness.appearance.value = AppearancePreferences(themeMode = ThemeMode.DARK)
        runCurrent()

        harness.holder.stop()
        harness.activity.value = ActivityCenterSnapshot()
        harness.appearance.value = AppearancePreferences(themeMode = ThemeMode.LIGHT)
        runCurrent()

        // Nothing is collected after stop, so the last observed values stay frozen.
        assertEquals(AppearancePreferences(themeMode = ThemeMode.DARK), harness.state.appearance)
        assertEquals(before, harness.state.activity)
    }

    private class Harness(scope: CoroutineScope) {
        val appearance = MutableStateFlow(AppearancePreferences())
        val activity = MutableStateFlow(ActivityCenterSnapshot())
        val holder = ShellAmbientStateHolder(
            dependencies = ShellAmbientDependencies(
                observeAppearance = { appearance },
                observeActivity = { activity },
            ),
            scope = scope,
        )

        val state get() = holder.state.value
    }
}
