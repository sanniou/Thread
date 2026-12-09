package ai.saniou.thread.feature.desktop

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Resize math is the part of the drag that can leave the window unusable: a stale
 * minimum, a monitor that is smaller than the floor, or a maximized frame whose screen
 * size is persisted as its floating size. All of it is pure, so it is pinned here
 * without a display server.
 */
class DesktopWindowResizeTest {

    private val primary = DesktopScreenArea(x = 0, y = 0, width = 1920, height = 1080)
    private val start = DesktopWindowBounds(x = 200, y = 160, width = 1200, height = 800)

    private fun resize(
        edge: DesktopResizeEdge,
        dx: Int,
        dy: Int,
        screens: List<DesktopScreenArea> = listOf(primary),
    ) = DesktopWindowResize.resize(start, edge, dx, dy, screens)

    @Test
    fun eastAndSouthGrowWhileTheOppositeEdgesStayAnchored() {
        val east = resize(DesktopResizeEdge.East, dx = 240, dy = 0)
        assertEquals(200, east.x)
        assertEquals(1440, east.width)

        val south = resize(DesktopResizeEdge.South, dx = 0, dy = 120)
        assertEquals(160, south.y)
        assertEquals(920, south.height)
    }

    @Test
    fun westAndNorthMoveTheirEdgeAndKeepTheFarOneAnchored() {
        val west = resize(DesktopResizeEdge.West, dx = -200, dy = 0)
        assertEquals(0, west.x)
        assertEquals(1400, west.width)
        assertEquals(start.right, west.right)

        val north = resize(DesktopResizeEdge.North, dx = 0, dy = -160)
        assertEquals(0, north.y)
        assertEquals(960, north.height)
        assertEquals(start.bottom, north.bottom)
    }

    @Test
    fun cornersEditBothAxesAtOnce() {
        val southEast = resize(DesktopResizeEdge.SouthEast, dx = 80, dy = 60)
        assertEquals(200, southEast.x)
        assertEquals(160, southEast.y)
        assertEquals(1280, southEast.width)
        assertEquals(860, southEast.height)

        val northWest = resize(DesktopResizeEdge.NorthWest, dx = 120, dy = 80)
        assertEquals(320, northWest.x)
        assertEquals(240, northWest.y)
        assertEquals(1080, northWest.width)
        assertEquals(720, northWest.height)
    }

    @Test
    fun minimumSizeWinsAndTheAnchoredEdgeDoesNotMove() {
        val west = resize(DesktopResizeEdge.West, dx = 5000, dy = 0)
        assertEquals(DesktopWindowResize.MinWidth, west.width)
        assertEquals(start.right, west.right)

        val north = resize(DesktopResizeEdge.North, dx = 0, dy = 5000)
        assertEquals(DesktopWindowResize.MinHeight, north.height)
        assertEquals(start.bottom, north.bottom)

        val southEastInwards = resize(DesktopResizeEdge.SouthEast, dx = -5000, dy = -5000)
        assertEquals(200, southEastInwards.x)
        assertEquals(160, southEastInwards.y)
        assertEquals(DesktopWindowResize.MinWidth, southEastInwards.width)
        assertEquals(DesktopWindowResize.MinHeight, southEastInwards.height)
    }

    @Test
    fun theWindowCannotBeDraggedBeyondTheReportedMonitors() {
        val east = resize(DesktopResizeEdge.East, dx = 5000, dy = 0)
        assertEquals(primary.right, east.right)

        val south = resize(DesktopResizeEdge.South, dx = 0, dy = 5000)
        assertEquals(primary.bottom, south.bottom)

        val west = resize(DesktopResizeEdge.West, dx = -5000, dy = 0)
        assertEquals(primary.x, west.x)

        val north = resize(DesktopResizeEdge.North, dx = 0, dy = -5000)
        assertEquals(primary.y, north.y)
    }

    @Test
    fun aLeftHandMonitorLetsTheWestEdgeGoNegative() {
        val left = DesktopScreenArea(x = -1920, y = 0, width = 1920, height = 1080)
        val west = DesktopWindowResize.resize(
            start,
            DesktopResizeEdge.West,
            deltaX = -2000,
            deltaY = 0,
            screens = listOf(primary, left),
        )
        assertEquals(-1800, west.x)
        assertEquals(start.right - (-1800), west.width)
    }

    @Test
    fun noReportedScreensStillAppliesTheMinimum() {
        // Without a display there is no monitor limit, but shrinking past the floor
        // must still stop at the minimum instead of inverting the rectangle.
        val west = resize(DesktopResizeEdge.West, dx = 5000, dy = 0, screens = emptyList())
        assertEquals(DesktopWindowResize.MinWidth, west.width)
        val north = resize(DesktopResizeEdge.North, dx = 0, dy = 5000, screens = emptyList())
        assertEquals(DesktopWindowResize.MinHeight, north.height)
    }

    @Test
    fun theResizerAppliesEachSampleFromTheGestureOriginWithNoDrift() {
        val target = FakeResizeTarget(start)
        val resizer = DesktopWindowResizer(target, screens = { listOf(primary) })
        resizer.start(DesktopResizeEdge.East)

        // Drag past the monitor limit, then back — the width returns to the pointer,
        // not to a width reduced by the earlier clamp.
        resizer.drag(DesktopResizeEdge.East, deltaX = 900f, deltaY = 0f)
        assertEquals(primary.right, target.bounds().right)
        resizer.drag(DesktopResizeEdge.East, deltaX = -600f, deltaY = 0f)
        assertEquals(start.width + 300, target.bounds().width)

        var finished: DesktopWindowBounds? = null
        val finishing = DesktopWindowResizer(
            target,
            screens = { listOf(primary) },
            onFinished = { finished = it },
        )
        finishing.start(DesktopResizeEdge.South)
        finishing.drag(DesktopResizeEdge.South, 0f, 40f)
        finishing.end()
        assertEquals(target.bounds(), assertNotNull(finished))
        assertTrue(finished.height > start.height, "the settled rectangle must be reported")
    }

    @Test
    fun devicePixelsConvertToTheDpDocumentAtBothDensities() {
        val bounds = DesktopWindowBounds(x = 200, y = 100, width = 1600, height = 900)
        assertEquals(
            DesktopWindowPlacement(x = 200, y = 100, width = 1600, height = 900),
            windowPlacementOf(bounds, density = 1f, maximized = false),
        )
        assertEquals(
            DesktopWindowPlacement(x = 100, y = 50, width = 800, height = 450),
            windowPlacementOf(bounds, density = 2f, maximized = false),
        )
    }

    @Test
    fun aMaximizedFrameKeepsItsFloatingRectangleInTheDocument() {
        val floating = DesktopWindowPlacement(x = 120, y = 80, width = 1440, height = 900)
        val maximized = DesktopWindowPlacement(x = 0, y = 0, width = 1920, height = 1080, maximized = true)

        assertEquals(
            floating.copy(maximized = true),
            windowPlacementForStore(maximized, floating),
        )
        // A floating frame is stored as-is.
        assertEquals(floating, windowPlacementForStore(floating, maximized))
        // Nothing stored yet: the current frame is the only truth.
        assertEquals(maximized, windowPlacementForStore(maximized, previous = null))
    }

    @Test
    fun aResizeRoundTripsThroughTheStoreAndIsClampedToTheCurrentMonitor() {
        val root: File = Files.createTempDirectory("thread-resize-state").toFile()
        try {
            val store = DesktopWindowStateStore(root)
            val resized = windowPlacementOf(
                DesktopWindowBounds(x = 300, y = 120, width = 1100, height = 720),
                density = 1f,
                maximized = false,
            )
            store.write(resized)
            assertEquals(resized, store.read())

            // Reopening on a smaller laptop must fit, not overflow.
            val laptop = DesktopScreenArea(x = 0, y = 0, width = 1366, height = 768)
            val reopened = DesktopWindowGeometry.clamp(assertNotNull(store.read()), listOf(laptop))
            assertEquals(1100, reopened.width)
            assertEquals(720, reopened.height)
            assertTrue(reopened.x!! + reopened.width <= laptop.right)
            assertTrue(reopened.y!! + reopened.height <= laptop.bottom)
        } finally {
            root.deleteRecursively()
        }
    }

    private class FakeResizeTarget(private var current: DesktopWindowBounds) : DesktopResizeTarget {
        override fun bounds(): DesktopWindowBounds = current

        override fun setBounds(bounds: DesktopWindowBounds) {
            current = bounds
        }
    }
}
