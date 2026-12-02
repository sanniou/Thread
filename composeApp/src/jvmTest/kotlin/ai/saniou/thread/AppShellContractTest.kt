package ai.saniou.thread

import ai.saniou.thread.app.AppShortcut
import ai.saniou.thread.app.Destination
import ai.saniou.thread.app.DestinationPlacement
import ai.saniou.thread.app.FeedRoute
import ai.saniou.thread.app.ForumRoute
import ai.saniou.thread.app.ReaderRoute
import ai.saniou.thread.app.dispatchAppShortcut
import ai.saniou.thread.app.workspaceDigitKeys
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.feature.activity.ActivityCenterPage
import ai.saniou.thread.feature.bookmark.BookmarkPage
import ai.saniou.thread.feature.history.HistoryPage
import ai.saniou.thread.feature.inbox.InboxPage
import ai.saniou.thread.feature.operations.OperationsPage
import ai.saniou.thread.feature.search.GlobalSearchPage
import ai.saniou.thread.feature.settings.SyncSettingsPage
import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppShellContractTest {

    @Test
    fun everyPersistedWorkspaceDestinationHasOneShellEntry() {
        assertEquals(WorkspaceDestination.entries.size, Destination.entries.size)
        assertEquals(
            WorkspaceDestination.entries.map { it.key }.toSet(),
            Destination.entries.map { it.id }.toSet(),
        )
        Destination.entries.forEach { destination ->
            assertEquals(destination, Destination.fromWorkspace(destination.workspace))
            assertEquals(destination, Destination.fromId(destination.id))
        }
    }

    @Test
    fun destinationScreensMatchTheLegacyRouteTable() {
        assertIs<ForumRoute>(Destination.FORUM.screen())
        assertIs<ReaderRoute>(Destination.READER.screen())
        assertIs<FeedRoute>(Destination.FEED.screen())
        assertEquals(GlobalSearchPage, Destination.SEARCH.screen())
        assertEquals(BookmarkPage, Destination.BOOKMARKS.screen())
        assertEquals(InboxPage, Destination.INBOX.screen())
        assertIs<HistoryPage>(Destination.HISTORY.screen())
        assertEquals(ActivityCenterPage, Destination.ACTIVITY.screen())
        assertEquals(OperationsPage, Destination.OPERATIONS.screen())
        assertIs<SyncSettingsPage>(Destination.SETTINGS.screen())
    }

    @Test
    fun historyIsReachableFromPrimaryNavigation() {
        assertTrue(Destination.HISTORY in Destination.entries)
        assertNull(Destination.HISTORY.shortcutOrdinal)
        // Grouped with the content destinations in the rail, never behind a divider.
        assertEquals(DestinationPlacement.Primary, Destination.HISTORY.placement)
        // Appended last so the positional Ctrl/Cmd+1..9 bindings of the
        // navigation suite keep matching their command-palette labels.
        assertEquals(Destination.HISTORY, Destination.entries.last())
    }

    @Test
    fun shortcutOrdinalsAreUniqueAndPositional() {
        val shortcuts = Destination.entries.mapNotNull { it.shortcutOrdinal }
        assertEquals((1..9).toList(), shortcuts)
        Destination.entries.forEachIndexed { index, destination ->
            val ordinal = destination.shortcutOrdinal
            if (ordinal != null) {
                assertEquals(ordinal - 1, index)
                assertEquals(workspaceDigitKeys[ordinal - 1], workspaceDigitKeys[index])
            }
        }
        assertEquals(9, workspaceDigitKeys.size)
    }

    @Test
    fun dispatchConsumesTheFirstEnabledMatchOnly() {
        var first = 0
        var second = 0
        val shortcuts = listOf(
            AppShortcut(key = Key.One) { first++; true },
            AppShortcut(key = Key.One) { second++; true },
        )

        assertTrue(
            shortcuts.dispatchAppShortcut(
                key = Key.One,
                isKeyDown = true,
                commandPressed = true,
                shiftPressed = false,
                altPressed = false,
            ),
        )
        assertEquals(1, first)
        assertEquals(0, second)
    }

    @Test
    fun dispatchSkipsDisabledBindings() {
        var disabled = 0
        val shortcuts = listOf(
            AppShortcut(key = Key.Two, enabled = false) { disabled++; true },
        )

        assertFalse(
            shortcuts.dispatchAppShortcut(
                key = Key.Two,
                isKeyDown = true,
                commandPressed = true,
                shiftPressed = false,
                altPressed = false,
            ),
        )
        assertEquals(0, disabled)
    }

    @Test
    fun unhandledShortcutFallsThroughToTheNextMatch() {
        var fallback = 0
        val shortcuts = listOf(
            AppShortcut(key = Key.Escape, command = false) { false },
            AppShortcut(key = Key.Escape, command = false) { fallback++; true },
        )

        assertTrue(
            shortcuts.dispatchAppShortcut(
                key = Key.Escape,
                isKeyDown = true,
                commandPressed = false,
                shiftPressed = false,
                altPressed = false,
            ),
        )
        assertEquals(1, fallback)
    }

    @Test
    fun plainKeysDoNotMatchCommandBindingsAndKeyUpIsIgnored() {
        var triggered = 0
        val shortcuts = listOf(
            AppShortcut(key = Key.One) { triggered++; true },
        )

        assertFalse(
            shortcuts.dispatchAppShortcut(
                key = Key.One,
                isKeyDown = true,
                commandPressed = false,
                shiftPressed = false,
                altPressed = false,
            ),
        )
        assertFalse(
            shortcuts.dispatchAppShortcut(
                key = Key.One,
                isKeyDown = false,
                commandPressed = true,
                shiftPressed = false,
                altPressed = false,
            ),
        )
        assertEquals(0, triggered)
    }
}
