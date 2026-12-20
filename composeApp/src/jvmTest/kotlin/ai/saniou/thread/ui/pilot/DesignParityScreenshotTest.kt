package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.primitives.LocalThreadRemoteImageLoad
import ai.saniou.coreui.design.primitives.ThreadImagePhase
import ai.saniou.coreui.design.primitives.ThreadRemoteImageLoad
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.ui.pages.channels.PostImages
import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import ai.saniou.thread.ui.pages.channels.ThreadImageItem
import ai.saniou.thread.ui.pages.channels.ThreadImageViewerHost
import ai.saniou.thread.ui.pages.channels.ThreadImageViewerState
import ai.saniou.thread.feature.thread.PostMedia
import ai.saniou.thread.feature.channels.ChannelItem
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/** One screenshot per destination, for design review against the reference boards. */
@OptIn(ExperimentalTestApi::class)
class DesignParityScreenshotTest {

    @Test
    fun home() = shoot(ThreadDestination.Home, "design-home.png")

    @Test
    fun library() = shoot(ThreadDestination.Library, "design-library.png")

    @Test
    fun inbox() = shoot(ThreadDestination.Inbox, "design-inbox.png")

    @Test
    fun chat() = shoot(ThreadDestination.Chat, "design-chat.png")

    @Test
    fun channelsThreePane() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val channels = listOf(
            threadTestChannel,
            ChannelItem(
                id = "c2",
                name = "Linux 体验分享",
                groupId = "g1",
                groupName = "综合",
                description = "Arch / CachyOS",
                topicCount = 1300,
                postCount = 2400,
                emoji = "🐧",
            ),
            ChannelItem(
                id = "c3",
                name = "摄影与旅行",
                groupId = "g1",
                groupName = "综合",
                description = "用镜头记录生活",
                topicCount = 900,
                postCount = 1800,
                emoji = "📷",
            ),
            ChannelItem(
                id = "c4",
                name = "数码硬件",
                groupId = "g1",
                groupName = "综合",
                description = "显卡 / 电脑 / 外设",
                topicCount = 1200,
                postCount = 3100,
                emoji = "🖥",
            ),
            ChannelItem(
                id = "c5",
                name = "技术与交流",
                groupId = "g1",
                groupName = "综合",
                description = "开发 · 运维 · 架构",
                topicCount = 800,
                postCount = 1600,
                emoji = "⌨",
            ),
        )
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(channels = channels),
            )
        }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithText("真实主题标题").performClick()
        waitForIdle()
        writePng(
            onNodeWithTag(ThreadShellTestTags.Shell).captureToImage(),
            "design-channels-three-pane.png",
        )
    }

    @Test
    fun readerParity() = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(),
                threadDependencies = WorkspaceThreadDependencies(),
            )
        }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithText("真实主题标题").performClick()
        waitForIdle()
        onNodeWithTag(ThreadChannelsTestTags.Reader).assertExists()
        writePng(
            onNodeWithTag(ThreadChannelsTestTags.Reader).captureToImage(),
            "design-reader-parity.png",
        )
    }

    @Test
    fun settings() = shoot(ThreadDestination.Settings, "design-settings.png")

    // Below 720dp the settings rail becomes a horizontal tab strip; 700px is the narrow
    // desktop case that used to squeeze the 232dp rail into the panel.
    @Test
    fun settingsCompact() = runDesktopComposeUiTest(width = 700, height = 700) {
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(),
                initialDestination = ThreadDestination.Settings,
            )
        }
        waitForIdle()
        onNodeWithText("外观设置").assertExists()
        onNodeWithText("通用").performClick()
        waitForIdle()
        onNodeWithText("密度与界面行为").assertExists()
        val window = onNodeWithTag(ThreadShellTestTags.Window).getBoundsInRoot()
        assertTrue(window.right.value <= 700.5f, "compact settings clips the window's right edge")
        writePng(
            onNodeWithTag(ThreadShellTestTags.Shell).captureToImage(),
            "design-settings-700.png",
        )
    }

    @Test
    fun settingsGraphite() = shoot(ThreadDestination.Settings, "design-settings-graphite.png", ThreadThemeMode.Graphite)

    @Test
    fun imageGrid() = runDesktopComposeUiTest(width = 720, height = 760) {
        val media = (1..6).map { index ->
            PostMedia(
                id = "m$index",
                url = "https://example.com/image-$index.jpg",
                width = 1600,
                height = 900,
                description = "示例图片 $index",
            )
        }
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ThreadTheme.colors.surface)
                        .padding(24.dp)
                        .testTag("image-grid"),
                ) {
                    PostImages(media)
                }
            }
        }
        waitForIdle()
        writePng(onNodeWithTag("image-grid").captureToImage(), "design-image-grid.png")
    }

    @Test
    fun imageGridTenImages() = runDesktopComposeUiTest(width = 720, height = 760) {
        val media = (1..10).map { index ->
            PostMedia(
                id = "m$index",
                url = "https://example.com/image-$index.jpg",
                width = 1600,
                height = 900,
                description = "示例图片 $index",
            )
        }
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper) {
                // The loader is pinned to its real loading phase so the shot does not depend
                // on the network: nine skeleton tiles and the +1 badge on the ninth cell.
                CompositionLocalProvider(
                    LocalThreadRemoteImageLoad provides { url ->
                        ThreadRemoteImageLoad(ThreadImagePhase.Loading) { }
                    },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.surface)
                            .padding(24.dp)
                            .testTag("image-grid-10"),
                    ) {
                        PostImages(media)
                    }
                }
            }
        }
        waitForIdle()
        onNodeWithText("+1").assertExists()
        writePng(onNodeWithTag("image-grid-10").captureToImage(), "design-image-grid-10.png")
    }

    @Test
    fun imageViewer() = runDesktopComposeUiTest(width = 1200, height = 800) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper) {
                val state = androidx.compose.runtime.remember {
                    ThreadImageViewerState().apply {
                        open(
                            items = (1..3).map {
                                ThreadImageItem(
                                    url = "https://example.com/view-$it.jpg",
                                    description = "示例大图 $it",
                                )
                            },
                            index = 0,
                        )
                    }
                }
                ThreadImageViewerHost(state)
            }
        }
        waitForIdle()
        writePng(onRoot().captureToImage(), "design-image-viewer.png")
    }

    @Test
    fun threadLoadError() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val threads = WorkspaceThreadDependencies(
            page = { Result.failure(IllegalStateException("楼层接口超时")) },
        )
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(),
                threadDependencies = threads,
            )
        }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithText("真实主题标题").performClick()
        waitForIdle()
        onNodeWithText("楼层读取失败").assertExists()
        writePng(
            onNodeWithTag(ThreadShellTestTags.Shell).captureToImage(),
            "design-thread-error.png",
        )
    }

    private fun shoot(
        destination: ThreadDestination,
        fileName: String,
        mode: ThreadThemeMode = ThreadThemeMode.Paper,
    ) = runDesktopComposeUiTest(width = 1440, height = 900) {
        setContent {
            WorkspaceTestHost(
                channelDependencies = WorkspaceChannelDependencies(),
                initialDestination = destination,
                mode = mode,
            )
        }
        waitForIdle()
        val image = onNodeWithTag(ThreadShellTestTags.Shell).captureToImage()
        writePng(image, fileName)
    }

    private fun writePng(image: ImageBitmap, name: String) {
        val pixels = image.toPixelMap()
        val colors = HashSet<Int>()
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) colors += pixels[x, y].toArgb()
        }
        assertTrue(colors.size > 1, "$name is a flat fill")
        val directory = File("build/reports/workspace")
        directory.mkdirs()
        ImageIO.write(image.toAwtImage(), "png", File(directory, name))
    }
}
