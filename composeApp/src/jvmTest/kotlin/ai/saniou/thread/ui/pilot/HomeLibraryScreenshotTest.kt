package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.ui.pages.chat.ThreadChatDependencies
import ai.saniou.thread.ui.pages.chat.ThreadChatPage
import ai.saniou.thread.ui.pages.home.ParityHistoryRepository
import ai.saniou.thread.ui.pages.home.ParitySourceRepository
import ai.saniou.thread.ui.pages.home.historyRows
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.shell.ThreadShellTestTags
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
        val home = shootHome()
        val library = shootLibrary()
        val combined = BufferedImage(
            maxOf(home.width, library.width),
            home.height + library.height,
            BufferedImage.TYPE_INT_ARGB,
        )
        val graphics = combined.createGraphics()
        try {
            graphics.drawImage(home, 0, 0, null)
            graphics.drawImage(library, 0, home.height, null)
        } finally {
            graphics.dispose()
        }
        val directory = File("build/reports/workspace")
        directory.mkdirs()
        ImageIO.write(combined, "png", File(directory, "design-home-library.png"))
    }

    private fun shootHome(): BufferedImage {
        lateinit var image: BufferedImage
        runDesktopComposeUiTest(width = 1440, height = 900) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    WorkspaceTestHost(
                        channelDependencies = WorkspaceChannelDependencies(),
                        historyRepository = ParityHistoryRepository(historyRows()),
                        sourceRepository = ParitySourceRepository(followable = true),
                        initialDestination = ThreadDestination.Home,
                    )
                }
            }
            waitForIdle()
            onNodeWithText("继续阅读").assertExists()
            onNodeWithText("推荐话题").assertExists()
            onNodeWithText("推荐关注").assertExists()
            image = onNodeWithTag(ThreadShellTestTags.Shell).captureToImage().toAwtImage()
        }
        return image
    }

    private fun shootLibrary(): BufferedImage {
        lateinit var image: BufferedImage
        runDesktopComposeUiTest(width = 1440, height = 900) {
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
