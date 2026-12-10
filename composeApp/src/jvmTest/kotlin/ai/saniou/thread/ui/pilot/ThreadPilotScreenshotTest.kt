package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import ai.saniou.thread.ui.pages.feed.ThreadFeedTestTags
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import java.awt.image.BufferedImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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
 * PNGs land in `build/reports/workspace/`; assertions only check that a real, multi-colour
 * bitmap was produced, never pixel goldens.
 */
@OptIn(ExperimentalTestApi::class)
class WorkspaceScreenshotTest {

    @Test
    fun paperWorkspaceScreenshot() = shoot(ThreadThemeMode.Paper, "workspace-paper.png")

    @Test
    fun graphiteWorkspaceScreenshot() = shoot(ThreadThemeMode.Graphite, "workspace-graphite.png")

    @Test
    fun paperFeedScreenshot() = shootFeed(ThreadThemeMode.Paper, "workspace-feed-paper.png")

    @Test
    fun graphiteFeedScreenshot() = shootFeed(ThreadThemeMode.Graphite, "workspace-feed-graphite.png")

    /**
     * Slice E3 proof: the composer, the dock it belongs to and the reader pane it is
     * hosted by, captured from one composition so a palette or spacing divergence between
     * the two token stacks would be visible as a seam. One PNG, three panels.
     */
    @Test
    fun designTokenConvergenceScreenshot() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val source = threadTestSource.copy(
            capabilities = threadTestSource.capabilities.copy(supportsTopicCreation = true),
        )
        val channels = WorkspaceChannelDependencies(source = source, supportsComposing = true)
        val threads = WorkspaceThreadDependencies()
        setContent {
            WorkspaceTestHost(
                channelDependencies = channels,
                threadDependencies = threads,
                mode = ThreadThemeMode.Paper,
            )
        }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithText("真实主题标题").performClick()
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.ComposerDock).assertExists()
        val reader = onNodeWithTag(ThreadChannelsTestTags.Reader).captureToImage()
        val dock = onNodeWithTag(ThreadChannelsTestTags.ComposerDock).captureToImage()

        onAllNodesWithTag(ThreadChannelsTestTags.ComposeAction).onFirst().performClick()
        waitForIdle()
        // 1440dp is the wide shell class, where 发帖 owns the pane instead of floating.
        onNodeWithTag(ThreadChannelsTestTags.ComposeFullPane).assertExists()
        val composer = onNodeWithTag(ThreadChannelsTestTags.ComposeFullPane).captureToImage()

        writeStrip(
            name = "design-token-convergence.png",
            panels = listOf(composer, dock, reader),
        )
    }

    /**
     * The Feed destination with a row really open: list on the left, the shared reader on the
     * right. The rows carry all three states the contract asks for (unread, saved, no count).
     */
    private fun shootFeed(mode: ThreadThemeMode, fileName: String) =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = WorkspaceFeedDependencies(
                page = { _, _ -> Result.success(threadTestFeedPage(items = threadTestFeedRows())) },
            )
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    feedDependencies = feeds,
                    mode = mode,
                )
            }
            waitForIdle()
            onNodeWithText(ThreadDestination.Feed.label).performClick()
            waitForIdle()
            onNodeWithTag(ThreadFeedTestTags.row("nmb:t1")).performClick()
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.List).assertExists()
            onNodeWithTag(ThreadFeedTestTags.Reader).assertExists()

            val image = onNodeWithTag(ThreadShellTestTags.Shell).captureToImage()
            writePng(image, fileName)
        }

    private fun shoot(mode: ThreadThemeMode, fileName: String) = runDesktopComposeUiTest(width = 1440, height = 900) {
        val channels = WorkspaceChannelDependencies()
        val threads = WorkspaceThreadDependencies()
        setContent {
            WorkspaceTestHost(
                channelDependencies = channels,
                threadDependencies = threads,
                mode = mode,
            )
        }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        // The channel header and the still-visible channel row both print the catalog's
        // own counters; the sort row is one the source honours.
        onAllNodesWithText("120 主题 · 860 回复").onFirst().assertExists()
        onNodeWithText("发贴时间").assertExists()
        onNodeWithText("真实主题标题").performClick()
        waitForIdle()
        // The reader draws the floor rail instead of a duplicate 12/38 pill (contract §8.3).
        onNodeWithTag(ThreadChannelsTestTags.FloorRail).assertExists()

        val image = onNodeWithTag(ThreadShellTestTags.Shell).captureToImage()
        writePng(image, fileName)
        // No derived `-reader.png`: the reader panel at this size is already its own board
        // (`design-reader-parity.png`, DesignParityScreenshotTest), and writing a second
        // copy under a second name made two files that were the same picture.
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

        writeFile(image.toAwtImage(), name)
    }

    /**
     * Lays the panels out left to right on one canvas. The compositor is the proof that
     * the composer and the reader were painted by the same theme in the same frame.
     */
    private fun writeStrip(name: String, panels: List<ImageBitmap>) {
        val gap = 16
        val awt = panels.map { it.toAwtImage() }
        val width = awt.sumOf { it.width } + gap * (awt.size - 1)
        val height = awt.maxOf { it.height }
        val sheet = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val graphics = sheet.createGraphics()
        // The board's own canvas behind the panels, so the strip reads as one workspace.
        graphics.color = java.awt.Color(0xE8, 0xE8, 0xFB)
        graphics.fillRect(0, 0, width, height)
        var x = 0
        awt.forEach { panel ->
            graphics.drawImage(panel, x, (height - panel.height) / 2, null)
            x += panel.width + gap
        }
        graphics.dispose()
        writeFile(sheet, name)
    }

    private fun writeFile(image: java.awt.image.BufferedImage, name: String) {
        val colors = HashSet<Int>()
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                colors += image.getRGB(x, y)
            }
        }
        assertTrue(colors.size > 1, "$name is a flat fill; the pilot did not render")
        val directory = File("build/reports/workspace")
        directory.mkdirs()
        val file = File(directory, name)
        ImageIO.write(image, "png", file)
        assertTrue(file.length() > 0, "$name was not written")
    }
}
