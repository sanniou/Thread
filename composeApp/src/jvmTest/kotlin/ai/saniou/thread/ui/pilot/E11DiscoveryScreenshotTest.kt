package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import ai.saniou.thread.ui.pages.search.SourceSearchConnector
import ai.saniou.thread.ui.pages.search.ThreadSearchDependencies
import ai.saniou.thread.ui.pages.search.ThreadSearchPage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * E11, panel group 2: 搜索结果 with real hits on all five tabs, and 版块目录 with a real banner.
 *
 * Search is driven through the page's own submit button against a connector that answers every
 * group, so the tab counts (全部 8 / 帖子 2 / 用户 2 / 板块 1 / 标签 2) are the sizes of what the
 * connector returned, not a projection. The 标签 tab is the fifth one and is photographed with
 * its own two rows.
 */
@OptIn(ExperimentalTestApi::class)
class E11DiscoveryScreenshotTest {

    @Test
    fun searchResultsWithAllFiveTabs() {
        lateinit var image: BufferedImage
        var gutter = 0
        runDesktopComposeUiTest(width = 1280, height = 900) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    gutter = ThreadTheme.colors.canvas.toArgb()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e11-search-root"),
                    ) {
                        ThreadSearchPage(
                            dependencies = ThreadSearchDependencies(
                                connectors = listOf(SourceSearchConnector("discourse", E11SearchConnector)),
                                sourceLabel = { "Discourse" },
                                searchHistory = E11SearchHistory,
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            onNode(hasSetTextAction()).performTextInput("邮件")
            onNodeWithContentDescription("搜索").performClick()
            waitForIdle()
            // All five tabs carry the answer's own group sizes: 2 topics + 1 reply + 2 users
            // + 1 channel + 2 tags. The board photographs 全部, which lists every group, so
            // the tag rows are visible while the 标签 count proves the fifth tab.
            onAllNodesWithText("标签 2").onFirst().assertExists()
            onAllNodesWithText("全部 8").onFirst().assertExists()
            onAllNodesWithText("帖子 2").onFirst().assertExists()
            onAllNodesWithText("用户 2").onFirst().assertExists()
            onAllNodesWithText("板块 1").onFirst().assertExists()
            onNodeWithText("#邮件").assertExists()
            onNodeWithText("#工具").assertExists()
            settleImages()
            waitForIdle()
            image = onNodeWithTag("e11-search-root").captureToImage().toAwtImage()
            // The tag tab really re-queries with the tag scope; asserted after the capture so
            // the board stays on 全部 where every group is visible at once.
            onNode(hasText("标签 2") and hasClickAction()).performClick()
            waitForIdle()
            onNodeWithText("#邮件").assertExists()
        }
        assertEquals(1280, image.width, "the search board must be captured at its real width")
        writeE11Board(stitchPanels(image, gutterColor = gutter), "design-search-results.png")
    }

    @Test
    fun channelDirectoryWithARealBanner() {
        lateinit var image: BufferedImage
        var gutter = 0
        runDesktopComposeUiTest(width = 1280, height = 900) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    gutter = ThreadTheme.colors.canvas.toArgb()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e11-directory-root"),
                    ) {
                        WorkspaceTestHost(
                            channelDependencies = WorkspaceChannelDependencies(
                                channels = listOf(
                                    threadTestChannel.copy(
                                        id = "c1",
                                        name = "技术交流",
                                        isFollowed = true,
                                        bannerUrl = E7ImageServer.url("banner.png"),
                                    ),
                                    threadTestChannel.copy(
                                        id = "c2",
                                        name = "摄影与旅行",
                                        groupName = "生活",
                                        isFollowed = true,
                                        logoUrl = E7ImageServer.url("cover-1.png"),
                                    ),
                                    threadTestChannel.copy(
                                        id = "c3",
                                        name = "数码硬件",
                                        groupName = "生活",
                                        isFollowed = false,
                                        logoUrl = E7ImageServer.url("cover-2.png"),
                                    ),
                                    threadTestChannel.copy(
                                        id = "c4",
                                        name = "开源项目",
                                        groupName = "技术",
                                        isFollowed = false,
                                        logoUrl = E7ImageServer.url("cover-3.png"),
                                    ),
                                ),
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithTag(ThreadChannelsTestTags.DirectoryAction).performClick()
            waitForIdle()
            onNodeWithTag(ThreadChannelsTestTags.Directory).assertExists()
            onNodeWithTag(ThreadChannelsTestTags.DirectoryBanner).assertExists()
            onAllNodesWithText("数码硬件").onFirst().assertExists()
            settleImages()
            waitForIdle()
            image = onNodeWithTag(ThreadChannelsTestTags.Directory).captureToImage().toAwtImage()
        }
        val board = stitchPanels(image, gutterColor = gutter)
        writeE11Board(board, "design-directory.png")
    }
}
