package ai.saniou.thread.v2.desktop

import java.awt.Frame
import java.awt.GraphicsEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The AWT adapter around the pure geometry model: the live window is read back in
 * dp (density-aware), and the maximized bit survives the round trip.
 *
 * Skipped where the JVM has no display (headless CI): there is then no frame to
 * read, and the pure clamp tests already cover the decision logic.
 */
class DesktopWindowAdapterV2Test {

    @Test
    fun readsTheLiveWindowGeometryInDp() {
        if (GraphicsEnvironment.isHeadless()) return
        val frame = Frame()
        try {
            frame.setBounds(40, 60, 1000, 700)
            assertEquals(
                DesktopWindowPlacementV2(x = 40, y = 60, width = 1000, height = 700),
                desktopWindowPlacementV2(frame, density = 1f),
            )
            // A 2x density halves every dp number, which is what gets persisted.
            frame.setBounds(40, 60, 1000, 700)
            assertEquals(
                DesktopWindowPlacementV2(x = 20, y = 30, width = 500, height = 350),
                desktopWindowPlacementV2(frame, density = 2f),
            )
            assertFalse(desktopWindowPlacementV2(frame).maximized)
        } finally {
            frame.dispose()
        }
    }

    @Test
    fun maximizedStateIsReportedFromTheFrameExtendedState() {
        if (GraphicsEnvironment.isHeadless()) return
        val frame = Frame()
        try {
            frame.extendedState = frame.extendedState or Frame.MAXIMIZED_BOTH
            assertTrue(desktopWindowPlacementV2(frame, density = 1f).maximized)

            // A plain resize that AWT reports as normal clears the bit, so the next
            // saved placement is not "maximized" forever.
            frame.extendedState = Frame.NORMAL
            assertFalse(desktopWindowPlacementV2(frame, density = 1f).maximized)
        } finally {
            frame.dispose()
        }
    }

    @Test
    fun realScreenListIsReportedWhenADisplayExists() {
        if (GraphicsEnvironment.isHeadless()) return
        val screens = desktopScreenAreasV2()
        assertTrue(screens.isNotEmpty(), "a displayed JVM must report at least one screen")
        screens.forEach { screen ->
            assertTrue(screen.width > 0 && screen.height > 0)
        }
        // A window saved for this display survives clamping unchanged.
        val saved = DesktopWindowPlacementV2(
            x = screens.first().x + 20,
            y = screens.first().y + 20,
            width = 1000,
            height = 700,
        )
        assertEquals(saved, DesktopWindowGeometryV2.clamp(saved, screens))
    }
}
