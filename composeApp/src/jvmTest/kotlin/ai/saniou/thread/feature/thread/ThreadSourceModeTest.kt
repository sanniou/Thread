package ai.saniou.thread.feature.thread

import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.preview.previewThreadState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Desktop source mode (VS Code reading chrome): the reducer flag, the editor tab,
 * the line-numbered raw bodies and the status bar all have to be real, and the
 * only way in is the existing ⋯ menu.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadSourceModeTest {

    private class Harness(initial: ThreadState = previewThreadState()) {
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

    @Test
    fun sourceModeRendersTheEditorTabAndLineNumberedBodies() = runComposeUiTest {
        val harness = Harness(previewThreadState().copy(sourceMode = true))
        setContent { Host(harness) }
        waitForIdle()

        onNodeWithTag("thread-source-tab").assertIsDisplayed()
        onNodeWithTag("thread-source-status").assertIsDisplayed()
        onNodeWithText("Markdown · 源码模式").assertIsDisplayed()
        val post = harness.state.posts.first()
        onNodeWithTag("thread-source-body-${post.id}").assertIsDisplayed()
        onNodeWithTag("thread-source-gutter").assertIsDisplayed()
    }

    @Test
    fun theOverflowMenuTogglesSourceMode() = runComposeUiTest {
        val harness = Harness()
        setContent { Host(harness) }
        waitForIdle()

        onAllNodesWithContentDescription("更多操作")[0].performClick()
        waitForIdle()
        onNodeWithText("源码模式").performClick()
        waitForIdle()

        assertTrue(harness.state.sourceMode)
        onNodeWithTag("thread-source-tab").assertIsDisplayed()
    }

    @Test
    fun reducerTogglesTheFlagAndEntryKeepsIt() {
        val on = ThreadReducer.reduce(previewThreadState(), ThreadEvent.ToggleSourceMode).state
        assertTrue(on.sourceMode)
        val off = ThreadReducer.reduce(on, ThreadEvent.ToggleSourceMode).state
        assertTrue(!off.sourceMode)
    }

    @Test
    fun jkMovesTheFloorCursorAndScrollsToIt() {
        val state = previewThreadState()
        val ids = state.posts.map { it.id }
        val moved = ThreadReducer.reduce(
            state.copy(focusPostId = ids.first()),
            ThreadEvent.FocusAdjacentPost(1),
        ).state
        assertEquals(ids[1], moved.focusPostId)
        assertEquals(ids[1], moved.scrollRequest?.postId)
    }
}
