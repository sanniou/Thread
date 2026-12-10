package ai.saniou.thread.ui.pilot

import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import ai.saniou.thread.ui.pages.channels.ThreadPostContentTestTags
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
 * than only in a token assertion. 1024 is the first 3-pane width, 900 the 2-pane width,
 * 1440 the wide-rail threshold and 1920 the widest board. 1440 is shot here as
 * `design-responsive-1440.png`: `workspace-paper.png` is the same shell, but this one
 * carries the poll-in-pane assertion at a real 1440 window, which a token assertion cannot.
 *
 * Each shot also asserts the poll card stays inside the reading pane. At 1024 the card
 * used to be clipped by the window edge (the reader pane is ~330dp there) and its option
 * labels broke mid-word; a bitmap alone would show that, but only a bounds check fails the
 * build when it comes back.
 */
@OptIn(ExperimentalTestApi::class)
class ResponsiveScreenshotTest {

    @Test
    fun threePaneAt1024() = shoot(1024, 768, "design-responsive-1024.png", ThreadShellClass.Regular)

    @Test
    fun twoPaneAt900() = shoot(900, 700, "design-responsive-900.png", ThreadShellClass.Medium)

    // The wide-rail threshold itself, at a real 1440 window: the poll must still fit the
    // reader pane here, not just at the 1024 width where it used to clip.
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

        // The poll card must stay inside the reader pane at every size: the 1024 case is
        // the one that clipped, because the reading column there is narrower than the
        // card's minimum content width used to be.
        val reader = onNodeWithTag(ThreadChannelsTestTags.Reader).getBoundsInRoot()
        val card = onNodeWithTag(ThreadPostContentTestTags.PollCard).getBoundsInRoot()
        assertTrue(
            card.left >= reader.left - 1.dp && card.right <= reader.right + 1.dp,
            "$fileName clips the poll card: card=$card reader=$reader",
        )
        assertTrue(card.right > card.left, "$fileName painted an empty poll card")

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
