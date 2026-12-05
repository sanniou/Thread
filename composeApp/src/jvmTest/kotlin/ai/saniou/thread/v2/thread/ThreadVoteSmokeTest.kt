package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 赞成/反对 row against the real presentation state.
 *
 * Three separate promises are proven here, and they must stay separate:
 *
 * - the count is printed whenever the payload reported one, even where the reader may not vote;
 * - the controls exist only when the payload granted voting (`canVote`);
 * - a source that does not advertise `supportsPostVoting` renders nothing at all, so no dead
 *   button can appear on Tieba/NMB.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadVoteSmokeTest {

    private class Harness(initial: ThreadStateV2) {
        var state by mutableStateOf(initial)
        val onEvent: (ThreadEventV2) -> Unit = { event ->
            state = ThreadReducerV2.reduce(state, event).state
        }
    }

    @Composable
    private fun Host(harness: Harness) {
        V2TestTheme(width = 1280.dp, height = 900.dp) {
            ThreadPageV2(state = harness.state, onEvent = harness.onEvent)
        }
    }

    private val qaCapabilities = PreviewDiscourseCapabilities.copy(supportsPostVoting = true)

    private fun state(
        capabilities: SourceCapabilities = qaCapabilities,
        voting: PostVoting? = PostVoting(voteCount = 7, voteDirection = null, canVote = true),
    ): ThreadStateV2 {
        val base = ThreadStateV2(
            header = previewHeader(capabilities),
            dialect = threadDialectV2(capabilities),
            posts = emptyList(),
            phase = ThreadPhaseV2.Ready,
            isQa = true,
        )
        val reply = ThreadPostV2(
            id = "p2",
            topicId = "1001",
            kind = PostKindV2.Reply,
            floor = 2,
            authorName = "bob",
            body = "先读文档，再动手。",
            voting = voting,
        )
        return base.copy(posts = listOf(reply))
    }

    @Test
    fun theVoteRowShowsTheServerCountAndBothDirections() = runComposeUiTest {
        val harness = Harness(state())
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(POST_VOTE_TAG).assertIsDisplayed()
        onAllNodesWithText("7 票")[0].assertIsDisplayed()
        onNodeWithTag(POST_VOTE_UP_TAG).assertIsDisplayed()
        onNodeWithTag(POST_VOTE_DOWN_TAG).assertIsDisplayed()
    }

    @Test
    fun pressing赞成RaisesTheCountOptimistically() = runComposeUiTest {
        val harness = Harness(state())
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(POST_VOTE_UP_TAG).performClick()
        waitForIdle()

        // The optimistic value is the plugin's own arithmetic: no previous vote → +1.
        assertEquals(8, harness.state.post("p2")?.voting?.voteCount)
        assertEquals(VOTE_UP, harness.state.post("p2")?.voting?.voteDirection)
    }

    @Test
    fun aCountWithoutPermissionStillShowsTheMetricButNoControl() = runComposeUiTest {
        val harness = Harness(
            state(voting = PostVoting(voteCount = 3, voteDirection = null, canVote = false)),
        )
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(POST_VOTE_TAG).assertIsDisplayed()
        onAllNodesWithText("3 票")[0].assertIsDisplayed()
        // The plugin's guardian refuses a vote here (own post / closed topic), so no button.
        assertTrue(onAllNodesWithText("赞成").fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodesWithText("反对").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun aSourceWithoutTheCapabilityRendersNoVoteRowAtAll() = runComposeUiTest {
        // Tieba/NMB do not advertise `supportsPostVoting`; even a payload that carries a vote
        // count must not produce a control on such a source.
        val tieba = SourceCapabilities(
            supportsFeedAggregation = true,
            supportsReplies = true,
            supportsPagination = true,
            hasUpvote = true,
            hasPoOnly = true,
            hasJumpPage = true,
        )
        val harness = Harness(
            state(capabilities = tieba, voting = PostVoting(voteCount = 4, canVote = true)),
        )
        setContent { Host(harness) }
        waitForIdle()

        assertTrue(onAllNodesWithText("4 票").fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodesWithText("赞成").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun theSortSwitchAppearsOnlyForAQaTopic() = runComposeUiTest {
        val harness = Harness(state())
        setContent { Host(harness) }
        waitForIdle()

        onAllNodesWithText("票数")[0].assertIsDisplayed()
        onAllNodesWithText("最新")[0].assertIsDisplayed()

        onAllNodesWithText("最新")[0].performClick()
        waitForIdle()

        assertEquals(ThreadOrderV2.Latest, harness.state.voteOrder)
    }

    @Test
    fun theSortSwitchIsAbsentOnANonQaTopic() = runComposeUiTest {
        val harness = Harness(state().copy(isQa = false))
        setContent { Host(harness) }
        waitForIdle()

        assertTrue(onAllNodesWithText("票数").fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodesWithText("最新").fetchSemanticsNodes().isEmpty())
    }
}
