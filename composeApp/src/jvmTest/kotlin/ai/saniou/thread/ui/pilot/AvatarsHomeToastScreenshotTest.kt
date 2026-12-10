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
import ai.saniou.thread.ui.pages.home.ParityHistoryRepository
import ai.saniou.coreui.design.primitives.ThreadToastTestTags
import ai.saniou.thread.ui.shell.ThreadDestination
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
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
import androidx.compose.ui.test.onAllNodesWithText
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
        val (home, canvas) = shootHome()
        val directory = shootDirectory()
        val toast = shootToast()
        // Stitched on the theme canvas, never on a sampled transparent corner: the previous
        // board was raw ARGB and shipped a see-through band between the plates.
        val combined = stitchPanels(home, directory, toast, gutterColor = canvas)
        val directoryOut = File("build/reports/workspace")
        directoryOut.mkdirs()
        ImageIO.write(combined, "png", File(directoryOut, "design-avatars-home-toast.png"))
        assertTrue(combined.height > home.height, "three panels must be stitched")
        assertEquals(255, combined.getRGB(0, 0) ushr 24, "the stitched board must be opaque")
        combined.assertNoDefectBands("design-avatars-home-toast.png")
    }

    private fun shootHome(): Pair<BufferedImage, Int> {
        lateinit var image: BufferedImage
        var canvas = 0
        // 1280×1280, not 720: at 720 the capture cut the 继续阅读 tiles' captions, and at
        // 1080 it still cut the 快捷入口 tiles mid-label — the panel must be as tall as the
        // content it claims to photograph.
        runDesktopComposeUiTest(width = 1280, height = 1280) {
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
                        canvas = ThreadTheme.colors.canvas.toArgb()
                        ThreadHomePage(
                            dependencies = ThreadHomeDependencies(
                                historyRepository = ParityHistoryRepository(E7History),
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
            onNodeWithText("继续阅读").assertExists()
            onNodeWithText("未读").assertExists()
            onNodeWithText("快捷入口").assertExists()
            settleImages()
            waitForIdle()
            image = onNodeWithTag("e7-home-root").captureToImage().toAwtImage()
        }
        return image to canvas
    }

    /**
     * The 版块目录 modal sized to its whole content: the previous 640dp window clipped the
     * last channel row mid-height, so the panel ended in a half row at the stitch seam.
     * The dialog's own max height is `listRowHeight * 6` on the rail plus the banner, so
     * 900dp leaves room for every row it composes.
     */
    private fun shootDirectory(): BufferedImage {
        lateinit var image: BufferedImage
        runDesktopComposeUiTest(width = 1280, height = 900) {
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
            // The catalog is composed twice (pane + modal), so the last row is matched by
            // presence rather than uniqueness; the point is that it is fully on screen.
            onAllNodesWithText("数码硬件").onFirst().assertExists()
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
            // The toast is BottomStart inside the shell root, which puts it over the rail
            // column. Capturing the toast's own card keeps the rail readable beside it and
            // makes the panel about the toast, not about the overlap.
            image = onNodeWithTag(ThreadToastTestTags.Card).captureToImage().toAwtImage()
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

/**
 * 继续阅读 rows whose covers really exist: four stored `HistoryPost`s whose `Image` URLs point
 * at the loopback server, so the grid shows bytes instead of the blank `surfaceSunken`
 * placeholder the board read as "blank lavender tiles". A reply row is kept, because the grid
 * filters cover-less rows out and that filter is part of what the shot proves.
 */
internal val E7History: List<ai.saniou.thread.domain.model.history.HistoryItem> = listOf(
    e7HistoryPost("p1", "有封面的帖子", 1),
    e7HistoryPost("p2", "另一篇有封面的帖子", 2),
    e7HistoryPost("p3", "第三篇有封面的帖子", 3),
    e7HistoryPost("p4", "第四篇有封面的帖子", 4),
    ai.saniou.thread.domain.model.history.HistoryReply(
        replyId = "r1",
        sourceId = "discourse",
        topicId = "p1",
        topicTitle = "一条回复记录",
        postId = "1",
        floor = 2,
        excerpt = "回复内容",
        accessTime = Instant.fromEpochMilliseconds(1_700_000_000_000),
    ),
)

private fun e7HistoryPost(id: String, title: String, cover: Int) =
    ai.saniou.thread.domain.model.history.HistoryPost(
        post = e7Topic(id, title, "清风徐来", "").copy(
            images = listOf(
                ai.saniou.thread.domain.model.forum.Image(
                    originalUrl = E7ImageServer.url("cover-$cover.png"),
                    thumbnailUrl = E7ImageServer.url("cover-$cover.png"),
                ),
            ),
        ),
        accessTime = Instant.fromEpochMilliseconds(1_700_000_000_000),
    )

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
