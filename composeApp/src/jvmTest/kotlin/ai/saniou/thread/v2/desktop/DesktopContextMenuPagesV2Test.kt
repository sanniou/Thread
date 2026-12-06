package ai.saniou.thread.v2.desktop

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.channels.ChannelGroupV2
import ai.saniou.thread.v2.channels.ChannelItemV2
import ai.saniou.thread.v2.channels.ChannelPageV2
import ai.saniou.thread.v2.channels.ChannelStateV2
import ai.saniou.thread.v2.channels.ChannelTopicV2
import ai.saniou.thread.v2.channels.ChannelTopicsPhaseV2
import ai.saniou.thread.v2.feed.FeedPageV2
import ai.saniou.thread.v2.feed.FeedReducerV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.inbox.InboxPageV2
import ai.saniou.thread.v2.library.LibraryPageV2
import ai.saniou.thread.v2.preview.PreviewFeedState
import ai.saniou.thread.v2.preview.previewThreadState
import ai.saniou.thread.v2.reader.ReaderPageV2
import ai.saniou.thread.v2.reader.ReaderPhaseV2
import ai.saniou.thread.v2.reader.ReaderStateV2
import ai.saniou.thread.v2.reader.readerTestArticles
import ai.saniou.thread.v2.reader.readerTestSources
import ai.saniou.thread.v2.thread.ThreadPageV2
import ai.saniou.thread.v2.thread.ThreadReducerV2
import ai.saniou.thread.v2.inboxPreviewState
import ai.saniou.thread.v2.libraryPreviewState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

/**
 * Right-click is a row-type contract, not a Feed-only accident (the audit found
 * Feed rows alone). Every surface below goes through the same
 * `ThreadListRow`/`threadPointerActionsV2` path and opens the row's real menu.
 */
@OptIn(ExperimentalTestApi::class)
class DesktopContextMenuPagesV2Test {

    @Composable
    private fun Host(content: @Composable () -> Unit) {
        V2TestTheme(width = 1280.dp, height = 800.dp) { content() }
    }

    private fun channelState(): ChannelStateV2 = ChannelStateV2(
        selectedSourceId = "nmb",
        selectedChannelId = "1",
        expandedGroupIds = setOf("g"),
        groups = listOf(
            ChannelGroupV2(
                id = "g",
                name = "综合",
                channels = listOf(ChannelItemV2(id = "1", name = "综合版", groupName = "综合")),
            ),
        ),
        topics = listOf(
            ChannelTopicV2(
                topicId = "t1",
                feed = FeedItemV2(
                    id = "topic-1",
                    sourceId = "nmb",
                    sourceName = "A岛",
                    channelName = "综合版",
                    title = "版块主题",
                    excerpt = "",
                    timeLabel = "now",
                ),
            ),
        ),
        topicsPhase = ChannelTopicsPhaseV2.Ready,
    )

    @Test
    fun feedRowRightClickOpensItsMenu() = runComposeUiTest {
        val item = PreviewFeedState.items.first()
        var state by mutableStateOf(PreviewFeedState)
        setContent {
            Host {
                FeedPageV2(
                    state = state,
                    onEvent = { event -> state = FeedReducerV2.reduce(state, event).state },
                )
            }
        }
        waitForIdle()

        onNodeWithTag("feed-row-${item.id}").performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("选择").assertExists()
    }

    @Test
    fun libraryRowRightClickOpensItsMenu() = runComposeUiTest {
        val item = libraryPreviewState().items.first()
        setContent { Host { LibraryPageV2(state = libraryPreviewState(), onEvent = {}) } }
        waitForIdle()

        onNodeWithTag("library-row-${item.id}").performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("名称与提醒").assertExists()
    }

    @Test
    fun inboxRowRightClickOpensItsMenu() = runComposeUiTest {
        val item = inboxPreviewState().items.first()
        setContent { Host { InboxPageV2(state = inboxPreviewState(), onEvent = {}) } }
        waitForIdle()

        onNodeWithTag("inbox-row-${item.id}").performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("删除通知").assertExists()
    }

    @Test
    fun channelRowRightClickOpensItsMenu() = runComposeUiTest {
        setContent { Host { ChannelPageV2(state = channelState(), onEvent = {}) } }
        waitForIdle()

        onNodeWithTag("channel-row-1").performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("板块详情").assertExists()
    }

    @Test
    fun readerArticleRightClickOpensItsMenu() = runComposeUiTest {
        val article = readerTestArticles.first()
        setContent {
            Host {
                ReaderPageV2(
                    state = ReaderStateV2(
                        sources = readerTestSources,
                        sourcesLoaded = true,
                        articles = readerTestArticles,
                        totalCount = readerTestArticles.size,
                        phase = ReaderPhaseV2.Ready,
                    ),
                    onEvent = {},
                )
            }
        }
        waitForIdle()

        onNodeWithTag("reader-article-${article.id}").performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("复制链接").assertExists()
    }

    @Test
    fun threadPostRightClickOpensTheSameMenuAsTheDotsButton() = runComposeUiTest {
        var state by mutableStateOf(previewThreadState())
        val post = state.posts.first()
        setContent {
            Host {
                ThreadPageV2(
                    state = state,
                    onEvent = { event -> state = ThreadReducerV2.reduce(state, event).state },
                )
            }
        }
        waitForIdle()

        onNodeWithTag("thread-post-${post.id}").performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("屏蔽作者").assertExists()
    }
}
