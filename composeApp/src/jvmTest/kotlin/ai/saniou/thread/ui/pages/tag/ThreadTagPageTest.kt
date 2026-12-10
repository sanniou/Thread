package ai.saniou.thread.ui.pages.tag

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.domain.model.forum.TopicNotificationLevel
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.feed.FeedPageData
import ai.saniou.thread.feature.feed.ThreadTagTarget
import ai.saniou.thread.feature.feed.FeedQuery
import ai.saniou.thread.feature.feed.FeedSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 标签页 drives the real tag read and the real per-tag notification write.
 *
 * The fake is the host port, not the page: both calls the page makes are the ones
 * `DomainFeedDependencies` sends (`/tag/{tag}/l/latest.json?page=n` and
 * `PUT /tag/{tag}/notifications.json`). Paging appends the next server page instead of
 * re-reading page one, and the bell writes the level the reader picked.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadTagPageTest {

    private class FakeTagFeeds : FeedDependencies {
        val requestedPages = mutableListOf<Int>()
        var savedLevel: TopicNotificationLevel? = null

        override suspend fun sources(): List<FeedSource> = emptyList()

        override suspend fun load(query: FeedQuery): Result<FeedPageData> =
            Result.success(FeedPageData(items = emptyList()))

        override suspend fun loadTagPage(
            sourceId: String,
            tag: String,
            page: Int,
        ): Result<FeedPageData> {
            requestedPages += page
            val items = when (page) {
                0 -> listOf(item("1", "第一篇"), item("2", "第二篇"))
                else -> listOf(item("3", "第三篇"))
            }
            return Result.success(FeedPageData(items = items, hasMore = page == 0))
        }

        override suspend fun tagNotificationLevel(
            sourceId: String,
            tag: String,
        ): Result<TopicNotificationLevel> = Result.success(TopicNotificationLevel.REGULAR)

        override suspend fun setTagNotificationLevel(
            sourceId: String,
            tag: String,
            level: TopicNotificationLevel,
        ): Result<Unit> {
            savedLevel = level
            return Result.success(Unit)
        }

        private fun item(id: String, title: String) = FeedItem(
            id = "discourse:$id",
            sourceId = "discourse",
            sourceName = "Discourse",
            channelId = "7",
            channelName = "综合",
            title = title,
            authorName = "alice",
            replyCount = 3,
            timeLabel = "2 分钟前",
        )
    }

    @Test
    fun tagPagePagesTheRealFeedAndWritesTheNotificationLevel() {
        val feeds = FakeTagFeeds()
        val opened = mutableListOf<String>()
        lateinit var image: java.awt.image.BufferedImage

        runDesktopComposeUiTest(width = 900, height = 720) {
            setContent {
                ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(ThreadTheme.colors.canvas)
                            .testTag("tag-page-root"),
                    ) {
                        ThreadTagPage(
                            target = ThreadTagTarget("discourse", "linux"),
                            dependencies = feeds,
                            onOpenTopic = { sourceId, item -> opened += "$sourceId:${item.id}" },
                            onClose = {},
                        )
                    }
                }
            }
            waitForIdle()

            onNodeWithText("#linux").assertExists()
            assertEquals(listOf(0), feeds.requestedPages)
            onNodeWithTag(ThreadTagTestTags.row("discourse:1")).assertExists()

            onNodeWithTag(ThreadTagTestTags.row("discourse:1")).performClick()
            assertEquals(listOf("discourse:discourse:1"), opened)

            onNodeWithTag(ThreadTagTestTags.LoadMore).performClick()
            waitForIdle()
            assertEquals(listOf(0, 1), feeds.requestedPages)
            onNodeWithTag(ThreadTagTestTags.row("discourse:3")).assertExists()

            onNodeWithTag(ThreadTagTestTags.Notification).performClick()
            waitForIdle()
            onNodeWithText("关注").performClick()
            waitForIdle()
            assertEquals(TopicNotificationLevel.WATCHING, feeds.savedLevel)

            image = onNodeWithTag("tag-page-root").captureToImage().toAwtImage()
        }

        val directory = File("build/reports/workspace")
        directory.mkdirs()
        ImageIO.write(image, "png", File(directory, "design-tag-page.png"))
        assertTrue(image.height > 200, "the tag page must carry real rows, not an empty frame")
    }
}
