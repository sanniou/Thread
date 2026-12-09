package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.thread.v2.preview.previewThreadState
import ai.saniou.thread.v2.thread.ThreadEventV2
import ai.saniou.thread.v2.thread.ThreadPhaseV2
import ai.saniou.thread.v2.thread.ThreadStateV2
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Reader state surfaces: an initial-load failure is a full-pane error carrying the
 * dependency's own message and the store's reload event, while an empty topic gets its own
 * empty surface. Neither is a blank pane, and nothing is invented — the copy comes from
 * `errorMessage`, `posts` and the reader's own `poOnly`.
 */
@OptIn(ExperimentalTestApi::class)
class ReaderStateSurfacesTest {

    private fun ComposeUiTest.showReader(state: ThreadStateV2, events: MutableList<ThreadEventV2>) {
        setContent {
            ThreadTheme(mode = ThreadThemeMode.Paper, reducedMotion = true) {
                ThreadReaderPane(state = state, onEvent = { events += it })
            }
        }
    }

    @Test
    fun aFailedFirstLoadShowsTheRealMessageAndTheReloadRetry() =
        runDesktopComposeUiTest(width = 1000, height = 800) {
            val events = mutableListOf<ThreadEventV2>()
            showReader(
                state = previewThreadState().copy(
                    posts = emptyList(),
                    phase = ThreadPhaseV2.Error,
                    errorMessage = "楼层接口超时",
                ),
                events = events,
            )
            waitForIdle()

            onNodeWithTag(ThreadChannelsTestTags.ReaderError).assertExists()
            onNodeWithText("楼层读取失败").assertExists()
            onNodeWithText("楼层接口超时").assertExists()

            onNodeWithText("重试").performClick()
            waitForIdle()
            assertEquals(listOf<ThreadEventV2>(ThreadEventV2.Retry), events)
        }

    @Test
    fun anEmptyTopicShowsItsOwnEmptySurfaceInsteadOfABlankPane() =
        runDesktopComposeUiTest(width = 1000, height = 800) {
            val events = mutableListOf<ThreadEventV2>()
            showReader(
                state = previewThreadState().copy(
                    posts = emptyList(),
                    phase = ThreadPhaseV2.Ready,
                    errorMessage = null,
                ),
                events = events,
            )
            waitForIdle()

            onNodeWithTag(ThreadChannelsTestTags.ReaderEmpty).assertExists()
            onNodeWithText("这个主题还没有楼层").assertExists()
            // An empty window is not an error: the reader gets 刷新, not the error surface.
            onNodeWithTag(ThreadChannelsTestTags.ReaderError).assertDoesNotExist()

            onNodeWithText("刷新").performClick()
            waitForIdle()
            assertEquals(listOf<ThreadEventV2>(ThreadEventV2.Refresh), events)
        }

    @Test
    fun theOnlyOpFilterExplainsTheEmptyWindow() = runDesktopComposeUiTest(width = 1000, height = 800) {
        val events = mutableListOf<ThreadEventV2>()
        showReader(
            state = previewThreadState().copy(
                posts = emptyList(),
                phase = ThreadPhaseV2.Ready,
                poOnly = true,
            ),
            events = events,
        )
        waitForIdle()

        onNodeWithText("只看楼主时没有楼层").assertExists()
        onNodeWithText("查看全部").performClick()
        waitForIdle()
        assertEquals(listOf<ThreadEventV2>(ThreadEventV2.TogglePoOnly), events)
    }
}
