package ai.saniou.thread.ui.app

import ai.saniou.coreui.design.primitives.LocalThreadTextInputFocusTracker
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadTextInputFocusTracker
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The workspace's single global key handler: which real action each chord dispatches, and
 * that a chord never steals typing.
 *
 * The harness wires [handleThreadWorkspaceKey] exactly as [ThreadWorkspace] does — one
 * `onPreviewKeyEvent` above the content, with the provided focus tracker — so the rules
 * under test are the production ones, not a copy.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadWorkspaceShortcutDispatchTest {

    private class Recorder {
        var searches = 0
        var composes = 0
        var refreshes = 0
        var windows = 0
        var settings = 0
        var themeCycles = 0
        val destinations = mutableListOf<Int>()
        var handled = false
        var overlayOpen = false
        var closes = 0
    }

    @Composable
    private fun Host(
        recorder: Recorder,
        tracker: ThreadTextInputFocusTracker,
        overrides: Map<String, String> = emptyMap(),
        windowPort: Boolean = true,
        themePort: Boolean = true,
    ) {
        val surface = remember { FocusRequester() }
        var text by remember { mutableStateOf("") }
        val actions = remember(recorder, overrides, windowPort, themePort) {
            ThreadWorkspaceShortcutActions(
                openSearch = { recorder.searches += 1 },
                compose = { recorder.composes += 1 },
                refresh = { recorder.refreshes += 1 },
                newWindow = if (windowPort) ({ recorder.windows += 1 }) else null,
                cycleTheme = if (themePort) ({ recorder.themeCycles += 1 }) else null,
                openSettings = { recorder.settings += 1 },
                openDestination = { slot ->
                    recorder.destinations += slot
                    slot in 0..4
                },
                closeOverlay = {
                    if (recorder.overlayOpen) recorder.closes += 1
                    recorder.overlayOpen
                },
            )
        }
        CompositionLocalProvider(LocalThreadTextInputFocusTracker provides tracker) {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onPreviewKeyEvent { event ->
                            val handled = handleThreadWorkspaceKey(event, tracker, overrides, actions)
                            // Only the key-down decides the chord; the matching key-up must
                            // not overwrite the result the test reads.
                            if (event.type == KeyEventType.KeyDown) recorder.handled = handled
                            handled
                        },
                ) {
                    // Stands in for a page: focusable, so unmodified chords reach the handler.
                    Box(
                        modifier = Modifier
                            .size(120.dp)
                            .testTag(SurfaceTag)
                            .focusRequester(surface)
                            .focusable(),
                    )
                    // A real design field, so the tracker's counter moves like production.
                    ThreadField(
                        value = text,
                        onValueChange = { text = it },
                        placeholder = "写点什么…",
                        fieldContentDescription = FieldDescription,
                    )
                }
            }
        }
        LaunchedEffect(Unit) { runCatching { surface.requestFocus() } }
    }

    @Test
    fun commandKOpensSearchEvenWhileAFieldHasFocus() = runDesktopComposeUiTest(width = 900, height = 700) {
        val recorder = Recorder()
        val tracker = ThreadTextInputFocusTracker()
        setContent { Host(recorder, tracker) }
        waitForIdle()

        // A modified chord must still reach the workspace from inside a text field, or the
        // reader could never leave the field with the keyboard.
        onNodeWithContentDescription(FieldDescription).performTextInput("草稿")
        onNodeWithContentDescription(FieldDescription).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.K)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        assertEquals(1, recorder.searches)
        // The field kept the text it was given: the chord did not eat the keystroke.
        onNodeWithText("草稿").assertExists()
    }

    @Test
    fun commandNOpensTheComposerOnlyWhenNoFieldHoldsFocus() = runDesktopComposeUiTest(width = 900, height = 700) {
        val recorder = Recorder()
        val tracker = ThreadTextInputFocusTracker()
        setContent { Host(recorder, tracker) }
        waitForIdle()

        onNodeWithContentDescription(FieldDescription).performTextInput("草稿")
        onNodeWithContentDescription(FieldDescription).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.N)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()
        assertEquals(0, recorder.composes, "⌘N must not open the composer out from under a caret")

        onNodeWithTag(SurfaceTag).requestFocus()
        waitForIdle()
        runOnIdle { assertFalse(tracker.isFocused, "leaving the field must release the counter") }
        onNodeWithTag(SurfaceTag).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.N)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()
        assertEquals(1, recorder.composes)
    }

    @Test
    fun commandDigitsSwitchTheFivePrimaryDestinations() =
        runDesktopComposeUiTest(width = 900, height = 700) {
            val recorder = Recorder()
            setContent { Host(recorder, ThreadTextInputFocusTracker()) }
            waitForIdle()

            onNodeWithTag(SurfaceTag).requestFocus()
            onNodeWithTag(SurfaceTag).performKeyInput {
                keyDown(Key.CtrlLeft)
                pressKey(Key.Three)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()

            assertEquals(listOf(2), recorder.destinations, "⌘3 must open the third destination")
            assertTrue(recorder.handled, "a wired destination chord must be consumed")
        }

    @Test
    fun anUnwiredShortcutRowIsNotSwallowed() =
        runDesktopComposeUiTest(width = 900, height = 700) {
            val recorder = Recorder()
            setContent { Host(recorder, ThreadTextInputFocusTracker()) }
            waitForIdle()

            onNodeWithTag(SurfaceTag).requestFocus()
            // Alt+1 is 仅显示列表: the Settings table prints it under 未接入, and the
            // handler must leave it to the focused page rather than consume a no-op.
            onNodeWithTag(SurfaceTag).performKeyInput {
                keyDown(Key.AltLeft)
                pressKey(Key.One)
                keyUp(Key.AltLeft)
            }
            waitForIdle()

            assertFalse(recorder.handled)
            assertTrue(recorder.destinations.isEmpty())
        }

    @Test
    fun refreshSettingsThemeCycleAndWindowAreDispatched() =
        runDesktopComposeUiTest(width = 900, height = 700) {
        val recorder = Recorder()
        val tracker = ThreadTextInputFocusTracker()
        setContent { Host(recorder, tracker) }
        waitForIdle()

        onNodeWithTag(SurfaceTag).requestFocus()
        onNodeWithTag(SurfaceTag).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.R)
            keyUp(Key.CtrlLeft)
        }
        // ⌘T is 切换主题; ⌘⇧T is 新建窗口 — the board's split, not the old ⌘T = window.
        onNodeWithTag(SurfaceTag).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.T)
            keyUp(Key.CtrlLeft)
        }
        onNodeWithTag(SurfaceTag).performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.ShiftLeft)
            pressKey(Key.T)
            keyUp(Key.ShiftLeft)
            keyUp(Key.CtrlLeft)
        }
        onNodeWithTag(SurfaceTag).performKeyInput {
            keyDown(Key.CtrlLeft)
            pressKey(Key.Comma)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()

        assertEquals(1, recorder.refreshes)
        assertEquals(1, recorder.themeCycles, "⌘T must cycle the theme")
        assertEquals(1, recorder.windows, "⌘⇧T must open a window")
        assertEquals(1, recorder.settings)
    }

    @Test
    fun escapeOnlyClosesWhenSomethingIsReallyOpen() = runDesktopComposeUiTest(width = 900, height = 700) {
        val recorder = Recorder()
        val tracker = ThreadTextInputFocusTracker()
        setContent { Host(recorder, tracker) }
        waitForIdle()

        onNodeWithTag(SurfaceTag).requestFocus()
        onNodeWithTag(SurfaceTag).performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertEquals(0, recorder.closes, "nothing was open, so Esc must bubble")

        recorder.overlayOpen = true
        onNodeWithTag(SurfaceTag).performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertEquals(1, recorder.closes)
    }

    @Test
    fun aReboundChordReallyDispatchesAndTheDefaultStopsDoingSo() =
        runDesktopComposeUiTest(width = 900, height = 700) {
            val recorder = Recorder()
            // 打开搜索 rebound from ⌘K to ⌘J by the Settings panel.
            val tracker = ThreadTextInputFocusTracker()
            setContent { Host(recorder, tracker, overrides = mapOf("palette" to "pm+J")) }
            waitForIdle()

            onNodeWithTag(SurfaceTag).requestFocus()
            onNodeWithTag(SurfaceTag).performKeyInput {
                keyDown(Key.CtrlLeft)
                pressKey(Key.J)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()
            assertEquals(1, recorder.searches, "the rebound chord must dispatch")

            onNodeWithTag(SurfaceTag).performKeyInput {
                keyDown(Key.CtrlLeft)
                pressKey(Key.K)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()
            assertEquals(1, recorder.searches, "⌘K was moved away, so it must not dispatch")
        }

    @Test
    fun aHostWithoutAWindowPortLeavesCommandShiftTUnhandled() =
        runDesktopComposeUiTest(width = 900, height = 700) {
            val recorder = Recorder()
            setContent { Host(recorder, ThreadTextInputFocusTracker(), windowPort = false) }
            waitForIdle()

            onNodeWithTag(SurfaceTag).requestFocus()
            onNodeWithTag(SurfaceTag).performKeyInput {
                keyDown(Key.CtrlLeft)
                keyDown(Key.ShiftLeft)
                pressKey(Key.T)
                keyUp(Key.ShiftLeft)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()

            assertEquals(0, recorder.windows)
            assertTrue(recorder.searches == 0 && recorder.composes == 0)
            assertFalse(recorder.overlayOpen)
        }

    @Test
    fun aHostWithoutAThemePortLeavesCommandTUnhandled() =
        runDesktopComposeUiTest(width = 900, height = 700) {
            val recorder = Recorder()
            setContent { Host(recorder, ThreadTextInputFocusTracker(), themePort = false) }
            waitForIdle()

            onNodeWithTag(SurfaceTag).requestFocus()
            onNodeWithTag(SurfaceTag).performKeyInput {
                keyDown(Key.CtrlLeft)
                pressKey(Key.T)
                keyUp(Key.CtrlLeft)
            }
            waitForIdle()

            assertEquals(0, recorder.themeCycles, "no theme document means no cycle")
            assertEquals(0, recorder.windows, "⌘T must not fall through to the window port")
        }

    private companion object {
        const val SurfaceTag = "shortcut-dispatch-surface"
        const val FieldDescription = "快捷测试输入"
    }
}
