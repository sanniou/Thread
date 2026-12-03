package ai.saniou.thread.v2.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Window geometry is the one persisted thing that can make the app *unreachable*:
 * a stale monitor, a negative coordinate on a disconnected display, or a corrupt
 * file. The codec and the clamp are pure so every one of those is pinned here
 * without a display server.
 */
class DesktopWindowGeometryV2Test {

    private val primary = DesktopScreenAreaV2(x = 0, y = 0, width = 1920, height = 1080)
    private val left = DesktopScreenAreaV2(x = -1920, y = 0, width = 1920, height = 1080)

    private fun assertInside(
        placement: DesktopWindowPlacementV2,
        screen: DesktopScreenAreaV2,
    ) {
        val x = assertNotNull(placement.x, "expected an absolute position")
        val y = assertNotNull(placement.y, "expected an absolute position")
        assert(x >= screen.x && x + placement.width <= screen.right) {
            "x=$x width=${placement.width} not inside ${screen.x}..${screen.right}"
        }
        assert(y >= screen.y && y + placement.height <= screen.bottom) {
            "y=$y height=${placement.height} not inside ${screen.y}..${screen.bottom}"
        }
    }

    @Test
    fun encodeDecodeRoundTripsPositionSizeAndMaximized() {
        listOf(
            DesktopWindowPlacementV2(x = 120, y = 80, width = 1440, height = 900),
            DesktopWindowPlacementV2(x = -1500, y = -40, width = 1200, height = 800),
            DesktopWindowPlacementV2(x = null, y = null, width = 1280, height = 820),
            DesktopWindowPlacementV2(x = 0, y = 0, width = 1920, height = 1080, maximized = true),
        ).forEach { placement ->
            assertEquals(placement, DesktopWindowGeometryV2.decode(DesktopWindowGeometryV2.encode(placement)))
        }
    }

    @Test
    fun corruptDocumentDecodesToNull() {
        listOf(
            null,
            "",
            "   ",
            "nonsense",
            "{",
            "[]",
            "{}",
            """{"version":2,"width":1280,"height":820}""",
            """{"version":1,"height":820}""",
            """{"version":1,"width":0,"height":0}""",
            """{"version":1,"width":"1280","height":"820"}""",
        ).forEach { raw ->
            assertNull(DesktopWindowGeometryV2.decode(raw), "raw=$raw")
        }
    }

    @Test
    fun missingPositionIsKeptForACenteredWindow() {
        val decoded = assertNotNull(DesktopWindowGeometryV2.decode("""{"version":1,"width":900,"height":700}"""))
        assertNull(decoded.x)
        assertNull(decoded.y)
        assertEquals(false, decoded.maximized)
    }

    @Test
    fun placementOnADisconnectedMonitorIsRecenteredOnTheRemainingScreen() {
        val saved = DesktopWindowPlacementV2(x = 4200, y = 900, width = 1200, height = 800)

        val clamped = DesktopWindowGeometryV2.clamp(saved, listOf(primary))

        assertInside(clamped, primary)
        assertEquals(1200, clamped.width)
        assertEquals(800, clamped.height)
        assertEquals(false, clamped.maximized)
    }

    @Test
    fun negativeCoordinatesSurviveWhenAMonitorCoversThem() {
        val saved = DesktopWindowPlacementV2(x = -1400, y = 100, width = 1200, height = 800)

        val clamped = DesktopWindowGeometryV2.clamp(saved, listOf(primary, left))

        assertEquals(saved, clamped)
    }

    @Test
    fun negativeCoordinatesAreMovedInsideWhenNoLeftMonitorExists() {
        val saved = DesktopWindowPlacementV2(x = -1400, y = 100, width = 1200, height = 800)

        val clamped = DesktopWindowGeometryV2.clamp(saved, listOf(primary))

        assertInside(clamped, primary)
    }

    @Test
    fun maximizedStateSurvivesClamping() {
        val saved = DesktopWindowPlacementV2(x = 9000, y = 9000, width = 1600, height = 1000, maximized = true)

        val clamped = DesktopWindowGeometryV2.clamp(saved, listOf(primary))

        assertEquals(true, clamped.maximized)
        assertInside(clamped, primary)
    }

    @Test
    fun tinyAndHugeSizesAreClampedToTheUsableRange() {
        val tiny = DesktopWindowGeometryV2.clamp(
            DesktopWindowPlacementV2(x = 10, y = 10, width = 200, height = 120),
            listOf(primary),
        )
        assertEquals(DesktopWindowGeometryV2.MinWidth, tiny.width)
        assertEquals(DesktopWindowGeometryV2.MinHeight, tiny.height)

        val huge = DesktopWindowGeometryV2.clamp(
            DesktopWindowPlacementV2(x = 0, y = 0, width = 6000, height = 4000),
            listOf(primary),
        )
        assertEquals(primary.width, huge.width)
        assertEquals(primary.height, huge.height)
        assertInside(huge, primary)
    }

    @Test
    fun windowWiderThanTheTargetMonitorIsFittedInsteadOfOverflowing() {
        val laptop = DesktopScreenAreaV2(x = 0, y = 0, width = 1366, height = 768)
        val saved = DesktopWindowPlacementV2(x = 100, y = 100, width = 1900, height = 1000)

        val clamped = DesktopWindowGeometryV2.clamp(saved, listOf(laptop))

        assertEquals(laptop.width, clamped.width)
        assertEquals(laptop.height, clamped.height)
        assertInside(clamped, laptop)
    }

    @Test
    fun partiallyVisibleWindowIsKeptWhenEnoughOfItIsReachable() {
        // Right edge hangs off the monitor by 400px but the title bar is visible.
        val saved = DesktopWindowPlacementV2(x = 900, y = 100, width = 900, height = 700)

        val clamped = DesktopWindowGeometryV2.clamp(saved, listOf(primary))

        assertEquals(900, clamped.x)
        assertEquals(100, clamped.y)
    }

    @Test
    fun noReportedScreenFallsBackToACenteredDefaultSize() {
        val saved = DesktopWindowPlacementV2(x = 100, y = 100, width = 300, height = 200, maximized = true)

        val clamped = DesktopWindowGeometryV2.clamp(saved, emptyList())

        assertNull(clamped.x)
        assertNull(clamped.y)
        assertEquals(DesktopWindowGeometryV2.MinWidth, clamped.width)
        assertEquals(DesktopWindowGeometryV2.MinHeight, clamped.height)
        assertEquals(true, clamped.maximized)
    }

    @Test
    fun defaultPlacementMatchesThePreviousHardcodedWindow() {
        assertEquals(1280, DesktopWindowGeometryV2.Default.width)
        assertEquals(820, DesktopWindowGeometryV2.Default.height)
        assertNull(DesktopWindowGeometryV2.Default.x)
        assertNull(DesktopWindowGeometryV2.Default.y)
    }
}
