package ai.saniou.thread.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The tray menu model is the part that can be asserted headlessly. The AWT icon
 * itself is created by `startTray` in production; a CI machine has no system tray,
 * so the menu and the action dispatch are the honest unit boundary.
 */
class DesktopTrayMenuTest {

    @Test
    fun menuOffersTheThreeRealWindowActions() {
        assertEquals(
            listOf(
                DesktopTrayAction.Show,
                DesktopTrayAction.Hide,
                DesktopTrayAction.Quit,
            ),
            DesktopTrayMenu.entries,
        )
        assertEquals("显示 Thread", DesktopTrayMenu.label(DesktopTrayAction.Show))
        assertEquals("隐藏到托盘", DesktopTrayMenu.label(DesktopTrayAction.Hide))
        assertEquals("退出", DesktopTrayMenu.label(DesktopTrayAction.Quit))
        // Labels are unique, so a menu item can never be ambiguous.
        assertEquals(
            DesktopTrayMenu.entries.size,
            DesktopTrayMenu.entries.map { DesktopTrayMenu.label(it) }.distinct().size,
        )
    }

    @Test
    fun eachMenuItemDrivesItsWindowCallback() {
        var shown = 0
        var hidden = 0
        var quits = 0
        val actions = DesktopTrayActions().apply {
            show = { shown += 1 }
            hide = { hidden += 1 }
            quit = { quits += 1 }
        }

        DesktopTrayMenu.entries.forEach(actions::perform)

        assertEquals(1, shown)
        assertEquals(1, hidden)
        assertEquals(1, quits)
        assertTrue(shown + hidden + quits == 3)
    }
}
