package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadPoll
import ai.saniou.thread.feature.thread.ThreadPollOption
import ai.saniou.thread.feature.thread.ThreadPost
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Tieba exposes a poll payload but declares no vote endpoint. The card must then be a
 * read-only result, not a live control whose reducer silently returns.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadPollReadOnlyTest {

    private val poll = ThreadPoll(
        name = "mail",
        question = "你更喜欢哪款邮件工具？",
        options = listOf(
            ThreadPollOption("a", "Thunderbird", 0.68f, 68),
            ThreadPollOption("b", "Evolution", 0.22f, 22),
        ),
        totalVotes = 100,
    )

    private fun post() = ThreadPost(
        id = "op-1",
        topicId = "t1",
        kind = ai.saniou.thread.feature.thread.PostKind.Original,
        floor = 1,
        authorId = "u1",
        authorName = "alice",
        identityBadges = emptyList(),
        timeLabel = "刚刚",
        body = "正文",
        poll = poll,
    )

    @Test
    fun aSourceWithoutPollVotingShowsAnHonestReadOnlyCard() = runDesktopComposeUiTest {
        val events = mutableListOf<ThreadEvent>()
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                PostContent(
                    post = post(),
                    onEvent = { events += it },
                    canVotePoll = false,
                )
            }
        }
        waitForIdle()

        onNodeWithTag(ThreadPostContentTestTags.PollReadOnly)
            .assertExists()
        onNodeWithText("当前来源不支持应用内投票").assertExists()
        onNodeWithText("更新投票").assertDoesNotExist()

        onNodeWithTag(ThreadPostContentTestTags.pollOption("a")).performClick()
        waitForIdle()
        assertTrue(events.isEmpty(), "a read-only poll must not emit TogglePollOption")
    }
}
