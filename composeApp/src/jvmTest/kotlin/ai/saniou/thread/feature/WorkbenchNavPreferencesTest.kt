package ai.saniou.thread.feature

import ai.saniou.coreui.components.theme.ThreadNavLayout
import ai.saniou.thread.feature.shell.WorkbenchDestination
import ai.saniou.thread.feature.shell.WorkbenchShortcutChord
import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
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
class WorkbenchNavPreferencesTest {

    @Test
    fun bottomBarOnDesktopKeepsAllThreePanes() = runDesktopComposeUiTest(1280, 800) {
        setContent {
            WorkbenchPreviewHost(width = 1280.dp, height = 800.dp, navLayout = ThreadNavLayout.BottomBar)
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
            WorkbenchPreviewHost(width = 390.dp, height = 844.dp, navLayout = ThreadNavLayout.Rail)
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
class WorkbenchShortcutOverrideTest {

    @Test
    fun everyDefaultChordRoundTripsThroughTheStoredSpec() {
        WorkbenchShortcuts.entries.forEach { entry ->
            entry.chords.forEach { chord ->
                val spec = chord.encode()
                assertTrue(spec.isNotBlank(), "unencodable default: ${chord.label}")
                val decoded = WorkbenchShortcuts.decodeChord(spec)
                assertNotNull(decoded, "cannot decode $spec")
                assertEquals(chord.key, decoded.key, spec)
                assertEquals(chord.primaryModifier, decoded.primaryModifier, spec)
                assertEquals(chord.shift, decoded.shift, spec)
                assertEquals(chord.alt, decoded.alt, spec)
            }
        }
        assertNull(WorkbenchShortcuts.decodeChord("pm+NoSuchKey"))
        assertNull(WorkbenchShortcuts.decodeChord("bad+K"))
    }

    @Test
    fun aSlotOverrideKeepsTheOtherDestinationChordsReachable() {
        val overrides = mapOf("destination#0" to "alt+Q")
        val effective = WorkbenchShortcuts.effectiveEntries(overrides)
            .first { it.id == WorkbenchShortcutId.Destination }
        assertEquals(5, effective.chords.size)
        assertEquals(WorkbenchShortcutChord(Key.Q, alt = true), effective.chords[0])
        assertEquals(WorkbenchShortcutChord(Key.Two, primaryModifier = true), effective.chords[1])
    }

    @Test
    fun conflictRejectsAChordAnotherActionOwns() {
        val conflict = WorkbenchShortcuts.conflict(
            overrides = emptyMap(),
            actionId = WorkbenchShortcutId.Search,
            slot = null,
            candidate = WorkbenchShortcutChord(Key.K, primaryModifier = true),
        )
        assertNotNull(conflict)
        assertEquals(WorkbenchShortcutId.Palette, conflict.id)
    }

    @Test
    fun theSameActionCanKeepItsOwnChord() {
        assertNull(
            WorkbenchShortcuts.conflict(
                overrides = emptyMap(),
                actionId = WorkbenchShortcutId.Palette,
                slot = null,
                candidate = WorkbenchShortcutChord(Key.K, primaryModifier = true),
            ),
        )
    }

    @Test
    fun twoDestinationSlotsCannotShareAChord() {
        val conflict = WorkbenchShortcuts.conflict(
            overrides = emptyMap(),
            actionId = WorkbenchShortcutId.Destination,
            slot = 0,
            candidate = WorkbenchShortcutChord(Key.Two, primaryModifier = true),
        )
        assertNotNull(conflict)
        assertEquals(WorkbenchShortcutId.Destination, conflict.id)
    }

    @Test
    fun resolveConsultsTheOverrideMap() {
        assertNull(
            WorkbenchShortcuts.resolve(
                key = Key.K,
                command = true,
                shift = false,
                overrides = mapOf("palette" to "alt+Q"),
            ),
        )
        assertEquals(
            WorkbenchShortcutId.Palette,
            WorkbenchShortcuts.resolve(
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
        val effective = WorkbenchShortcuts.effectiveEntries(mapOf("palette" to "garbage"))
            .first { it.id == WorkbenchShortcutId.Palette }
        assertEquals(WorkbenchShortcutChord(Key.K, primaryModifier = true), effective.chords.single())
    }
}
