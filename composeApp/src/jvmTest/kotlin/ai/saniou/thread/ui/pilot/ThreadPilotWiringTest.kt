package ai.saniou.thread.ui.pilot

import ai.saniou.thread.ui.pages.channels.ThreadChannelsTestTags
import ai.saniou.thread.feature.channels.ChannelTopicPage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Wiring proof: the pilot's selections reach the real ports, and the reader's actions go
 * through the same calls the pages make. Assertions are on the dependency doubles, so
 * a passing test means the loader was really invoked — not that a row was painted.
 */
@OptIn(ExperimentalTestApi::class)
class WorkspaceWiringTest {

    @Test
    fun selectingAChannelLoadsItsTopicsAndSelectingATopicLoadsItsFloors() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val channels = WorkspaceChannelDependencies()
        val threads = WorkspaceThreadDependencies()
        setContent { WorkspaceTestHost(channelDependencies = channels, threadDependencies = threads) }
        waitForIdle()

        assertTrue(channels.topicRequests.isEmpty(), "no channel is selected yet")
        assertTrue(threads.requests.isEmpty(), "no topic is selected yet")

        onNodeWithText("综合版").performClick()
        waitForIdle()

        assertEquals("nmb" to "c1", channels.topicRequests.last().let { it.first to it.second })
        assertEquals(null, channels.topicRequests.last().third)
        assertTrue(threads.requests.isEmpty(), "a channel read must not open a topic")

        onNodeWithText("真实主题标题").performClick()
        waitForIdle()

        assertEquals("t1", threads.requests.last().topicId)
        assertEquals("nmb", threads.requests.last().sourceId)
        onNodeWithTag(ThreadChannelsTestTags.Reader).assertExists()
        onNodeWithText("这是楼主的第一层正文，长度足够验证 68 字符的阅读行宽。").assertExists()
        // The folded poll/quote above the reply push floor #2 below the initial viewport.
        onNodeWithTag(ThreadChannelsTestTags.ReaderFloors).performScrollToIndex(2)
        waitForIdle()
        onNodeWithText("#2").assertExists()
    }

    @Test
    fun theComposerDockPostsThroughTheThreadPort() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val channels = WorkspaceChannelDependencies()
        val threads = WorkspaceThreadDependencies()
        setContent { WorkspaceTestHost(channelDependencies = channels, threadDependencies = threads) }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithText("真实主题标题").performClick()
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.ComposerDock).assertExists()
        onNodeWithContentDescription("回复内容").performTextInput("这是一条真实回复")
        onNodeWithContentDescription("发送").performClick()
        waitForIdle()

        val reply = threads.replies.single()
        assertEquals("这是一条真实回复", reply.text)
        assertEquals("t1", reply.topicId)
        assertEquals("nmb", reply.sourceId)
    }

    @Test
    fun likingAFloorCallsThePostActionPort() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val channels = WorkspaceChannelDependencies()
        val threads = WorkspaceThreadDependencies()
        setContent { WorkspaceTestHost(channelDependencies = channels, threadDependencies = threads) }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithText("真实主题标题").performClick()
        waitForIdle()

        // The board paints the like affordance as a glyph plus its real count.
        onNodeWithContentDescription("赞第 1 楼").performClick()
        waitForIdle()

        val like = threads.likes.single()
        assertEquals("op-t1", like.postId)
        assertEquals("t1", like.topicId)
        assertTrue(like.liked, "the first click likes the floor")
    }

    @Test
    fun aFailedFloorReadShowsTheReaderErrorAndRetryCallsTheLoaderAgain() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val channels = WorkspaceChannelDependencies()
        val threads = WorkspaceThreadDependencies(
            page = { Result.failure(IllegalStateException("楼层接口超时")) },
        )
        setContent { WorkspaceTestHost(channelDependencies = channels, threadDependencies = threads) }
        waitForIdle()
        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithText("真实主题标题").performClick()
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.ReaderError).assertExists()
        onNodeWithText("楼层读取失败").assertExists()
        onNodeWithText("楼层接口超时").assertExists()

        threads.page = { request -> Result.success(threadTestThreadPage(request.topicId)) }
        onNodeWithText("重试").performClick()
        waitForIdle()

        assertTrue(threads.requests.size >= 2, "retry must call the thread loader again")
        onNodeWithText("这是楼主的第一层正文，长度足够验证 68 字符的阅读行宽。").assertExists()
    }

    @Test
    fun anEmptyFloorPageShowsTheEmptySurfaceNotTheErrorSurface() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val threads = WorkspaceThreadDependencies(
            page = { request ->
                Result.success(
                    threadTestThreadPage(request.topicId).copy(posts = emptyList(), totalItems = 0),
                )
            },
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

        onNodeWithTag(ThreadChannelsTestTags.ReaderEmpty).assertExists()
        onNodeWithText("这个主题还没有楼层").assertExists()
        // An answered-but-empty window is not a failure: no error surface, no invented reason.
        onNodeWithTag(ThreadChannelsTestTags.ReaderError).assertDoesNotExist()
    }

    @Test
    fun loadMoreAsksForTheNextTokenOnlyWhenThePageSaysThereIsOne() = runDesktopComposeUiTest(width = 1440, height = 900) {
        val firstPage = threadTestTopicPage(
            topics = listOf(threadTestTopic("t1", "真实主题标题")),
            nextToken = ai.saniou.thread.domain.paging.PageToken("2"),
        )
        val secondPage = ChannelTopicPage(
            items = listOf(threadTestTopic("t2", "第二页主题")),
            nextToken = null,
        )
        val channels = WorkspaceChannelDependencies(pages = mapOf("c1" to listOf(firstPage, secondPage)))
        setContent { WorkspaceTestHost(channelDependencies = channels) }
        waitForIdle()

        onNodeWithText("综合版").performClick()
        waitForIdle()
        onNodeWithText("加载更多").performClick()
        waitForIdle()

        assertEquals("2", channels.topicRequests.last().third?.value)
        onNodeWithText("第二页主题").assertExists()
        onNodeWithText("已经到底了").assertExists()
    }
}
