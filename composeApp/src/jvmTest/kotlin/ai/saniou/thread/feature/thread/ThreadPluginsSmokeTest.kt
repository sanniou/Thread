package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.preview.previewThreadState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Poll block and reaction palette smoke tests against the real presentation state: the numbers
 * rendered are the ones in the state (they come from the server payload), the vote button drives
 * the reducer, and a source without the capability never renders a vote affordance.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadPluginsSmokeTest {

    private class Harness(initial: ThreadState) {
        var state by mutableStateOf(initial)
        val onEvent: (ThreadEvent) -> Unit = { event ->
            state = ThreadReducer.reduce(state, event).state
        }
    }

    @Composable
    private fun Host(harness: Harness) {
        TestTheme(width = 1280.dp, height = 800.dp) {
            ThreadPage(state = harness.state, onEvent = harness.onEvent)
        }
    }

    /**
     * One compact OP that carries the poll and a reaction, so both blocks are on screen without
     * scrolling (the reading column is 720dp and the viewport is 900dp tall).
     */
    private fun discourseState(): ThreadState {
        val base = previewThreadState(PreviewDiscourseCapabilities)
        val op = base.posts.first().copy(
            body = "正文很短，投票与回应都在同一屏。",
            reactions = listOf(ThreadReaction("heart", 2)),
        )
        return base.copy(
            header = base.header?.copy(title = "阅读列宽度", replyCount = 1),
            posts = listOf(op),
            availableReactions = listOf("heart", "+1"),
        )
    }

    @Test
    fun theRealPollRendersQuestionOptionsAndServerPercentages() = runComposeUiTest {
        val harness = Harness(discourseState())
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag("poll-block"))
        onNodeWithTag("poll-block").assertIsDisplayed()
        onAllNodesWithText("你更习惯哪种阅读宽度？")[0].assertIsDisplayed()
        onAllNodesWithText("62% · 128", substring = true)[0].assertIsDisplayed()
        onNodeWithText("206 票").assertIsDisplayed()
        // Nothing is selected yet, so the vote button stays disabled.
        onNodeWithTag("poll-submit").assertIsNotEnabled()
    }

    @Test
    fun selectingAnOptionEnablesTheVoteButtonAndSubmittingSendsIt() = runComposeUiTest {
        val harness = Harness(discourseState())
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag("poll-option-a"))
        onNodeWithTag("poll-option-a").performClick()
        waitForIdle()
        runOnIdle {
            val op = harness.state.posts.first { it.poll != null }
            assertEquals(setOf("a"), harness.state.pollSelection(op))
        }
        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag("poll-submit"))
        onNodeWithTag("poll-submit").performClick()
        waitForIdle()
        runOnIdle {
            val op = harness.state.posts.first { it.poll != null }
            assertTrue(op.id in harness.state.pollSubmitting)
        }
    }

    @Test
    fun aClosedPollShowsTheEndStateWithoutAVoteButton() = runComposeUiTest {
        val base = discourseState()
        val harness = Harness(
            base.copy(
                posts = base.posts.map { post ->
                    post.copy(poll = post.poll?.copy(closed = true))
                },
            ),
        )
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag("poll-block"))
        onAllNodesWithText("已结束")[0].assertIsDisplayed()
        onNodeWithTag("poll-submit").assertDoesNotExist()
        onAllNodesWithText("投票已结束")[0].assertIsDisplayed()
    }

    @Test
    fun aSourceWithoutPollVotingRendersReadOnlyResults() = runComposeUiTest {
        val base = previewThreadState(PreviewTiebaCapabilities.copy(hasPoll = true))
        val compact = base.copy(
            header = base.header?.copy(title = "阅读列宽度", replyCount = 1),
            posts = listOf(base.posts.first().copy(body = "正文很短，投票在首屏。")),
        )
        val harness = Harness(compact)
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag("poll-block"))
        onNodeWithTag("poll-block").assertIsDisplayed()
        onAllNodesWithText("当前来源不支持应用内投票")[0].assertIsDisplayed()
        onNodeWithTag("poll-submit").assertDoesNotExist()
        // No submit affordance at all: the only "投票" the block may print is the read-only
        // sentence above or the 已投票/已结束 badges, never a standalone vote button label.
        assertEquals(0, onAllNodesWithText("投票").fetchSemanticsNodes().size)
    }

    @Test
    fun theReactionPaletteOnlyExistsWhenTheSiteAdvertisesReactions() = runComposeUiTest {
        val harness = Harness(discourseState())
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag("reaction-palette-op-1001"))
        onAllNodesWithText("♥ 2")[0].assertIsDisplayed()
        onNodeWithTag("reaction-palette-op-1001").assertIsDisplayed()
    }

    @Test
    fun aSiteWithoutReactionsHasNoReactionRow() = runComposeUiTest {
        val harness = Harness(discourseState().copy(availableReactions = emptyList()))
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag("poll-block"))
        onNodeWithTag("reaction-palette-op-1001").assertDoesNotExist()
    }
}
