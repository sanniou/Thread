package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewThreadState
import ai.saniou.thread.feature.channels.ChannelEvent
import ai.saniou.thread.feature.channels.ChannelReducer
import ai.saniou.thread.feature.channels.ChannelState
import ai.saniou.thread.feature.channels.testChannelSource
import ai.saniou.thread.feature.channels.testChannels
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadNestedReply
import ai.saniou.thread.feature.thread.ThreadPost
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The live reader controls discovered missing in wave G1a: filter chips, the topic ⋯ share
 * actions, nested reply actions, 屏蔽本楼 and the blocked-floor reveal.
 *
 * Each test presses the real control and asserts the event the store receives, so a control
 * that is painted but wired to nothing fails here.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadReaderActionsTest {

    private fun ComposeUiTest.showReader(
        state: ai.saniou.thread.feature.thread.ThreadState = previewThreadState(),
        onEvent: (ThreadEvent) -> Unit = {},
        onOpenProfile: ((String, String) -> Unit)? = null,
    ) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadReaderPane(
                    state = state,
                    onEvent = onEvent,
                    onOpenProfile = onOpenProfile,
                )
            }
        }
        waitForIdle()
    }

    private fun nestedPost() = ThreadPost(
        id = "r2",
        topicId = "t1",
        kind = PostKind.Reply,
        floor = 2,
        authorId = "u2",
        authorName = "bob",
        identityBadges = emptyList(),
        timeLabel = "刚刚",
        body = "正文",
        nestedReplies = listOf(
            ThreadNestedReply(id = "r2-1", authorName = "alice", body = "楼中楼", depth = 0),
        ),
    )

    private fun ComposeUiTest.showFloor(
        post: ThreadPost,
        supportsNestedActions: Boolean = true,
        supportsReport: Boolean = true,
        onEvent: (ThreadEvent) -> Unit,
    ) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                PostFloor(
                    post = post,
                    supportsLike = true,
                    likeLabel = "赞",
                    canReply = true,
                    supportsReport = supportsReport,
                    supportsNestedActions = supportsNestedActions,
                    nested = post.nestedReplies,
                    onEvent = onEvent,
                )
            }
        }
        waitForIdle()
    }

    @Test
    fun theFilterChipsDispatchTheRealServerFilters() = runDesktopComposeUiTest {
        val events = mutableListOf<ThreadEvent>()
        showReader(onEvent = { events += it })

        onNodeWithTag(ThreadPoOnlyTag).performClick()
        onNodeWithTag(ThreadReverseTag).performClick()

        assertEquals(listOf(ThreadEvent.TogglePoOnly, ThreadEvent.ToggleReverse), events)
    }

    @Test
    fun aSourceWithoutTheFiltersGetsNoChip() = runDesktopComposeUiTest {
        showReader(
            state = previewThreadState(
                capabilities = PreviewTiebaCapabilities.copy(
                    hasPoOnly = false,
                    supportsPagination = false,
                ),
            ),
        )
        onAllNodesWithTag(ThreadPoOnlyTag).assertCountEquals(0)
        onAllNodesWithTag(ThreadReverseTag).assertCountEquals(0)
    }

    @Test
    fun theTitleMenuSharesAndCopiesTheRealTopicLink() = runDesktopComposeUiTest {
        val events = mutableListOf<ThreadEvent>()
        showReader(onEvent = { events += it })

        onNodeWithTag(ThreadTitleMenuTag).performClick()
        waitForIdle()
        onNodeWithText("分享主题").performClick()
        assertEquals(ThreadEvent.ShareThread, events.last())

        onNodeWithTag(ThreadTitleMenuTag).performClick()
        waitForIdle()
        onNodeWithText("复制链接").performClick()
        assertEquals(ThreadEvent.CopyThreadLink, events.last())
    }

    @Test
    fun nestedRowsCarryLikeReportAndCopyWhereTheSourceHasThem() = runDesktopComposeUiTest {
        val events = mutableListOf<ThreadEvent>()
        showFloor(post = nestedPost(), onEvent = { events += it })

        onNodeWithContentDescription("赞 alice").performClick()
        onNodeWithContentDescription("举报 alice").performClick()
        onNodeWithContentDescription("复制 alice").performClick()
        onNodeWithContentDescription("回复 alice").performClick()

        assertEquals(
            listOf(
                ThreadEvent.ToggleNestedLike(postId = "r2", replyId = "r2-1"),
                ThreadEvent.ReportNestedReply(postId = "r2", replyId = "r2-1"),
                ThreadEvent.CopyNestedReplyText(postId = "r2", replyId = "r2-1"),
                ThreadEvent.ReplyTo("r2-1"),
            ),
            events,
        )
    }

    @Test
    fun nestedRowsHideLikeAndReportWithoutTheConnector() = runDesktopComposeUiTest {
        showFloor(
            post = nestedPost(),
            supportsNestedActions = false,
            supportsReport = false,
            onEvent = {},
        )
        onNodeWithContentDescription("赞 alice").assertDoesNotExist()
        onNodeWithContentDescription("举报 alice").assertDoesNotExist()
        // 复制 and 回复 stay: neither depends on the sub-post endpoint.
        onNodeWithContentDescription("复制 alice").assertExists()
        onNodeWithContentDescription("回复 alice").assertExists()
    }

    @Test
    fun theFloorMenuOffersBlockingExactlyThisFloor() = runDesktopComposeUiTest {
        val events = mutableListOf<ThreadEvent>()
        showFloor(post = nestedPost(), onEvent = { events += it })

        onNodeWithContentDescription("第 2 楼更多操作").performClick()
        waitForIdle()
        onNodeWithText("屏蔽本楼").performClick()

        assertEquals(ThreadEvent.BlockPost("r2"), events.last())
    }

    @Test
    fun aBlockedFloorShowsTheRuleAndRevealsOnDemand() = runDesktopComposeUiTest {
        val hidden = nestedPost().copy(blockedReason = "用户 bob", body = "不该先出现的正文")
        showFloor(post = hidden, onEvent = {})

        assertTrue(onAllNodesWithText("已屏蔽").fetchSemanticsNodes().isNotEmpty())
        onAllNodesWithText("不该先出现的正文").assertCountEquals(0)

        onNodeWithContentDescription("显示这条被屏蔽的内容").performClick()
        waitForIdle()
        onNodeWithText("不该先出现的正文").assertExists()
    }

    @Test
    fun theAuthorBylineOpensTheProfileOnTheReadersSource() = runDesktopComposeUiTest {
        val opened = mutableListOf<Pair<String, String>>()
        val base = previewThreadState()
        showReader(
            state = base.copy(header = base.header?.copy(authorId = "u1")),
            onOpenProfile = { sourceId, userId -> opened += sourceId to userId },
        )

        val nodes = onAllNodesWithContentDescription("打开 alice 的用户主页")
        assertTrue(nodes.fetchSemanticsNodes().isNotEmpty())
        nodes[0].performClick()
        assertEquals(listOf("tieba" to "u1"), opened)
    }

    @Test
    fun theChannelHeaderRoutesToTheInForumSearch() = runDesktopComposeUiTest {
        val opened = mutableListOf<Unit>()
        var state = ChannelReducer.reduce(
            ChannelState(),
            ChannelEvent.SourcesLoaded(listOf(testChannelSource.copy(supportsInChannelSearch = true))),
        ).state
        state = ChannelReducer.reduce(state, ChannelEvent.ChannelsObserved("nmb", testChannels)).state
        state = ChannelReducer.reduce(state, ChannelEvent.SelectChannel("1")).state

        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ChannelHeader(
                    state = state,
                    onEvent = {},
                    onBack = null,
                    onOpenSearch = { opened += Unit },
                )
            }
        }
        waitForIdle()

        onNodeWithTag(ThreadChannelsTestTags.ChannelSearch).performClick()
        assertEquals(1, opened.size)
    }
}