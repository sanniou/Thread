package ai.saniou.thread.ui.pilot

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import ai.saniou.thread.ui.pages.home.HomeHeroTestTags
import ai.saniou.thread.ui.pages.home.ThreadHomeDependencies
import ai.saniou.thread.ui.pages.home.ThreadHomePage
import ai.saniou.thread.ui.pages.home.historyRows
import ai.saniou.thread.ui.pages.home.ParityHistoryRepository
import ai.saniou.thread.ui.shell.ThreadDestination
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import ai.saniou.thread.ui.pages.compose.ThreadComposeTestTags
import ai.saniou.thread.ui.shell.ThreadShellTestTags
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The E7 screenshot `design-avatars-home-toast.png`: three panels from one slice.
 *
 * 1. Home hero with its three dots and the real 换一批, and recommended rows whose avatars
 *    carry the authors' real portrait URLs (the initials disc shows underneath until the
 *    bytes arrive).
 * 2. 版块目录 with 我的关注 / 推荐 rows and the artwork banner.
 * 3. The workspace 发布成功 toast carrying 「查看帖子 →」.
 */
@OptIn(ExperimentalTestApi::class)
class AvatarsHomeToastScreenshotTest {

    @Test
    fun avatarsHomeAndToast() {
        val home = shootHome()
        val directory = shootDirectory()
        val toast = shootToast()
        val combined = stitchPanels(home, directory, toast)
        val directoryOut = File("build/reports/workspace")
        directoryOut.mkdirs()
        ImageIO.write(combined, "png", File(directoryOut, "design-avatars-home-toast.png"))
        assertTrue(combined.height > home.height, "three panels must be stitched")
        assertEquals(255, combined.getRGB(0, 0) ushr 24, "the stitched board must be opaque")
    }

    /**
     * The real loader is asynchronous, and a screenshot has to show the picture it loaded
     * rather than the initials it draws meanwhile. `waitForIdle` only drains the composition,
     * so this waits for the request to land.
     */
    private fun settleImages() {
        Thread.sleep(1500)
    }

    private fun shootHome(): BufferedImage {
        lateinit var image: BufferedImage
        runDesktopComposeUiTest(width = 1280, height = 720) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    // Painted with the theme canvas, not left transparent: the Home page
                    // does not fill its own root, and an unpainted root captures as white
                    // gaps between sections instead of the page's own background.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("e7-home-root"),
                    ) {
                        ThreadHomePage(
                            dependencies = ThreadHomeDependencies(
                                historyRepository = ParityHistoryRepository(historyRows()),
                                inboxRepository = WorkspaceInboxRepository(),
                                sourceRepository = E7AvatarSourceRepository,
                                onOpenDestination = {},
                            ),
                        )
                    }
                }
            }
            waitForIdle()
            onNodeWithTag(HomeHeroTestTags.Dots).assertExists()
            onNodeWithTag(HomeHeroTestTags.dot(0)).performClick()
            waitForIdle()
            settleImages()
            waitForIdle()
            image = onNodeWithTag("e7-home-root").captureToImage().toAwtImage()
        }
        return image
    }

    private fun shootDirectory(): BufferedImage {
        lateinit var image: BufferedImage
        runDesktopComposeUiTest(width = 1280, height = 640) {
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(
                        channels = listOf(
                            threadTestChannel.copy(id = "c1", name = "技术交流", isFollowed = true),
                            threadTestChannel.copy(
                                id = "c2",
                                name = "摄影与旅行",
                                groupName = "生活",
                                bannerUrl = E7ImageServer.url("banner.png"),
                                isFollowed = true,
                            ),
                            threadTestChannel.copy(id = "c3", name = "数码硬件", groupName = "生活", isFollowed = false),
                        ),
                    ),
                )
            }
            waitForIdle()
            onNodeWithTag(ThreadChannelsTestTags.DirectoryAction).performClick()
            waitForIdle()
            onNodeWithTag(ThreadChannelsTestTags.DirectoryScope).assertExists()
            settleImages()
            waitForIdle()
            image = onNodeWithTag(ThreadChannelsTestTags.Directory).captureToImage().toAwtImage()
        }
        return image
    }

    private fun shootToast(): BufferedImage {
        lateinit var image: BufferedImage
        runDesktopComposeUiTest(width = 1280, height = 420) {
            val composing = threadTestSource.copy(
                capabilities = threadTestSource.capabilities.copy(supportsTopicCreation = true),
            )
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(
                        source = composing,
                        supportsComposing = true,
                    ),
                    initialDestination = ThreadDestination.Channels,
                )
            }
            waitForIdle()
            onNodeWithText("综合版").performClick()
            waitForIdle()
            onAllNodesWithTag(ThreadChannelsTestTags.ComposeAction).onFirst().performClick()
            waitForIdle()
            // Publish for real so the panel shows the workspace toast and its real action,
            // not a painted success: the port answers with the server's own id.
            onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(ThreadComposeTestTags.Title)))
                .performTextInput("发帖成功后的提示")
            onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(ThreadComposeTestTags.Body)))
                .performTextInput("这是真实发布的正文，成功后工作区会弹出提示。")
            onNodeWithTag(ThreadComposeTestTags.Publish).performClick()
            waitForIdle()
            onNodeWithText("发布成功").assertExists()
            onNodeWithText("查看帖子 →").assertExists()
            image = onNodeWithTag(ThreadShellTestTags.Shell).captureToImage().toAwtImage()
        }
        return image
    }
}

/**
 * A loopback HTTP server stands in for the source's CDN: a screenshot has to show real
 * picture bytes travelling through the same Sketch loader production uses, and a test must
 * not reach the internet. The URLs are still the source's own field (`Author.avatar`).
 */
internal object E7ImageServer {
    private val server = com.sun.net.httpserver.HttpServer.create(
        java.net.InetSocketAddress("127.0.0.1", 0),
        0,
    ).apply {
        createContext("/e7") { exchange ->
            val name = exchange.requestURI.path.removePrefix("/e7/")
            val file = File("src/jvmTest/resources/e7", name)
            if (!file.isFile) {
                exchange.sendResponseHeaders(404, -1)
            } else {
                val bytes = file.readBytes()
                exchange.responseHeaders.add("Content-Type", "image/png")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            exchange.close()
        }
        start()
    }

    fun url(name: String): String = "http://127.0.0.1:${server.address.port}/e7/$name"
}

/** Recommended topics whose authors really carry portrait URLs. */
private object E7AvatarSourceRepository : SourceRepository {
    private val topics = listOf(
        e7Topic("t1", "Pi Coding Agent 的邮件工具推荐", "清风徐来", E7ImageServer.url("avatar-1.png")),
        e7Topic("t2", "Linux 体验分享", "jichang.yu", E7ImageServer.url("avatar-2.png")),
        e7Topic("t3", "摄影与旅行", "猫的天空", E7ImageServer.url("avatar-3.png")),
    )

    override suspend fun getAggregatedFeed(page: Int, sourceIds: Set<String>?) =
        Result.success(AggregatedFeedPage(topics = topics, hasMore = false))

    override fun getAvailableSources(): List<Source> = emptyList()
    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(emptyList())
    override fun getSource(sourceId: String): Source? = null
}

private fun e7Topic(id: String, title: String, author: String, avatar: String) = Topic(
    id = id,
    channelId = "c1",
    channelName = "技术交流",
    title = title,
    content = "正文",
    summary = null,
    author = Author(id = "a-$id", name = author, avatar = avatar),
    createdAt = Instant.fromEpochMilliseconds(1_700_000_000_000),
    commentCount = 12,
    sourceId = "discourse",
    sourceName = "Discourse",
    sourceUrl = "https://example.com/t/$id",
)
