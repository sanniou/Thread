package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.shell.WorkbenchAction
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.shell.WorkbenchShortcutChordV2
import ai.saniou.thread.v2.shell.WorkbenchShortcutIdV2
import ai.saniou.thread.v2.shell.WorkbenchShortcutsV2
import ai.saniou.thread.v2.shell.WorkbenchShell
import ai.saniou.thread.v2.shell.reduceWorkbenchNav
import ai.saniou.thread.v2.shell.WorkbenchStrings
import ai.saniou.thread.v2.previewChrome
import ai.saniou.thread.v2.previewNavState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.KeyInjectionScope
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val SHELL_TAG = "workbench-shell"

/**
 * The shortcut help sheet and the shell's table are the *same* declaration
 * ([WorkbenchShortcutsV2]), and this test proves both directions instead of trusting
 * a duplicated list:
 *
 * 1. the sheet renders one row per registered entry, with that entry's own keys label;
 * 2. pressing every registered chord on the real [WorkbenchShell] performs exactly the
 *    action the table documents — so a chord the sheet advertises is a chord the shell
 *    handles, and a chord the shell stopped handling fails this test.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsShortcutSheetV2Test {

    @Test
    fun sheetRendersOneRowPerRegisteredShortcut() = runComposeUiTest {
        setContent {
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                SettingsShortcutsSheetV2(onDismiss = {})
            }
        }
        waitForIdle()

        WorkbenchShortcutsV2.entries.forEach { entry ->
            onNodeWithTag("settings-shortcut-${entry.id.stableId}").assertExists()
            onNodeWithText(entry.action).assertExists()
            onNodeWithText(entry.keysLabel).assertExists()
        }
        // The sheet says the page-scoped keys are not part of this table.
        onNodeWithText("列表多选、编辑器发送和浮层关闭属于各自页面的按键，不在此表中。").assertExists()
    }

    @Test
    fun everyRegisteredChordPerformsItsDocumentedAction() = runDesktopComposeUiTest(1280, 800) {
        val actions = mutableListOf<WorkbenchAction>()
        var refreshes = 0
        var composes = 0
        var quickPanels = 0
        setContent {
            ShortcutHost(
                onAction = actions::add,
                onRefresh = { refreshes += 1 },
                onCompose = { composes += 1 },
                onToggleQuickPanel = { quickPanels += 1 },
            )
        }
        waitForIdle()

        WorkbenchShortcutsV2.entries.forEach { entry ->
            entry.chords.forEachIndexed { ordinal, chord ->
                actions.clear()
                val refreshesBefore = refreshes
                val composesBefore = composes
                val quickPanelsBefore = quickPanels
                press(chord)
                waitForIdle()

                when (entry.id) {
                    WorkbenchShortcutIdV2.Destination -> assertEquals<List<WorkbenchAction>>(
                        listOf(
                            WorkbenchAction.SelectDestination(
                                WorkbenchDestination.primaryDestinations[ordinal],
                            ),
                        ),
                        actions,
                        "chord ${chord.label}",
                    )

                    WorkbenchShortcutIdV2.Palette ->
                        assertEquals<List<WorkbenchAction>>(
                            listOf(WorkbenchAction.OpenPalette),
                            actions,
                            chord.label,
                        )

                    WorkbenchShortcutIdV2.Search ->
                        assertEquals<List<WorkbenchAction>>(
                            listOf(WorkbenchAction.OpenSearch),
                            actions,
                            chord.label,
                        )

                    WorkbenchShortcutIdV2.Settings -> assertEquals<List<WorkbenchAction>>(
                        listOf(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings)),
                        actions,
                        chord.label,
                    )

                    WorkbenchShortcutIdV2.Back ->
                        assertEquals<List<WorkbenchAction>>(
                            listOf(WorkbenchAction.Back),
                            actions,
                            chord.label,
                        )

                    WorkbenchShortcutIdV2.Refresh -> {
                        assertTrue(actions.isEmpty(), "refresh is a side effect: ${chord.label}")
                        assertEquals(
                            refreshesBefore + 1,
                            refreshes,
                            "chord ${chord.label} must refresh",
                        )
                    }

                    WorkbenchShortcutIdV2.ToggleRail ->
                        assertEquals<List<WorkbenchAction>>(
                            listOf(WorkbenchAction.ToggleRail),
                            actions,
                            chord.label,
                        )

                    WorkbenchShortcutIdV2.ToggleSourceColumn -> assertEquals<List<WorkbenchAction>>(
                        listOf(WorkbenchAction.ToggleSourceColumn),
                        actions,
                        chord.label,
                    )

                    WorkbenchShortcutIdV2.Help -> assertEquals<List<WorkbenchAction>>(
                        listOf(WorkbenchAction.OpenShortcutHelp),
                        actions,
                        chord.label,
                    )

                    WorkbenchShortcutIdV2.ListOnly -> assertEquals<List<WorkbenchAction>>(
                        listOf(WorkbenchAction.SetReadingVisible(false)),
                        actions,
                        chord.label,
                    )

                    WorkbenchShortcutIdV2.ReadingPane -> assertEquals<List<WorkbenchAction>>(
                        listOf(WorkbenchAction.SetReadingVisible(true)),
                        actions,
                        chord.label,
                    )

                    // Side effects, not reducer actions: the composer route and the
                    // bell's own panel toggle.
                    WorkbenchShortcutIdV2.NewTopic -> {
                        assertTrue(actions.isEmpty(), "⌘N is a callback: ${chord.label}")
                        assertEquals(
                            composesBefore + 1,
                            composes,
                            "chord ${chord.label} must open the composer",
                        )
                    }

                    WorkbenchShortcutIdV2.QuickPanel -> {
                        assertTrue(actions.isEmpty(), "⌘⇧N is a callback: ${chord.label}")
                        assertEquals(
                            quickPanelsBefore + 1,
                            quickPanels,
                            "chord ${chord.label} must toggle the quick panel",
                        )
                    }

                    WorkbenchShortcutIdV2.PaneFocus -> assertEquals<List<WorkbenchAction>>(
                        listOf(WorkbenchAction.TogglePaneFocus),
                        actions,
                        chord.label,
                    )
                }
            }
        }
    }

    /**
     * `?` is the row's whole point: the chord must open the sheet in the real shell,
     * not merely resolve to an id.
     */
    @Test
    fun questionMarkOpensTheShortcutSheetInTheRealShell() = runDesktopComposeUiTest(1280, 800) {
        setContent {
            var nav by remember { mutableStateOf(previewNavState()) }
            Box(modifier = Modifier.size(1280.dp, 800.dp)) {
                WorkbenchShell(
                    state = nav,
                    chrome = previewChrome(nav, WorkbenchStrings.Default),
                    onAction = { nav = reduceWorkbenchNav(nav, it) },
                    list = {},
                    reading = {},
                    strings = WorkbenchStrings.Default,
                    themeMode = ThreadThemeModeV2.Paper,
                    density = ThreadDensityV2.Comfortable,
                )
            }
        }
        waitForIdle()
        onNodeWithTag("settings-shortcuts-sheet").assertDoesNotExist()

        onNodeWithTag(SHELL_TAG).requestFocus()
        onNodeWithTag(SHELL_TAG).performKeyInput {
            withKeyDown(Key.ShiftLeft) { pressKey(Key.Slash) }
        }
        waitForIdle()

        onNodeWithTag("settings-shortcuts-sheet").assertExists()
        // Grouped, and the chord that opened it is listed under its own group.
        onNodeWithText("浮层与搜索").assertExists()
        onNodeWithText("快捷键参考（?）").assertExists()
    }

    /** The catalogue has no chord that resolves to a different entry (no shadowing). */
    @Test
    fun everyChordResolvesBackToItsOwnEntry() {
        WorkbenchShortcutsV2.entries.forEach { entry ->
            entry.chords.forEachIndexed { ordinal, chord ->
                val match = WorkbenchShortcutsV2.resolve(
                    key = chord.key,
                    command = chord.primaryModifier,
                    shift = chord.shift,
                    alt = chord.alt,
                )
                assertEquals(entry.id, match?.id, "chord ${chord.label}")
                if (entry.id == WorkbenchShortcutIdV2.Destination) {
                    assertEquals(ordinal, match?.destinationOrdinal)
                }
            }
        }
    }

    @Composable
    private fun ShortcutHost(
        onAction: (WorkbenchAction) -> Unit,
        onRefresh: () -> Unit,
        onCompose: () -> Unit,
        onToggleQuickPanel: () -> Unit,
    ) {
        val nav = previewNavState()
        // The shell tags itself; adding the tag here would produce two matching nodes.
        Box(modifier = Modifier.size(1280.dp, 800.dp)) {
            WorkbenchShell(
                state = nav,
                chrome = previewChrome(nav, WorkbenchStrings.Default),
                onAction = onAction,
                list = {},
                reading = {},
                strings = WorkbenchStrings.Default,
                themeMode = ThreadThemeModeV2.Paper,
                density = ThreadDensityV2.Comfortable,
                onRefresh = onRefresh,
                onCompose = onCompose,
                onToggleInboxQuickPanel = onToggleQuickPanel,
            )
        }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.press(chord: WorkbenchShortcutChordV2) {
        onNodeWithTag(SHELL_TAG).requestFocus()
        onNodeWithTag(SHELL_TAG).performKeyInput {
            if (chord.primaryModifier) {
                withKeyDown(Key.CtrlLeft) { pressChordBody(chord) }
            } else {
                pressChordBody(chord)
            }
        }
    }

    private fun KeyInjectionScope.pressChordBody(chord: WorkbenchShortcutChordV2) {
        if (chord.alt) {
            withKeyDown(Key.AltLeft) { pressChordWithShift(chord) }
        } else {
            pressChordWithShift(chord)
        }
    }

    private fun KeyInjectionScope.pressChordWithShift(chord: WorkbenchShortcutChordV2) {
        if (chord.shift) {
            withKeyDown(Key.ShiftLeft) { pressKey(chord.key) }
        } else {
            pressKey(chord.key)
        }
    }
}
