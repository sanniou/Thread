package ai.saniou.thread.ui.pages.settings

import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Settings 快捷键 table must be the whole registry, not a curated subset.
 *
 * The panel previously listed seven rows while the shell dispatched fifteen, so eight live
 * chords were invisible in the one screen that is supposed to document them. These tests
 * make that class of drift a build failure: a chord added to [WorkbenchShortcuts] without a
 * row, a row for an action the registry does not have, or a duplicate row all fail here.
 */
class SettingsShortcutPanelCoverageTest {

    @Test
    fun everyRegisteredActionHasExactlyOneRow() {
        val registered = WorkbenchShortcuts.entries.map { it.id }.toSet()
        val listed = implementedShortcutRows.map { it.id }

        assertEquals(listed.size, listed.toSet().size, "a row is listed twice: $listed")
        assertEquals(registered, listed.toSet(), "the table and the registry disagree")
    }

    @Test
    fun theFifteenRealChordsAreAllListed() {
        // Named explicitly: the count is the deliverable, and a set comparison alone would
        // still pass if both sides quietly lost an action.
        val expected = setOf(
            WorkbenchShortcutId.Destination,
            WorkbenchShortcutId.ListOnly,
            WorkbenchShortcutId.ReadingPane,
            WorkbenchShortcutId.PaneFocus,
            WorkbenchShortcutId.ToggleRail,
            WorkbenchShortcutId.ToggleSourceColumn,
            WorkbenchShortcutId.QuickPanel,
            WorkbenchShortcutId.Help,
            WorkbenchShortcutId.Palette,
            WorkbenchShortcutId.Search,
            WorkbenchShortcutId.Settings,
            WorkbenchShortcutId.Back,
            WorkbenchShortcutId.Refresh,
            WorkbenchShortcutId.NewTopic,
            WorkbenchShortcutId.ThemeCycle,
            WorkbenchShortcutId.NewWindow,
        )
        assertEquals(expected, implementedShortcutRows.map { it.id }.toSet())
        assertEquals(16, implementedShortcutRows.size)
    }

    @Test
    fun rowsAreGroupedAndNoGroupIsEmpty() {
        val groups = implementedShortcutRows.map { it.group }
        assertEquals(ShortcutGroup.entries.toSet(), groups.toSet(), "every group must be used")
        // The rendering order is the enum order; a group that only appears in the middle
        // would print its header twice if the panel did not sort, so this pins the order.
        assertEquals(
            groups.sortedBy { ShortcutGroup.entries.indexOf(it) },
            groups,
            "rows must be listed group by group",
        )
    }

    @Test
    fun everyRowNamesAnActionAndAScope() {
        implementedShortcutRows.forEach { row ->
            assertTrue(row.action.isNotBlank(), "${row.id.stableId} has no wording")
            assertTrue(row.scope.isNotBlank(), "${row.id.stableId} has no scope")
            // The scope wording the board uses; a free-form string would drift.
            assertTrue(
                row.scope in setOf("全局", "频道", "阅读"),
                "${row.id.stableId} uses an unknown scope: ${row.scope}",
            )
        }
    }

    @Test
    fun themeCycleOwnsCommandTAndNewWindowMovedOffIt() {
        val theme = WorkbenchShortcuts.entries.first { it.id == WorkbenchShortcutId.ThemeCycle }
        val window = WorkbenchShortcuts.entries.first { it.id == WorkbenchShortcutId.NewWindow }
        // The board's binding: ⌘T is 切换主题, and 新建窗口 keeps a reachable chord on ⇧T.
        assertEquals("pm+T", theme.chords.single().encode())
        assertEquals("pm+shift+T", window.chords.single().encode())
        // And the matcher agrees: ⌘T resolves to the cycle, ⌘⇧T to the window.
        assertEquals(
            WorkbenchShortcutId.ThemeCycle,
            WorkbenchShortcuts.resolve(key = Key.T, command = true, shift = false, alt = false)?.id,
        )
        assertEquals(
            WorkbenchShortcutId.NewWindow,
            WorkbenchShortcuts.resolve(key = Key.T, command = true, shift = true, alt = false)?.id,
        )
    }
}
