package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadNestedReply
import ai.saniou.thread.feature.thread.ThreadPost
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The Channels reader used to have no reply affordance at all: `ThreadEvent.ReplyTo` was
 * reachable only from the legacy reader, so every reply targeted the root. The floor and
 * nested-row buttons must emit the real target id.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadFloorReplyTest {

    private fun post() = ThreadPost(
        id = "r2",
        topicId = "t1",
        kind = ai.saniou.thread.feature.thread.PostKind.Reply,
        floor = 2,
        authorId = "u2",
        authorName = "bob",
        identityBadges = emptyList(),
        timeLabel = "刚刚",
        body = "正文",
        nestedReplies = listOf(
            ThreadNestedReply(
                id = "r2-1",
                authorName = "alice",
                body = "楼中楼",
                timeLabel = "刚才",
                depth = 0,
            ),
        ),
    )

    @Test
    fun theFloorReplyButtonTargetsThatFloor() = runDesktopComposeUiTest {
        val events = mutableListOf<ThreadEvent>()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                PostFloor(
                    post = post(),
                    supportsLike = false,
                    likeLabel = "赞",
                    canReply = true,
                    nested = post().nestedReplies,
                    onEvent = { events += it },
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription("回复第 2 楼").performClick()
        assertEquals(listOf<ThreadEvent>(ThreadEvent.ReplyTo("r2")), events)
    }

    @Test
    fun theNestedReplyButtonTargetsThatNestedReply() = runDesktopComposeUiTest {
        val events = mutableListOf<ThreadEvent>()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                PostFloor(
                    post = post(),
                    supportsLike = false,
                    likeLabel = "赞",
                    canReply = true,
                    nested = post().nestedReplies,
                    onEvent = { events += it },
                )
            }
        }
        waitForIdle()

        onNodeWithContentDescription("回复 alice").performClick()
        assertEquals(listOf<ThreadEvent>(ThreadEvent.ReplyTo("r2-1")), events)
    }

    @Test
    fun theComposerChipNamesTheChosenTarget() = runDesktopComposeUiTest {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ComposerDock(
                    state = ai.saniou.thread.feature.thread.ThreadState(
                        composer = ai.saniou.thread.feature.thread.ComposerState(
                            expanded = true,
                            replyToPostId = "r2-1",
                            replyToName = "alice",
                        ),
                    ),
                    onEvent = {},
                )
            }
        }
        waitForIdle()

        onNodeWithText("回复 @alice").assertExists()
    }
}
