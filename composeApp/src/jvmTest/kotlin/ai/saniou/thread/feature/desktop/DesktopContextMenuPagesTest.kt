package ai.saniou.thread.feature.desktop

import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.channels.ChannelGroup
import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.feature.channels.ChannelPage
import ai.saniou.thread.feature.channels.ChannelState
import ai.saniou.thread.feature.channels.ChannelTopic
import ai.saniou.thread.feature.channels.ChannelTopicsPhase
import ai.saniou.thread.feature.feed.FeedPage
import ai.saniou.thread.feature.feed.FeedReducer
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.inbox.InboxPage
import ai.saniou.thread.feature.library.LibraryPage
import ai.saniou.thread.feature.preview.PreviewFeedState
import ai.saniou.thread.feature.preview.previewThreadState
import ai.saniou.thread.feature.reader.ReaderPage
import ai.saniou.thread.feature.reader.ReaderPhase
import ai.saniou.thread.feature.reader.ReaderState
import ai.saniou.thread.feature.reader.readerTestArticles
import ai.saniou.thread.feature.reader.readerTestSources
import ai.saniou.thread.feature.thread.ThreadPage
import ai.saniou.thread.feature.thread.ThreadReducer
import ai.saniou.thread.feature.inboxPreviewState
import ai.saniou.thread.feature.libraryPreviewState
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
class DesktopContextMenuPagesTest {

    @Composable
    private fun Host(content: @Composable () -> Unit) {
        TestTheme(width = 1280.dp, height = 800.dp) { content() }
    }

    private fun channelState(): ChannelState = ChannelState(
        selectedSourceId = "nmb",
        selectedChannelId = "1",
        expandedGroupIds = setOf("g"),
        groups = listOf(
            ChannelGroup(
                id = "g",
                name = "综合",
                channels = listOf(ChannelItem(id = "1", name = "综合版", groupName = "综合")),
            ),
        ),
        topics = listOf(
            ChannelTopic(
                topicId = "t1",
                feed = FeedItem(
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
        topicsPhase = ChannelTopicsPhase.Ready,
    )

    @Test
    fun feedRowRightClickOpensItsMenu() = runComposeUiTest {
        val item = PreviewFeedState.items.first()
        var state by mutableStateOf(PreviewFeedState)
        setContent {
            Host {
                FeedPage(
                    state = state,
                    onEvent = { event -> state = FeedReducer.reduce(state, event).state },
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
        setContent { Host { LibraryPage(state = libraryPreviewState(), onEvent = {}) } }
        waitForIdle()

        onNodeWithTag("library-row-${item.id}").performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("名称与提醒").assertExists()
    }

    @Test
    fun inboxRowRightClickOpensItsMenu() = runComposeUiTest {
        val item = inboxPreviewState().items.first()
        setContent { Host { InboxPage(state = inboxPreviewState(), onEvent = {}) } }
        waitForIdle()

        onNodeWithTag("inbox-row-${item.id}").performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("删除通知").assertExists()
    }

    @Test
    fun channelRowRightClickOpensItsMenu() = runComposeUiTest {
        setContent { Host { ChannelPage(state = channelState(), onEvent = {}) } }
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
                ReaderPage(
                    state = ReaderState(
                        sources = readerTestSources,
                        sourcesLoaded = true,
                        articles = readerTestArticles,
                        totalCount = readerTestArticles.size,
                        phase = ReaderPhase.Ready,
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
                ThreadPage(
                    state = state,
                    onEvent = { event -> state = ThreadReducer.reduce(state, event).state },
                )
            }
        }
        waitForIdle()

        onNodeWithTag("thread-post-${post.id}").performMouseInput { rightClick() }
        waitForIdle()
        onNodeWithText("屏蔽作者").assertExists()
    }
}
