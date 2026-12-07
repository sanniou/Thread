package ai.saniou.thread.v2

import ai.saniou.coreui.v2.theme.ThreadNavLayoutV2
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchShortcutChordV2
import ai.saniou.thread.v2.shell.WorkbenchShortcutIdV2
import ai.saniou.thread.v2.shell.WorkbenchShortcutsV2
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 导航布局 / 顺序 are shell behaviour, not Settings state: a stored choice must
 * move the real rail/bottom bar and the keyboard ordinals, and a stored chord must
 * be the one the dispatcher matches.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchNavPreferencesV2Test {

    @Test
    fun bottomBarOnDesktopKeepsAllThreePanes() = runDesktopComposeUiTest(1280, 800) {
        setContent {
            WorkbenchPreviewHost(width = 1280.dp, height = 800.dp, navLayout = ThreadNavLayoutV2.BottomBar)
        }
        waitForIdle()

        onNodeWithTag("workbench-bottom-bar").assertExists()
        onNodeWithTag("workbench-rail").assertDoesNotExist()
        onNodeWithTag("workbench-list-pane").assertExists()
        onNodeWithTag("workbench-reading-pane").assertExists()
        onNodeWithTag("workbench-splitter").assertExists()
    }

    @Test
    fun railOnPhoneReplacesTheBottomBar() = runDesktopComposeUiTest(390, 844) {
        setContent {
            WorkbenchPreviewHost(width = 390.dp, height = 844.dp, navLayout = ThreadNavLayoutV2.Rail)
        }
        waitForIdle()

        onNodeWithTag("workbench-rail").assertExists()
        onNodeWithTag("workbench-bottom-bar").assertDoesNotExist()
        // Phone still has one pane; the rail is chrome, not a second column.
        onNodeWithTag("workbench-list-pane").assertExists()
        onNodeWithTag("workbench-reading-pane").assertDoesNotExist()
    }

    @Test
    fun reorderingMovesTheRailAndTheKeyboardOrdinalTogether() =
        runDesktopComposeUiTest(1280, 800) {
            setContent {
                WorkbenchPreviewHost(
                    width = 1280.dp,
                    height = 800.dp,
                    navOrder = listOf("library", "home", "channels", "feed", "inbox"),
                )
            }
            waitForIdle()

            onNodeWithTag("workbench-shell").requestFocus()
            onNodeWithTag("workbench-shell").performKeyInput {
                withKeyDown(Key.CtrlLeft) { pressKey(Key.One) }
            }
            waitForIdle()

            // Ctrl+1 is the first destination in the *reader's* order, not Home.
            onNodeWithTag("rail-item-library").assertIsSelected()
        }

    @Test
    fun aReboundChordOpensThePaletteAndTheOldChordNoLongerDoes() =
        runDesktopComposeUiTest(1280, 800) {
            setContent {
                WorkbenchPreviewHost(
                    width = 1280.dp,
                    height = 800.dp,
                    shortcutOverrides = mapOf("palette" to "none+Q"),
                )
            }
            waitForIdle()

            onNodeWithTag("workbench-shell").requestFocus()
            onNodeWithTag("workbench-shell").performKeyInput {
                withKeyDown(Key.CtrlLeft) { pressKey(Key.K) }
            }
            waitForIdle()
            onNodeWithTag("workbench-palette-overlay").assertDoesNotExist()

            onNodeWithTag("workbench-shell").requestFocus()
            onNodeWithTag("workbench-shell").performKeyInput { pressKey(Key.Q) }
            waitForIdle()
            onNodeWithTag("workbench-palette-overlay").assertExists()
        }

    @Test
    fun destinationOrderIsStableAndUnknownIdsCannotHideRows() {
        val order = listOf("inbox", "nope", "home", "inbox")
        assertEquals(
            listOf(
                WorkbenchDestination.Inbox,
                WorkbenchDestination.Home,
                WorkbenchDestination.Channels,
                WorkbenchDestination.Feed,
                WorkbenchDestination.Library,
            ),
            WorkbenchDestination.orderedPrimary(order),
        )
        assertEquals(
            WorkbenchDestination.orderedPrimary(order) + WorkbenchDestination.Chat,
            WorkbenchDestination.railDestinations(chatSupported = true, order = order),
        )
    }
}

/**
 * The persisted chord grammar and the conflict rule, independent of composition.
 */
class WorkbenchShortcutOverrideV2Test {

    @Test
    fun everyDefaultChordRoundTripsThroughTheStoredSpec() {
        WorkbenchShortcutsV2.entries.forEach { entry ->
            entry.chords.forEach { chord ->
                val spec = chord.encodeV2()
                assertTrue(spec.isNotBlank(), "unencodable default: ${chord.label}")
                val decoded = WorkbenchShortcutsV2.decodeChordV2(spec)
                assertNotNull(decoded, "cannot decode $spec")
                assertEquals(chord.key, decoded.key, spec)
                assertEquals(chord.primaryModifier, decoded.primaryModifier, spec)
                assertEquals(chord.shift, decoded.shift, spec)
                assertEquals(chord.alt, decoded.alt, spec)
            }
        }
        assertNull(WorkbenchShortcutsV2.decodeChordV2("pm+NoSuchKey"))
        assertNull(WorkbenchShortcutsV2.decodeChordV2("bad+K"))
    }

    @Test
    fun aSlotOverrideKeepsTheOtherDestinationChordsReachable() {
        val overrides = mapOf("destination#0" to "alt+Q")
        val effective = WorkbenchShortcutsV2.effectiveEntries(overrides)
            .first { it.id == WorkbenchShortcutIdV2.Destination }
        assertEquals(5, effective.chords.size)
        assertEquals(WorkbenchShortcutChordV2(Key.Q, alt = true), effective.chords[0])
        assertEquals(WorkbenchShortcutChordV2(Key.Two, primaryModifier = true), effective.chords[1])
    }

    @Test
    fun conflictRejectsAChordAnotherActionOwns() {
        val conflict = WorkbenchShortcutsV2.conflict(
            overrides = emptyMap(),
            actionId = WorkbenchShortcutIdV2.Search,
            slot = null,
            candidate = WorkbenchShortcutChordV2(Key.K, primaryModifier = true),
        )
        assertNotNull(conflict)
        assertEquals(WorkbenchShortcutIdV2.Palette, conflict.id)
    }

    @Test
    fun theSameActionCanKeepItsOwnChord() {
        assertNull(
            WorkbenchShortcutsV2.conflict(
                overrides = emptyMap(),
                actionId = WorkbenchShortcutIdV2.Palette,
                slot = null,
                candidate = WorkbenchShortcutChordV2(Key.K, primaryModifier = true),
            ),
        )
    }

    @Test
    fun twoDestinationSlotsCannotShareAChord() {
        val conflict = WorkbenchShortcutsV2.conflict(
            overrides = emptyMap(),
            actionId = WorkbenchShortcutIdV2.Destination,
            slot = 0,
            candidate = WorkbenchShortcutChordV2(Key.Two, primaryModifier = true),
        )
        assertNotNull(conflict)
        assertEquals(WorkbenchShortcutIdV2.Destination, conflict.id)
    }

    @Test
    fun resolveConsultsTheOverrideMap() {
        assertNull(
            WorkbenchShortcutsV2.resolve(
                key = Key.K,
                command = true,
                shift = false,
                overrides = mapOf("palette" to "alt+Q"),
            ),
        )
        assertEquals(
            WorkbenchShortcutIdV2.Palette,
            WorkbenchShortcutsV2.resolve(
                key = Key.Q,
                command = false,
                shift = false,
                alt = true,
                overrides = mapOf("palette" to "alt+Q"),
            )?.id,
        )
    }

    @Test
    fun anUnparseableOverrideFallsBackToTheDefaultChord() {
        val effective = WorkbenchShortcutsV2.effectiveEntries(mapOf("palette" to "garbage"))
            .first { it.id == WorkbenchShortcutIdV2.Palette }
        assertEquals(WorkbenchShortcutChordV2(Key.K, primaryModifier = true), effective.chords.single())
    }
}
