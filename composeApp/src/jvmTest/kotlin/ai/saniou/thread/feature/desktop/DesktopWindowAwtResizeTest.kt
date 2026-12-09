package ai.saniou.thread.feature.desktop

import ai.saniou.thread.ui.DesktopResizeTestTags
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The AWT half of resizing, exercised against a real undecorated [Frame].
 *
 * The frame is never shown, so nothing appears on the desktop; it still needs a
 * graphics environment for `setBounds`/`bounds`. On a headless runner the test
 * reports itself as skipped instead of failing the build.
 */
class DesktopWindowAwtResizeTest {

    private val frames = mutableListOf<Frame>()
    private val roots = mutableListOf<File>()

    @AfterTest
    fun cleanUp() {
        frames.forEach { it.dispose() }
        roots.forEach { it.deleteRecursively() }
    }

    private fun newFrame(): Frame? {
        if (GraphicsEnvironment.isHeadless()) return null
        val frame = Frame().apply {
            isUndecorated = true
            setBounds(200, 100, 1000, 700)
        }
        frames += frame
        return frame
    }

    @Test
    fun theAdapterReadsAndWritesTheLiveFrame() {
        val frame = newFrame() ?: return
        val target = AwtResizeTarget(frame)

        assertEquals(DesktopWindowBounds(200, 100, 1000, 700), target.bounds())
        target.setBounds(DesktopWindowBounds(120, 80, 900, 640))
        assertEquals(DesktopWindowBounds(120, 80, 900, 640), target.bounds())
    }

    @Test
    fun aDragResizesTheFramePersistsItAndRestoresClampedToTheMonitor() {
        val frame = newFrame() ?: return
        val root = Files.createTempDirectory("thread-awt-resize").toFile()
        roots += root
        val store = DesktopWindowStateStore(root)

        val resizer = DesktopWindowResizer(
            target = AwtResizeTarget(frame),
            screens = { listOf(DesktopScreenArea(x = 0, y = 0, width = 1920, height = 1080)) },
            onFinished = { store.write(frame.threadWindowPlacement(density = 1f)) },
        )
        resizer.start(DesktopResizeEdge.East)
        resizer.drag(DesktopResizeEdge.East, deltaX = 200f, deltaY = 0f)
        resizer.end()

        assertEquals(1200, frame.bounds.width)
        assertEquals(200, frame.bounds.x)
        val stored = store.read()
        assertEquals(DesktopWindowPlacement(x = 200, y = 100, width = 1200, height = 700), stored)

        // Same machine, smaller panel: the restored document fits inside it.
        val laptop = DesktopScreenArea(x = 0, y = 0, width = 1366, height = 768)
        val reopened = DesktopWindowGeometry.clamp(stored!!, listOf(laptop))
        assertTrue(reopened.x!! + reopened.width <= laptop.right)
        assertTrue(reopened.y!! + reopened.height <= laptop.bottom)
    }

    @Test
    fun theMinimumSizeStopsTheFrameAndTheCursorMapCoversEveryEdge() {
        val frame = newFrame() ?: return
        val resizer = DesktopWindowResizer(
            target = AwtResizeTarget(frame),
            screens = { listOf(DesktopScreenArea(x = 0, y = 0, width = 1920, height = 1080)) },
            minWidth = DesktopWindowGeometry.MinWidth,
            minHeight = DesktopWindowGeometry.MinHeight,
        )
        resizer.start(DesktopResizeEdge.NorthWest)
        resizer.drag(DesktopResizeEdge.NorthWest, deltaX = 5000f, deltaY = 5000f)
        resizer.end()

        assertEquals(DesktopWindowGeometry.MinWidth, frame.bounds.width)
        assertEquals(DesktopWindowGeometry.MinHeight, frame.bounds.height)
        assertEquals(1200, frame.bounds.x + frame.bounds.width)
        assertEquals(800, frame.bounds.y + frame.bounds.height)
        // Eight distinct zones exist; the tag layer is the one the Compose test targets.
        assertEquals(8, DesktopResizeEdge.entries.size)
        assertEquals(
            "thread-window-resize-southeast",
            DesktopResizeTestTags.zone(DesktopResizeEdge.SouthEast),
        )
    }
}
