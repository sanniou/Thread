package ai.saniou.thread.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The tray menu model is the part that can be asserted headlessly. The AWT icon
 * itself is created by `startTray` in production; a CI machine has no system tray,
 * so the menu and the action dispatch are the honest unit boundary.
 */
class DesktopTrayMenuV2Test {

    @Test
    fun menuOffersTheThreeRealWindowActions() {
        assertEquals(
            listOf(
                DesktopTrayActionV2.Show,
                DesktopTrayActionV2.Hide,
                DesktopTrayActionV2.Quit,
            ),
            DesktopTrayMenuV2.entries,
        )
        assertEquals("显示 Thread", DesktopTrayMenuV2.label(DesktopTrayActionV2.Show))
        assertEquals("隐藏到托盘", DesktopTrayMenuV2.label(DesktopTrayActionV2.Hide))
        assertEquals("退出", DesktopTrayMenuV2.label(DesktopTrayActionV2.Quit))
        // Labels are unique, so a menu item can never be ambiguous.
        assertEquals(
            DesktopTrayMenuV2.entries.size,
            DesktopTrayMenuV2.entries.map { DesktopTrayMenuV2.label(it) }.distinct().size,
        )
    }

    @Test
    fun eachMenuItemDrivesItsWindowCallback() {
        var shown = 0
        var hidden = 0
        var quits = 0
        val actions = DesktopTrayActionsV2().apply {
            show = { shown += 1 }
            hide = { hidden += 1 }
            quit = { quits += 1 }
        }

        DesktopTrayMenuV2.entries.forEach(actions::perform)

        assertEquals(1, shown)
        assertEquals(1, hidden)
        assertEquals(1, quits)
        assertTrue(shown + hidden + quits == 3)
    }
}
