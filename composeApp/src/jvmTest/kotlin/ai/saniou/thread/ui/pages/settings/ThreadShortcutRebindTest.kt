package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.components.platform.threadPrimaryModifierLabel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.feature.shell.WorkbenchShortcutChord
import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import ai.saniou.thread.ui.pilot.WorkspaceAccountRepository
import ai.saniou.thread.ui.pilot.WorkspaceSettingsRepository
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 快捷键设置 really rebinds: a captured chord is persisted into
 * [AppearancePreferences.shortcutOverrides] through the appearance repository, a chord that
 * another action already holds is refused with that action's name, and 重置 drops the
 * override so the default comes back.
 *
 * The panel reads the *effective* table, so these tests also prove the row shows what the
 * workspace handler will actually match.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadShortcutRebindTest {

    private class Recorder : AppearanceRepository {
        val state = MutableStateFlow(AppearancePreferences())
        val saved = mutableListOf<AppearancePreferences>()

        override fun observe() = state

        override suspend fun save(preferences: AppearancePreferences) {
            saved += preferences
            state.value = preferences
        }

        override suspend fun reset() {
            state.value = AppearancePreferences()
        }
    }

    @Composable
    private fun Host(recorder: Recorder) {
        ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
            ThreadSettingsPage(
                dependencies = ThreadSettingsDependencies(
                    appearanceRepository = recorder,
                    settingsRepository = WorkspaceSettingsRepository(),
                    accountRepository = WorkspaceAccountRepository(),
                ),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    @Test
    fun capturingAChordPersistsTheOverride() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val recorder = Recorder()
        setContent { Host(recorder) }
        waitForIdle()

        onNodeWithText("快捷键").performClick()
        waitForIdle()
        // The default is ⌘K, and it is printed before anything is changed.
        onNodeWithTag("settings-shortcut-row-palette").assertExists()

        onNodeWithTag("settings-shortcut-change-palette").performClick()
        waitForIdle()
        // The capture sheet focuses its target itself; requestFocus here only makes the
        // key injection deterministic in a headless test window.
        onNodeWithTag("settings-shortcut-capture-target").requestFocus()
        onNodeWithTag("settings-shortcut-capture-target").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.J)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        val overrides = recorder.state.value.shortcutOverrides
        assertEquals("pm+J", overrides["palette"])
        onNodeWithText("已保存：打开搜索").assertExists()
        // The persisted chord is the one the matcher will resolve to this action.
        assertEquals(
            WorkbenchShortcutId.Palette,
            WorkbenchShortcuts.resolve(
                key = Key.J,
                command = true,
                shift = false,
                alt = false,
                overrides = overrides,
            )?.id,
        )
        // ⌘K now belongs to nobody: the row really moved instead of being copied.
        assertNull(
            WorkbenchShortcuts.resolve(
                key = Key.K,
                command = true,
                shift = false,
                alt = false,
                overrides = overrides,
            ),
        )
    }

    @Test
    fun aChordAnotherActionHoldsIsRefusedByName() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val recorder = Recorder()
        setContent { Host(recorder) }
        waitForIdle()

        onNodeWithText("快捷键").performClick()
        waitForIdle()
        onNodeWithTag("settings-shortcut-change-palette").performClick()
        waitForIdle()
        // ⌘, already opens 设置.
        // The capture sheet focuses its target itself; requestFocus here only makes the
        // key injection deterministic in a headless test window.
        onNodeWithTag("settings-shortcut-capture-target").requestFocus()
        onNodeWithTag("settings-shortcut-capture-target").performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.Comma)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        assertTrue(recorder.saved.isEmpty(), "a conflicting chord must not be persisted")
        onNodeWithText("「打开设置」已使用这个组合键，未保存").assertExists()
    }

    @Test
    fun resetDropsTheOverrideAndRestoresTheDefault() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val recorder = Recorder()
        recorder.state.value = AppearancePreferences(shortcutOverrides = mapOf("palette" to "pm+J"))
        setContent { Host(recorder) }
        waitForIdle()

        onNodeWithText("快捷键").performClick()
        waitForIdle()
        // The row shows the persisted chord, one cap per key: the platform modifier then J.
        onNodeWithTag("settings-shortcut-row-palette").assertExists()
        onAllNodesWithText(threadPrimaryModifierLabel()).onFirst().assertExists()
        onNodeWithText("J").assertExists()
        assertEquals(
            listOf(threadPrimaryModifierLabel(), "J"),
            chordKeycaps(WorkbenchShortcutChord(Key.J, primaryModifier = true)),
        )

        onNodeWithTag("settings-shortcut-reset-palette").performClick()
        waitForIdle()

        assertTrue(recorder.state.value.shortcutOverrides.isEmpty())
        onNodeWithText("已恢复默认键位：打开搜索").assertExists()
    }

    @Test
    fun rebindingOneDestinationSlotReportsTheSiblingSlotThatHoldsTheChord() =
        runDesktopComposeUiTest(width = 1280, height = 900) {
            val recorder = Recorder()
            setContent { Host(recorder) }
            waitForIdle()

            onNodeWithText("快捷键").performClick()
            waitForIdle()
            // ⌘1's row is destination#0; ⌘2 belongs to the sibling row, destination#1.
            onNodeWithTag("settings-shortcut-change-destination#0").performClick()
            waitForIdle()
            onNodeWithTag("settings-shortcut-capture-target").requestFocus()
            onNodeWithTag("settings-shortcut-capture-target").performKeyInput {
                keyDown(Key.CtrlLeft)
                pressKey(Key.Two)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()

            assertTrue(recorder.saved.isEmpty(), "a destination conflict must not be persisted")
            onNodeWithText("「切换到版块」已使用这个组合键，未保存").assertExists()
        }

    @Test
    fun twoQuickRebindsBothPersistBecauseEachWriteReReadsTheRepository() = runBlocking {
        val recorder = Recorder()
        assertIs<ShortcutRebind.Accepted>(
            rebindShortcutAndSave(recorder, WorkbenchShortcutId.Palette, null, "pm+J"),
        )
        // The second capture completes before any collectAsState recomposition. Reading the
        // repository here is what keeps the first binding.
        assertIs<ShortcutRebind.Accepted>(
            rebindShortcutAndSave(recorder, WorkbenchShortcutId.Search, null, "pm+L"),
        )

        assertEquals(
            mapOf("palette" to "pm+J", "search" to "pm+L"),
            recorder.state.value.shortcutOverrides,
        )
    }

    @Test
    fun rebindRulesArePureFunctionsOfTheMap() {
        // A capture that encodes to an unsupported key is refused, never stored.
        assertEquals(
            ShortcutRebind.Unsupported,
            applyShortcutRebind(emptyMap(), WorkbenchShortcutId.Palette, null, "pm+NoSuchKey"),
        )
        // Rebinding onto the action's own chord is not a conflict with itself.
        assertTrue(
            applyShortcutRebind(emptyMap(), WorkbenchShortcutId.Palette, null, "pm+K") is
                ShortcutRebind.Accepted,
        )
        // A clear only removes that one row.
        assertEquals(
            mapOf("search" to "pm+J"),
            clearShortcutOverride(mapOf("search" to "pm+J", "palette" to "pm+K"), WorkbenchShortcutId.Palette),
        )
        // A destination slot rebinds independently, and a sibling slot is a real conflict.
        val accepted = applyShortcutRebind(
            emptyMap(),
            WorkbenchShortcutId.Destination,
            0,
            "pm+J",
        )
        assertIs<ShortcutRebind.Accepted>(accepted)
        assertEquals("pm+J", accepted.overrides["destination#0"])
        val conflict = applyShortcutRebind(
            emptyMap(),
            WorkbenchShortcutId.Destination,
            0,
            "pm+2",
        )
        assertIs<ShortcutRebind.Conflict>(conflict)
        assertEquals(1, conflict.ownerSlot)
    }
}
