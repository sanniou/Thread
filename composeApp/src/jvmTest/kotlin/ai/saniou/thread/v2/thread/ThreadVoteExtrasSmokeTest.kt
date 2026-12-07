package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.PostVoting
import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The new 1.7 affordances against the real page: topic vote, Tieba 踩 and the Q&A comments
 * entry. A source that does not advertise a capability must render none of them.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadVoteExtrasSmokeTest {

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

    private fun state(
        capabilities: SourceCapabilities,
        post: ThreadPostV2,
        topicVote: ThreadTopicVoteV2? = null,
    ): ThreadStateV2 = ThreadStateV2(
        header = previewHeader(capabilities).copy(topicVote = topicVote),
        dialect = threadDialectV2(capabilities),
        posts = listOf(post),
        phase = ThreadPhaseV2.Ready,
        isQa = capabilities.supportsPostVoting,
    )

    private fun post(
        kind: PostKindV2 = PostKindV2.Original,
        voting: PostVoting? = null,
    ) = ThreadPostV2(
        id = if (kind == PostKindV2.Original) "op-1001" else "p2",
        topicId = "1001",
        kind = kind,
        floor = if (kind == PostKindV2.Original) 1L else 2L,
        authorName = "alice",
        body = "内容",
        downvoteCount = 3,
        voting = voting,
    )

    @Test
    fun theTopicVoteChipShowsTheCountAndOpensTheVoters() = runComposeUiTest {
        val caps = PreviewDiscourseCapabilities.copy(supportsTopicVote = true)
        val harness = Harness(
            state(
                caps,
                post(),
                topicVote = ThreadTopicVoteV2(voteCount = 12_345, canVote = true, voted = false),
            ),
        )
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(TOPIC_VOTE_TAG).assertIsDisplayed()
        onAllNodesWithText("▲ 1.2万")[0].assertIsDisplayed()
        onNodeWithTag(TOPIC_VOTERS_ACTION_TAG).performClick()
        waitForIdle()
        // The click fired the reducer, which asked the store for the real voter list.
        assertTrue(harness.state.topicVoters.open)
    }

    @Test
    fun aTopicWithoutVotingRendersNoTopicVoteControl() = runComposeUiTest {
        val harness = Harness(state(PreviewDiscourseCapabilities, post()))
        setContent { Host(harness) }
        waitForIdle()

        assertTrue(onAllNodesWithText("▲ 12").fetchSemanticsNodes().isEmpty())
        assertTrue(
            onAllNodesWithText("投票人", substring = true).fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun longPressingTheLikeOpensTheReactionPalette() = runComposeUiTest {
        val caps = PreviewDiscourseCapabilities.copy(supportsPostReactions = true)
        val base = state(caps, post(kind = PostKindV2.Reply))
            .copy(availableReactions = listOf("heart", "+1"))
        val harness = Harness(base)
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag("post-like-p2").performTouchInput { longClick() }
        waitForIdle()

        assertTrue(harness.state.reactionPalettePostId == "p2")
    }

    @Test
    fun longPressingAReactionChipOpensTheWhoReactedPanel() = runComposeUiTest {
        val caps = PreviewDiscourseCapabilities.copy(supportsPostReactions = true)
        val base = state(
            caps,
            post(
                kind = PostKindV2.Reply,
                voting = null,
            ).copy(reactions = listOf(ThreadReactionV2("heart", 3))),
        ).copy(availableReactions = listOf("heart", "+1"))
        val harness = Harness(base)
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag("reaction-p2-heart").performTouchInput { longClick() }
        waitForIdle()

        assertTrue(harness.state.reactionUsers.targetPostId == "p2")
        assertTrue(harness.state.reactionUsers.loading)
    }

    @Test
    fun tiebaRendersTheDownvoteButtonAndTappingItMarksTheFloor() = runComposeUiTest {
        val harness = Harness(state(PreviewTiebaCapabilities, post(PostKindV2.Reply)))
        setContent { Host(harness) }
        waitForIdle()

        onAllNodesWithText("👎 踩 3")[0].assertIsDisplayed().performClick()
        waitForIdle()

        assertTrue(harness.state.post("p2")?.downvoted == true)
    }

    @Test
    fun theQaCommentsEntryOpensThePanelWithARealDraftField() = runComposeUiTest {
        val caps = PreviewDiscourseCapabilities.copy(supportsPostVoting = true)
        val harness = Harness(
            state(
                caps,
                post(kind = PostKindV2.Reply, voting = PostVoting(3L, null, canVote = true)),
            ),
        )
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(QA_COMMENTS_TOGGLE_TAG).performClick()
        waitForIdle()

        onNodeWithTag(QA_COMMENTS_BLOCK_TAG).assertIsDisplayed()
        onNodeWithText("写评论…").assertIsDisplayed()
    }
}
