package ai.saniou.thread.ui.pilot

import ai.saniou.thread.ui.pages.feed.ThreadFeedTestTags
import ai.saniou.thread.ui.shell.ThreadDestination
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
class WorkspaceFeedSmokeTest {

    @Test
    fun theFirstReadShowsSkeletonRowsAtTheRealRowHeight() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val gate = CompletableDeferred<Unit>()
            val feeds = WorkspaceFeedDependencies().apply { loadGate = gate }
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.Skeleton).assertExists()
            onNodeWithText("加载更多").assertDoesNotExist()

            gate.complete(Unit)
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.Skeleton).assertDoesNotExist()
            onNodeWithTag(ThreadFeedTestTags.Rows).assertExists()
        }

    @Test
    fun anEmptyPageSaysWhyAndRefreshReReadsTheFirstPage() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = WorkspaceFeedDependencies(
                page = { _, _ -> Result.success(threadTestFeedPage(items = emptyList())) },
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

            onNodeWithText("信息流是空的").assertExists()
            onNodeWithText("刷新").performClick()
            waitForIdle()

            assertEquals(2, feeds.loads.size)
        }

    @Test
    fun aFailedFirstPageOffersRetryAndThenPaintsTheRows() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = WorkspaceFeedDependencies(
                page = { _, _ -> Result.failure(IllegalStateException("信息流接口超时")) },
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

            onNodeWithText("信息流读取失败").assertExists()
            onNodeWithText("信息流接口超时").assertExists()

            feeds.page = { _, _ -> Result.success(threadTestFeedPage()) }
            onNodeWithText("重试").performClick()
            waitForIdle()

            assertEquals(2, feeds.loads.size)
            onNodeWithText("信息流里的真实主题").assertExists()
        }

    @Test
    fun aPartialReadFailureKeepsTheHealthyRowsAndShowsItsOwnRetry() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            val feeds = WorkspaceFeedDependencies(
                sources = listOf(threadTestFeedSource, threadTestFeedSecondSource),
                page = { _, _ ->
                    Result.success(
                        threadTestFeedPage(
                            failures = listOf(
                                ai.saniou.thread.feature.feed.FeedSourceFailure(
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
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithText(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.SourceFailures).assertExists()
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
            val feeds = WorkspaceFeedDependencies(
                page = { _, append ->
                    if (!append) {
                        Result.success(threadTestFeedPage(hasMore = true))
                    } else {
                        appendAttempts += 1
                        if (appendAttempts == 1) {
                            Result.failure(IllegalStateException("分页请求超时"))
                        } else {
                            Result.success(
                                threadTestFeedPage(items = listOf(threadTestFeedItem("t9", "第二页主题"))),
                            )
                        }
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

            onNodeWithText("加载更多").performClick()
            waitForIdle()

            onNodeWithText("分页请求超时").assertExists()
            onNodeWithTag(ThreadFeedTestTags.Footer).assertExists()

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
            val threads = WorkspaceThreadDependencies()
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    threadDependencies = threads,
                )
            }
            waitForIdle()
            // At <720 the rail is a bottom bar: the glyph is the button, the label is text.
            onNodeWithContentDescription(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.List).assertExists()
            onNodeWithTag(ThreadFeedTestTags.Reader).assertDoesNotExist()

            onNodeWithTag(ThreadFeedTestTags.row("nmb:t1")).performClick()
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.Reader).assertExists()
            onNodeWithTag(ThreadFeedTestTags.List).assertDoesNotExist()
            assertEquals("t1", threads.requests.last().topicId)

            onNodeWithContentDescription("返回信息流").performClick()
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.List).assertExists()
            onNodeWithTag(ThreadFeedTestTags.Reader).assertDoesNotExist()
        }

    @Test
    fun jkMoveTheListCursorAndEnterOpensTheFocusedRow() =
        runDesktopComposeUiTest(width = 600, height = 800) {
            val threads = WorkspaceThreadDependencies()
            val feeds = WorkspaceFeedDependencies(
                page = { _, _ ->
                    Result.success(
                        threadTestFeedPage(
                            items = listOf(
                                threadTestFeedItem("t1", "第一条"),
                                threadTestFeedItem("t2", "第二条"),
                            ),
                        ),
                    )
                },
            )
            setContent {
                WorkspaceTestHost(
                    channelDependencies = WorkspaceChannelDependencies(),
                    threadDependencies = threads,
                    feedDependencies = feeds,
                )
            }
            waitForIdle()
            onNodeWithContentDescription(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.Page).requestFocus()
            onNodeWithTag(ThreadFeedTestTags.Page).performKeyInput {
                pressKey(Key.J)
                pressKey(Key.J)
                pressKey(Key.Enter)
            }
            waitForIdle()

            assertEquals("t2", threads.requests.last().topicId)
            onNodeWithTag(ThreadFeedTestTags.Reader).assertExists()

            onNodeWithTag(ThreadFeedTestTags.Page).requestFocus()
            onNodeWithTag(ThreadFeedTestTags.Page).performKeyInput { pressKey(Key.Escape) }
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.List).assertExists()
        }

    @Test
    fun theWideLayoutKeepsTheListBesideTheReader() =
        runDesktopComposeUiTest(width = 1440, height = 900) {
            setContent {
                WorkspaceTestHost(channelDependencies = WorkspaceChannelDependencies())
            }
            waitForIdle()
            onNodeWithText(ThreadDestination.Feed.label).performClick()
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.List).assertExists()
            onNodeWithTag(ThreadFeedTestTags.Reader).assertExists()
            onNodeWithText("没有打开的主题").assertExists()

            onNodeWithTag(ThreadFeedTestTags.row("nmb:t1")).performClick()
            waitForIdle()

            onNodeWithTag(ThreadFeedTestTags.List).assertExists()
            onNodeWithTag(ThreadFeedTestTags.Reader).assertExists()
        }
}
