package ai.saniou.thread.v3.pilot

import ai.saniou.thread.v3.pages.feed.V3FeedTestTags
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Smoke coverage of the Feed destination's states: loading, empty, error, partial failure and
 * a failed load-more, plus the narrow drill-down and the J/K/Enter/Esc cursor.
 */
@OptIn(ExperimentalTestApi::class)
class V3PilotFeedSmokeTest {

    @Test
    fun theFirstReadShowsSkeletonRowsAtTheRealRowHeight() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val gate = CompletableDeferred<Unit>()
            val feeds = V3PilotFeedDependencies().apply { loadGate = gate }
            setContent {
                V3PilotTestHost(
                    channelDependencies = V3PilotChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText("信息流").performClick()
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.Skeleton).assertExists()
            onNodeWithText("加载更多").assertDoesNotExist()

            gate.complete(Unit)
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.Skeleton).assertDoesNotExist()
            onNodeWithTag(V3FeedTestTags.Rows).assertExists()
        }

    @Test
    fun anEmptyPageSaysWhyAndRefreshReReadsTheFirstPage() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = V3PilotFeedDependencies(
                page = { _, _ -> Result.success(v3TestFeedPage(items = emptyList())) },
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

            onNodeWithText("信息流是空的").assertExists()
            onNodeWithText("刷新").performClick()
            waitForIdle()

            assertEquals(2, feeds.loads.size)
        }

    @Test
    fun aFailedFirstPageOffersRetryAndThenPaintsTheRows() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = V3PilotFeedDependencies(
                page = { _, _ -> Result.failure(IllegalStateException("信息流接口超时")) },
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

            onNodeWithText("信息流读取失败").assertExists()
            onNodeWithText("信息流接口超时").assertExists()

            feeds.page = { _, _ -> Result.success(v3TestFeedPage()) }
            onNodeWithText("重试").performClick()
            waitForIdle()

            assertEquals(2, feeds.loads.size)
            onNodeWithText("信息流里的真实主题").assertExists()
        }

    @Test
    fun aPartialReadFailureKeepsTheHealthyRowsAndShowsItsOwnRetry() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = V3PilotFeedDependencies(
                sources = listOf(v3TestFeedSource, v3TestFeedSecondSource),
                page = { _, _ ->
                    Result.success(
                        v3TestFeedPage(
                            failures = listOf(
                                ai.saniou.thread.v2.feed.FeedSourceFailureV2(
                                    sourceId = "tieba",
                                    sourceName = "贴吧",
                                    message = "来源请求被浏览器拦截",
                                ),
                            ),
                        ),
                    )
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

            onNodeWithTag(V3FeedTestTags.SourceFailures).assertExists()
            onNodeWithText("贴吧 读取失败").assertExists()
            onNodeWithText("来源请求被浏览器拦截").assertExists()
            // The healthy source's rows stay usable underneath the banner.
            onNodeWithText("信息流里的真实主题").assertExists()
            onNodeWithContentDescription("重试 贴吧").assertExists()
        }

    @Test
    fun aFailedLoadMoreOffersRetryForTheSamePage() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            var appendAttempts = 0
            val feeds = V3PilotFeedDependencies(
                page = { _, append ->
                    if (!append) {
                        Result.success(v3TestFeedPage(hasMore = true))
                    } else {
                        appendAttempts += 1
                        if (appendAttempts == 1) {
                            Result.failure(IllegalStateException("分页请求超时"))
                        } else {
                            Result.success(
                                v3TestFeedPage(items = listOf(v3TestFeedItem("t9", "第二页主题"))),
                            )
                        }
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

            onNodeWithText("加载更多").performClick()
            waitForIdle()

            onNodeWithText("分页请求超时").assertExists()
            onNodeWithTag(V3FeedTestTags.Footer).assertExists()

            onNodeWithText("重试").performClick()
            waitForIdle()

            assertEquals(3, feeds.loads.size)
            assertTrue(feeds.loads.last().append)
            onNodeWithText("第二页主题").assertExists()
            onNodeWithText("已经到底了").assertExists()
        }

    @Test
    fun aNarrowWindowDrillsIntotheReaderAndEscComesBack() =
        runDesktopComposeUiTest(width = 600, height = 800) {
            val threads = V3PilotThreadDependencies()
            setContent {
                V3PilotTestHost(
                    channelDependencies = V3PilotChannelDependencies(),
                    threadDependencies = threads,
                )
            }
            waitForIdle()
            // At <720 the rail is a bottom bar: the glyph is the button, the label is text.
            onNodeWithContentDescription("信息流").performClick()
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.List).assertExists()
            onNodeWithTag(V3FeedTestTags.Reader).assertDoesNotExist()

            onNodeWithTag(V3FeedTestTags.row("nmb:t1")).performClick()
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.Reader).assertExists()
            onNodeWithTag(V3FeedTestTags.List).assertDoesNotExist()
            assertEquals("t1", threads.requests.last().topicId)

            onNodeWithContentDescription("返回信息流").performClick()
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.List).assertExists()
            onNodeWithTag(V3FeedTestTags.Reader).assertDoesNotExist()
        }

    @Test
    fun jkMoveTheListCursorAndEnterOpensTheFocusedRow() =
        runDesktopComposeUiTest(width = 600, height = 800) {
            val threads = V3PilotThreadDependencies()
            val feeds = V3PilotFeedDependencies(
                page = { _, _ ->
                    Result.success(
                        v3TestFeedPage(
                            items = listOf(
                                v3TestFeedItem("t1", "第一条"),
                                v3TestFeedItem("t2", "第二条"),
                            ),
                        ),
                    )
                },
            )
            setContent {
                V3PilotTestHost(
                    channelDependencies = V3PilotChannelDependencies(),
                    threadDependencies = threads,
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithContentDescription("信息流").performClick()
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.Page).requestFocus()
            onNodeWithTag(V3FeedTestTags.Page).performKeyInput {
                pressKey(Key.J)
                pressKey(Key.J)
                pressKey(Key.Enter)
            }
            waitForIdle()

            assertEquals("t2", threads.requests.last().topicId)
            onNodeWithTag(V3FeedTestTags.Reader).assertExists()

            onNodeWithTag(V3FeedTestTags.Page).requestFocus()
            onNodeWithTag(V3FeedTestTags.Page).performKeyInput { pressKey(Key.Escape) }
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.List).assertExists()
        }

    @Test
    fun theWideLayoutKeepsTheListBesideTheReader() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            setContent {
                V3PilotTestHost(channelDependencies = V3PilotChannelDependencies())
            }
            waitForIdle()
            onNodeWithText("信息流").performClick()
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.List).assertExists()
            onNodeWithTag(V3FeedTestTags.Reader).assertExists()
            onNodeWithText("没有打开的主题").assertExists()

            onNodeWithTag(V3FeedTestTags.row("nmb:t1")).performClick()
            waitForIdle()

            onNodeWithTag(V3FeedTestTags.List).assertExists()
            onNodeWithTag(V3FeedTestTags.Reader).assertExists()
        }
}
