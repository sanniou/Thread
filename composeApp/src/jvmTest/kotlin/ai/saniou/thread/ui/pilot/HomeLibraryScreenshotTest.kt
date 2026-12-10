package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.ui.pages.chat.ThreadChatDependencies
import ai.saniou.thread.ui.pages.chat.ThreadChatPage
import ai.saniou.thread.ui.pages.home.ParityHistoryRepository
import ai.saniou.thread.ui.pages.home.ParitySourceRepository
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * The E4 screenshot: Home's continue-reading grid plus rail on top, Library's section rail
 * below, stitched into one `design-home-library.png`. Both halves render the real pages with
 * the test host's repositories (empty Library stores, real-shaped Home data).
 */
@OptIn(ExperimentalTestApi::class)
class HomeLibraryScreenshotTest {

    @Test
    fun homeGridAndRailWithTheLibraryRail() {
        val (home, canvas) = shootHome()
        val library = shootLibrary()
        // Stitched on the theme canvas and trimmed per panel: raw, the two shell captures
        // kept their 12dp canvas inset on every side, which is the flat 8px band the board
        // read as a seam between the two plates.
        // A fixed 16px gutter says "two windows" on purpose; trimming alone would butt the
        // two plates together and read as one window with a stray band.
        val combined = stitchPanels(home, library, gutterColor = canvas, panelGap = 16)
        val directory = File("build/reports/workspace")
        directory.mkdirs()
        ImageIO.write(combined, "png", File(directory, "design-home-library.png"))
        combined.assertNoDefectBands("design-home-library.png")
    }

    /**
     * Tall enough for Home's whole reading column: at 900dp the capture cut the 未读 metric
     * cards at y≈900 and dropped 快捷入口 entirely. 1180dp fits the hero, the 继续阅读 grid,
     * 推荐, 未读 and 快捷入口 with the window's own insets, and no further — the panel is
     * sized to its content, not to an arbitrary tall window.
     *
     * The 继续阅读 rows are [E7History] — four posts whose covers are served by the loopback
     * [E7ImageServer] — not `historyRows()`: that fixture points its covers at
     * `https://example.com/...`, which no test can load, so the grid photographed four empty
     * `surfaceSunken` boxes. The real bytes are awaited by [settleImages] before the capture,
     * exactly as `AvatarsHomeToastScreenshotTest` does for its avatars.
     */
    private fun shootHome(): Pair<BufferedImage, Int> {
        lateinit var image: BufferedImage
        var canvas = 0
        runDesktopComposeUiTest(width = 1440, height = 1180) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    canvas = ThreadTheme.colors.canvas.toArgb()
                    WorkspaceTestHost(
                        channelDependencies = WorkspaceChannelDependencies(),
                        historyRepository = ParityHistoryRepository(E7History),
                        sourceRepository = ParitySourceRepository(followable = true),
                        initialDestination = ThreadDestination.Home,
                    )
                }
            }
            waitForIdle()
            onNodeWithText("继续阅读").assertExists()
            onNodeWithText("推荐话题").assertExists()
            onNodeWithText("推荐关注").assertExists()
            onNodeWithText("未读").assertExists()
            onNodeWithText("快捷入口").assertExists()
            settleImages()
            waitForIdle()
            image = onNodeWithTag(ThreadShellTestTags.Shell).captureToImage().toAwtImage()
        }
        return image to canvas
    }

    /** 书架's rail and its empty state: 620dp is the whole content, no dead plate below it. */
    private fun shootLibrary(): BufferedImage {
        lateinit var image: BufferedImage
        runDesktopComposeUiTest(width = 1440, height = 620) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    WorkspaceTestHost(
                        channelDependencies = WorkspaceChannelDependencies(),
                        initialDestination = ThreadDestination.Library,
                    )
                }
            }
            waitForIdle()
            onNodeWithText("稍后读").assertExists()
            image = onNodeWithTag(ThreadShellTestTags.Shell).captureToImage().toAwtImage()
        }
        return image
    }

    @Test
    fun chatUsesTheSharedPaneHeaderGrammar() = runDesktopComposeUiTest(width = 1000, height = 700) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadChatPage(dependencies = ThreadChatDependencies(connectors = emptyList()))
            }
        }
        waitForIdle()
        onNodeWithText("聊天").assertExists()
        onNodeWithText("没有可显示的频道").assertExists()
        onNodeWithText("当前来源没有可用的聊天连接器。").assertExists()
        onNodeWithContentDescription("刷新聊天频道").assertExists()
    }
}
