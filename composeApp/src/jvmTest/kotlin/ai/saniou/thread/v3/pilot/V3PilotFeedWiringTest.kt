package ai.saniou.thread.v3.pilot

import ai.saniou.thread.v2.dialect.FeedFilterKindV2
import ai.saniou.thread.v2.feed.FeedSourceFailureV2
import ai.saniou.thread.v3.pages.feed.V3FeedTestTags
import androidx.compose.ui.test.ExperimentalTestApi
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
 * the source-level retry all reach the `FeedDependenciesV2` doubles, and the reader is opened
 * with the row's real source/topic identity.
 */
@OptIn(ExperimentalTestApi::class)
class V3PilotFeedWiringTest {

    @Test
    fun theFeedDestinationReadsTheAggregateFeedOnce() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = V3PilotFeedDependencies()
            setContent {
                V3PilotTestHost(
                    channelDependencies = V3PilotChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            assertTrue(feeds.loads.isEmpty(), "no feed read before the destination is opened")

            onNodeWithText("信息流").performClick()
            waitForIdle()

            val call = feeds.loads.single()
            assertFalse(call.append, "the first read is a fresh page, not an append")
            assertEquals(null, call.query.sourceId, "the default scope is every source")
            assertEquals(FeedFilterKindV2.Latest, call.query.filter)
            // The row prints the payload's own channel, time and count.
            onNodeWithText("综合版 · 2 小时前 · 12 回复").assertExists()
            onNodeWithTag(V3FeedTestTags.Rows).assertExists()
        }

    @Test
    fun openingARowMarksItReadAndOpensTheReaderWithItsSourceAndTopic() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = V3PilotFeedDependencies()
            val threads = V3PilotThreadDependencies()
            setContent {
                V3PilotTestHost(
                    channelDependencies = V3PilotChannelDependencies(),
                    threadDependencies = threads,
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText("信息流").performClick()
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.row("nmb:t1")).performClick()
            waitForIdle()

            // The read marker goes through the same per-row port the v2 page uses.
            assertEquals(listOf("nmb:t1" to true), feeds.reads)
            val request = threads.requests.last()
            assertEquals("t1", request.topicId)
            assertEquals("nmb", request.sourceId)
            onNodeWithTag(V3FeedTestTags.Reader).assertExists()
            onNodeWithText("这是楼主的第一层正文，长度足够验证 68 字符的阅读行宽。").assertExists()
        }

    @Test
    fun aReadRowIsOpenedWithoutWritingTheReadMarkerAgain() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = V3PilotFeedDependencies(
                page = { _, _ ->
                    Result.success(v3TestFeedPage(items = listOf(v3TestFeedItem(unread = false))))
                },
            )
            setContent {
                V3PilotTestHost(
                    channelDependencies = V3PilotChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText("信息流").performClick()
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.row("nmb:t1")).performClick()
            waitForIdle()

            assertTrue(feeds.reads.isEmpty(), "an already-read row must not flip back to unread")
            onNodeWithTag(V3FeedTestTags.Reader).assertExists()
        }

    @Test
    fun aFailedSourceIsNamedAndItsRetryReReadsOnlyTheFailedSources() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = V3PilotFeedDependencies(
                sources = listOf(v3TestFeedSource, v3TestFeedSecondSource),
                page = { _, append ->
                    if (append) {
                        Result.success(
                            v3TestFeedPage(items = listOf(v3TestFeedItem("t2", "重试后回来的主题"))),
                        )
                    } else {
                        Result.success(
                            v3TestFeedPage(
                                failures = listOf(
                                    FeedSourceFailureV2(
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
                V3PilotTestHost(
                    channelDependencies = V3PilotChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText("信息流").performClick()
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
            val feeds = V3PilotFeedDependencies()
            setContent {
                V3PilotTestHost(
                    channelDependencies = V3PilotChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText("信息流").performClick()
            waitForIdle()

            onNodeWithText("热门").performClick()
            waitForIdle()

            assertEquals(FeedFilterKindV2.Hot, feeds.loads.last().query.filter)
            assertFalse(feeds.loads.last().append)
        }

    @Test
    fun aSourceChipScopesTheReadToThatSource() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = V3PilotFeedDependencies(
                sources = listOf(v3TestFeedSource, v3TestFeedSecondSource),
            )
            setContent {
                V3PilotTestHost(
                    channelDependencies = V3PilotChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText("信息流").performClick()
            waitForIdle()

            onNodeWithText("贴吧").performClick()
            waitForIdle()

            assertEquals("tieba", feeds.loads.last().query.sourceId)
        }
}
