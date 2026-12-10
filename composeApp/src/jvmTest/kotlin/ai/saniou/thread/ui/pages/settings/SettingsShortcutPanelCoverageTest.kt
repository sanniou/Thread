package ai.saniou.thread.ui.pages.settings

import ai.saniou.thread.feature.shell.WorkbenchShortcutId
import ai.saniou.thread.feature.shell.WorkbenchShortcuts
import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Settings 快捷键 table must be the whole registry, split into what the product really
 * dispatches and what it does not.
 *
 * The panel used to print sixteen rows while eight of those chords had no handler branch.
 * These tests make that drift a build failure from both sides: a registry action without a
 * row fails, a wired row whose chord does not resolve back to it fails, and an action the
 * product cannot perform must be in the explicit 未接入 set rather than the rebindable one.
 */
class SettingsShortcutPanelCoverageTest {

    @Test
    fun everyRegisteredActionHasAtLeastOneRow() {
        val registered = WorkbenchShortcuts.entries.map { it.id }.toSet()
        val listed = shortcutRows.map { it.id }.toSet()

        assertEquals(registered, listed, "the table and the registry disagree")
    }

    @Test
    fun allSixteenRegisteredActionsAreNamedExplicitly() {
        // Named explicitly: a set comparison alone would still pass if both sides quietly
        // lost an action.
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
        assertEquals(expected, shortcutRows.map { it.id }.toSet())
    }

    @Test
    fun destinationIsFiveIndependentRowsNotOneTruncatedRow() {
        val destinations = shortcutRows.filter { it.id == WorkbenchShortcutId.Destination }
        assertEquals(listOf(0, 1, 2, 3, 4), destinations.map { it.slot })
        assertEquals(
            listOf("切换到首页", "切换到版块", "切换到动态", "切换到收藏", "切换到消息"),
            destinations.map { it.action },
        )
    }

    @Test
    fun unwiredRowsAreExactlyTheSevenChordsTheHandlerRefuses() {
        val unwired = shortcutRows.filterNot { it.wired }
        assertEquals(
            setOf(
                WorkbenchShortcutId.Help,
                WorkbenchShortcutId.QuickPanel,
                WorkbenchShortcutId.ListOnly,
                WorkbenchShortcutId.ReadingPane,
                WorkbenchShortcutId.PaneFocus,
                WorkbenchShortcutId.ToggleRail,
                WorkbenchShortcutId.ToggleSourceColumn,
            ),
            unwired.map { it.id }.toSet(),
        )
        assertTrue(
            rebindableShortcutRows.none { it.id in unwired.map { row -> row.id } },
            "an unwired chord must never appear in the rebindable table",
        )
        assertEquals(13, rebindableShortcutRows.size)
    }

    /**
     * The behavioural half of "every row works": for each rebindable row, its *effective*
     * default chord resolves through the production matcher to that row's action and slot.
     */
    @Test
    fun everyRebindableRowResolvesToItsOwnActionAndSlot() {
        rebindableShortcutRows.forEach { row ->
            val chords = effectiveChords(emptyMap(), row.id, row.slot)
            assertTrue(chords.isNotEmpty(), "${row.action} has no default chord")
            chords.forEach { chord ->
                val match = WorkbenchShortcuts.resolve(
                    key = chord.key,
                    command = chord.primaryModifier,
                    shift = chord.shift,
                    alt = chord.alt,
                )
                assertEquals(row.id, match?.id, "${row.action} does not resolve")
                if (row.slot != null) {
                    assertEquals(
                        row.slot,
                        match?.destinationOrdinal,
                        "${row.action} has the wrong slot",
                    )
                } else {
                    assertNull(match?.destinationOrdinal, "${row.action} is not a destination")
                }
            }
        }
    }

    @Test
    fun rowsAreGroupedAndNoGroupIsEmpty() {
        val groups = rebindableShortcutRows.map { it.group }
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
        shortcutRows.forEach { row ->
            assertTrue(row.action.isNotBlank(), "${row.key} has no wording")
            assertTrue(row.scope.isNotBlank(), "${row.key} has no scope")
            // The scope wording the board uses; a free-form string would drift.
            assertTrue(
                row.scope in setOf("全局", "频道", "阅读"),
                "${row.key} uses an unknown scope: ${row.scope}",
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
