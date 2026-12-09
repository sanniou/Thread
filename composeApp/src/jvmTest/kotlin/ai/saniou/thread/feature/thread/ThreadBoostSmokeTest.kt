package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.previewThreadState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Boost block and entry-point smoke tests against the real page.
 *
 * The state is built from the same presentation fixtures the app uses, with the boost
 * capability switched on for this site only: `PreviewDiscourseCapabilities` stays the honest
 * "plugin not advertised" fixture, so a regression that renders boosts unconditionally fails
 * here rather than in production.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadBoostSmokeTest {

    private class Harness(initial: ThreadState) {
        var state by mutableStateOf(initial)
        val onEvent: (ThreadEvent) -> Unit = { event ->
            state = ThreadReducer.reduce(state, event).state
        }
    }

    @Composable
    private fun Host(harness: Harness) {
        TestTheme(width = 1280.dp, height = 900.dp) {
            ThreadPage(state = harness.state, onEvent = harness.onEvent)
        }
    }

    private val boost = ThreadBoost(
        id = "7",
        authorId = "u9",
        authorName = "dave",
        body = "这篇讲阅读列宽度的帖子值得一读。",
        canDelete = true,
        canFlag = false,
    )

    /**
     * One reply carrying [boosts], with the site advertising the connector.
     *
     * [supportsBoost] and [canBoost] are separate switches on purpose: they are the two
     * independent gates the entry point needs, and each test turns exactly one of them off.
     */
    private fun state(
        boosts: List<ThreadBoost> = emptyList(),
        canBoost: Boolean = true,
        supportsBoost: Boolean = true,
    ): ThreadState {
        val base = previewThreadState(
            PreviewDiscourseCapabilities.copy(supportsBoost = supportsBoost),
        )
        val reply = base.posts.first { it.id == "r2" }
        return base.copy(
            header = base.header?.copy(title = "阅读列宽度", replyCount = 1),
            posts = listOf(
                base.posts.first().copy(body = "首屏正文。"),
                reply.copy(
                    body = "我投 42em 一票。",
                    boosts = boosts,
                    canBoost = canBoost,
                    nestedReplies = emptyList(),
                ),
            ),
        )
    }

    @Test
    fun theBlockRendersUnderTheBodyWithAuthorAndServerBody() = runComposeUiTest {
        val harness = Harness(state(boosts = listOf(boost)))
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag(BOOST_BLOCK_TAG))
        onNodeWithTag(BOOST_BLOCK_TAG).assertIsDisplayed()
        onAllNodesWithText("dave")[0].assertIsDisplayed()
        onAllNodesWithText("这篇讲阅读列宽度的帖子值得一读。")[0].assertIsDisplayed()
    }

    @Test
    fun aPostWithoutBoostsRendersNoBlockAtAll() = runComposeUiTest {
        val harness = Harness(state(boosts = emptyList()))
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag(BOOST_ADD_TAG))
        onNodeWithTag(BOOST_BLOCK_TAG).assertDoesNotExist()
    }

    @Test
    fun theEntryPointOpensTheSheetWhenBothGatesAllowIt() = runComposeUiTest {
        val harness = Harness(state())
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag(BOOST_ADD_TAG))
        onNodeWithTag(BOOST_ADD_TAG).performClick()
        waitForIdle()

        runOnIdle { assertEquals("r2", harness.state.boostComposer.postId) }
        onNodeWithTag(BOOST_COMPOSER_TAG).assertIsDisplayed()
    }

    @Test
    fun noEntryPointWhenTheSourceDoesNotAdvertiseTheConnector() = runComposeUiTest {
        val harness = Harness(state(supportsBoost = false))
        setContent { Host(harness) }
        waitForIdle()

        // No scroll: an absent affordance must be absent everywhere, not merely off screen.
        onNodeWithTag(BOOST_ADD_TAG).assertDoesNotExist()
        assertFalse(harness.state.dialect.supportsBoost)
    }

    @Test
    fun noEntryPointWhenTheServerSaysThePostCannotBeBoosted() = runComposeUiTest {
        // `can_boost: false` is the plugin's own answer (already boosted, or not permitted).
        val harness = Harness(state(canBoost = false))
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(BOOST_ADD_TAG).assertDoesNotExist()
        assertTrue(harness.state.dialect.supportsBoost, "the source still advertises the plugin")
    }

    @Test
    fun deleteIsOnlyOfferedForABoostTheServerSaysIsDeletable() = runComposeUiTest {
        val notDeletable = boost.copy(canDelete = false, canFlag = true)
        val harness = Harness(state(boosts = listOf(notDeletable)))
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag(THREAD_STREAM_TAG).performScrollToNode(hasTestTag(BOOST_BLOCK_TAG))
        onNodeWithTag(BOOST_BLOCK_TAG).assertIsDisplayed()
        // Only 举报 is offered, so the menu's delete entry must not exist for this row.
        assertEquals(0, onAllNodesWithText("删除").fetchSemanticsNodes().size)
    }
}
