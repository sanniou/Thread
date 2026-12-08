package ai.saniou.thread.v3.pilot

import ai.saniou.coreui.v3.tokens.ThreadV3ThemeMode
import ai.saniou.thread.v3.pages.channels.V3ChannelsTestTags
import ai.saniou.thread.v3.pages.feed.V3FeedTestTags
import ai.saniou.thread.v3.shell.ThreadV3ShellTestTags
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Render proof of the pilot in the two required themes (contract §6: Paper + Graphite).
 * PNGs land in `build/reports/v3-pilot/`; assertions only check that a real, multi-colour
 * bitmap was produced, never pixel goldens.
 */
@OptIn(ExperimentalTestApi::class)
class V3PilotScreenshotTest {

    @Test
    fun paperWorkspaceScreenshot() = shoot(ThreadV3ThemeMode.Paper, "v3-pilot-paper.png")

    @Test
    fun graphiteWorkspaceScreenshot() = shoot(ThreadV3ThemeMode.Graphite, "v3-pilot-graphite.png")

    @Test
    fun paperFeedScreenshot() = shootFeed(ThreadV3ThemeMode.Paper, "v3-pilot-feed-paper.png")

    @Test
    fun graphiteFeedScreenshot() = shootFeed(ThreadV3ThemeMode.Graphite, "v3-pilot-feed-graphite.png")

    /**
     * The Feed destination with a row really open: list on the left, the shared reader on the
     * right. The rows carry all three states the contract asks for (unread, saved, no count).
     */
    private fun shootFeed(mode: ThreadV3ThemeMode, fileName: String) =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = V3PilotFeedDependencies(
                page = { _, _ -> Result.success(v3TestFeedPage(items = v3TestFeedRows())) },
            )
            setContent {
                V3PilotTestHost(
                    channelDependencies = V3PilotChannelDependencies(),
                    feedDependencies = feeds,
                    mode = mode,
                )
            }
            waitForIdle()
            onNodeWithText("信息流").performClick()
            waitForIdle()
            onNodeWithTag(V3FeedTestTags.row("nmb:t1")).performClick()
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.List).assertExists()
            onNodeWithTag(V3FeedTestTags.Reader).assertExists()

            val image = onNodeWithTag(ThreadV3ShellTestTags.Shell).captureToImage()
            writePng(image, fileName)
        }

    private fun shoot(mode: ThreadV3ThemeMode, fileName: String) = runDesktopComposeUiTest(width = 1440, height = 900) {
        val channels = V3PilotChannelDependencies()
        val threads = V3PilotThreadDependencies()
        setContent {
            V3PilotTestHost(
                channelDependencies = channels,
                threadDependencies = threads,
                mode = mode,
            )
        }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        // The channel header prints the catalog's own counters and a sort row the source honours.
        onNodeWithText("120 主题 · 860 回复").assertExists()
        onNodeWithText("发贴时间").assertExists()
        onNodeWithText("真实主题标题").performClick()
        waitForIdle()
        // The reader draws the floor rail instead of a duplicate 12/38 pill (contract §8.3).
        onNodeWithTag(V3ChannelsTestTags.FloorRail).assertExists()

        val image = onNodeWithTag(ThreadV3ShellTestTags.Shell).captureToImage()
        writePng(image, fileName)
        val reader = onNodeWithTag(V3ChannelsTestTags.Reader).captureToImage()
        writePng(reader, fileName.replace(".png", "-reader.png"))
    }

    private fun writePng(image: ImageBitmap, name: String) {
        val pixels = image.toPixelMap()
        val colors = HashSet<Int>()
        var opaque = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val argb = pixels[x, y].toArgb()
                colors += argb
                if (argb ushr 24 != 0) opaque++
            }
        }
        assertTrue(opaque > 0, "$name is fully transparent")
        assertTrue(colors.size > 1, "$name is a flat fill; the pilot did not render")

        val directory = File("build/reports/v3-pilot")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image.toAwtImage(), "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
