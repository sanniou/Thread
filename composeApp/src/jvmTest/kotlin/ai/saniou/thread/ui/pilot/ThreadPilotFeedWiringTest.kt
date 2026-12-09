package ai.saniou.thread.ui.pilot

import ai.saniou.thread.feature.dialect.FeedFilterKind
import ai.saniou.thread.feature.feed.FeedSourceFailure
import ai.saniou.thread.ui.pages.feed.ThreadFeedTestTags
import ai.saniou.thread.ui.shell.ThreadDestination
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Wiring proof of the Feed destination: the destination's own read, the row's read write and
 * the source-level retry all reach the `FeedDependencies` doubles, and the reader is opened
 * with the row's real source/topic identity.
 */
@OptIn(ExperimentalTestApi::class)
class WorkspaceFeedWiringTest {

    @Test
    fun theFeedDestinationReadsTheAggregateFeedOnce() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = WorkspaceFeedDependencies()
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            assertTrue(feeds.loads.isEmpty(), "no feed read before the destination is opened")

            onNodeWithText(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            val call = feeds.loads.single()
            assertFalse(call.append, "the first read is a fresh page, not an append")
            assertEquals(null, call.query.sourceId, "the default scope is every source")
            assertEquals(FeedFilterKind.Latest, call.query.filter)
            // The row prints the payload's own channel, time and count.
            onNodeWithText("综合版 · 2 小时前 · 12 回复").assertExists()
            onNodeWithTag(ThreadFeedTestTags.Rows).assertExists()
        }

    @Test
    fun aSavedRowKeepsItsChannelMetaAndPrintsTheStar() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = WorkspaceFeedDependencies(
                page = { _, _ ->
                    Result.success(threadTestFeedPage(items = threadTestFeedRows()))
                },
            )
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            // The channel name leads the meta line, and the saved row alone carries the star.
            onAllNodesWithText("综合版 · 2 小时前 · 12 回复").onFirst().assertExists()
            onNodeWithContentDescription("已收藏").assertExists()
        }

    @Test
    fun openingARowMarksItReadAndOpensTheReaderWithItsSourceAndTopic() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = WorkspaceFeedDependencies()
            val threads = WorkspaceThreadDependencies()
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    threadDependencies = threads,
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.row("nmb:t1")).performClick()
            waitForIdle()

            // The read marker goes through the same per-row port the page uses.
            assertEquals(listOf("nmb:t1" to true), feeds.reads)
            val request = threads.requests.last()
            assertEquals("t1", request.topicId)
            assertEquals("nmb", request.sourceId)
            onNodeWithTag(ThreadFeedTestTags.Reader).assertExists()
            onNodeWithText("这是楼主的第一层正文，长度足够验证 68 字符的阅读行宽。").assertExists()
        }

    @Test
    fun aReadRowIsOpenedWithoutWritingTheReadMarkerAgain() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = WorkspaceFeedDependencies(
                page = { _, _ ->
                    Result.success(threadTestFeedPage(items = listOf(threadTestFeedItem(unread = false))))
                },
            )
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.row("nmb:t1")).performClick()
            waitForIdle()

            assertTrue(feeds.reads.isEmpty(), "an already-read row must not flip back to unread")
            onNodeWithTag(ThreadFeedTestTags.Reader).assertExists()
        }

    @Test
    fun aFailedSourceIsNamedAndItsRetryReReadsOnlyTheFailedSources() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = WorkspaceFeedDependencies(
                sources = listOf(threadTestFeedSource, threadTestFeedSecondSource),
                page = { _, append ->
                    if (append) {
                        Result.success(
                            threadTestFeedPage(items = listOf(threadTestFeedItem("t2", "重试后回来的主题"))),
                        )
                    } else {
                        Result.success(
                            threadTestFeedPage(
                                failures = listOf(
                                    FeedSourceFailure(
                                        sourceId = "tieba",
                                        sourceName = "贴吧",
                                        message = "网络连接已断开",
                                    ),
                                ),
                            ),
                        )
                    }
                },
            )
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            onNodeWithText("贴吧 读取失败").assertExists()
            onNodeWithText("网络连接已断开").assertExists()

            onNodeWithContentDescription("重试 贴吧").performClick()
            waitForIdle()

            assertEquals(2, feeds.loads.size)
            val retry = feeds.loads.last()
            assertTrue(retry.append, "a source retry merges a page into the visible list")
            assertEquals(setOf("tieba"), retry.query.sourceIds)
            onNodeWithText("贴吧 读取失败").assertDoesNotExist()
            onNodeWithText("重试后回来的主题").assertExists()
        }

    @Test
    fun aFilterChipAsksTheConnectorForThatFilter() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = WorkspaceFeedDependencies()
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            onNodeWithText("热门").performClick()
            waitForIdle()

            assertEquals(FeedFilterKind.Hot, feeds.loads.last().query.filter)
            assertFalse(feeds.loads.last().append)
        }

    @Test
    fun aSourceChipScopesTheReadToThatSource() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = WorkspaceFeedDependencies(
                sources = listOf(threadTestFeedSource, threadTestFeedSecondSource),
            )
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            onNodeWithText("贴吧").performClick()
            waitForIdle()

            assertEquals("tieba", feeds.loads.last().query.sourceId)
        }
}
