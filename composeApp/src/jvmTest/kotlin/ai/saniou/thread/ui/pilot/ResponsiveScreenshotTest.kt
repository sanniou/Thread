package ai.saniou.thread.ui.pilot

import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import ai.saniou.thread.ui.shell.ThreadShellClass
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import ai.saniou.thread.ui.shell.classifyThreadShell
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Slice E6: the desktop window at its three board sizes.
 *
 * Each shot renders the real Channels workspace with the reader open, so a clipped
 * title bar, a lost rail or a squeezed third column would be visible in the PNG rather
 * than only in a token assertion. `design-responsive-900.png` is the fourth size the
 * task's breakpoint list needs: 1024 is the first 3-pane width, 900 the 2-pane width,
 * 1440 the wide-rail threshold.
 */
@OptIn(ExperimentalTestApi::class)
class ResponsiveScreenshotTest {

    @Test
    fun threePaneAt1024() = shoot(1024, 768, "design-responsive-1024.png", ThreadShellClass.Regular)

    @Test
    fun twoPaneAt900() = shoot(900, 700, "design-responsive-900.png", ThreadShellClass.Medium)

    @Test
    fun wideRailAt1440() = shoot(1440, 900, "design-responsive-1440.png", ThreadShellClass.Wide)

    @Test
    fun wideAt1920() = shoot(1920, 1080, "design-responsive-1920.png", ThreadShellClass.Wide)

    private fun shoot(
        width: Int,
        height: Int,
        fileName: String,
        expected: ThreadShellClass,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        setContent { WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies()) }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithText("真实主题标题").performClick()
        waitForIdle()

        assertEquals(expected, classifyThreadShell(width.dp))
        onNodeWithTag(ThreadChannelsTestTags.Reader).assertExists()

        // No clipped chrome: the window card and its titlebar stay inside the root.
        val window = onNodeWithTag(ThreadShellTestTags.Window).getBoundsInRoot()
        assertTrue(window.right.value <= width + 0.5f, "$fileName clips the window's right edge")
        assertTrue(window.bottom.value <= height + 0.5f, "$fileName clips the window's bottom edge")
        assertTrue(window.left.value >= 0f && window.top.value >= 0f, "$fileName pushes the card offscreen")
        onNodeWithTag(ThreadShellTestTags.TitleBar).assertExists()
        onNodeWithTag(ThreadShellTestTags.Rail).assertExists()

        val image = onNodeWithTag(ThreadShellTestTags.Shell).captureToImage()
        writePng(image, fileName, width, height)
    }

    private fun writePng(image: ImageBitmap, name: String, width: Int, height: Int) {
        val pixels = image.toPixelMap()
        val colors = HashSet<Int>()
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) colors += pixels[x, y].toArgb()
        }
        assertTrue(colors.size > 1, "$name is a flat fill")
        assertEquals(width, pixels.width, "$name was captured at the wrong width")
        assertEquals(height, pixels.height, "$name was captured at the wrong height")
        val directory = File("build/reports/workspace")
        directory.mkdirs()
        ImageIO.write(image.toAwtImage(), "png", File(directory, name))
    }
}
