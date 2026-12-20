package ai.saniou.thread.feature

import ai.saniou.thread.feature.shell.WorkbenchShortcutChord
import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
