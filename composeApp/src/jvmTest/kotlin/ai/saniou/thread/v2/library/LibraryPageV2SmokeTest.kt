package ai.saniou.thread.v2.library

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.libraryPreviewState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class LibraryPageV2SmokeTest {

    private val firstTitle = libraryPreviewState().items.first().title

    @Composable
    private fun Host(width: Dp, height: Dp) {
        var state by remember { mutableStateOf(libraryPreviewState()) }
        V2TestTheme(width = width, height = height) {
            LibraryPageV2(
                state = state,
                onEvent = { event -> state = LibraryReducerV2.reduce(state, event).state },
            )
        }
    }

    @Test
    fun rendersHeaderSectionsAndRowsOnDesktop() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onNodeWithText("资料库").assertExists()
        onAllNodesWithText("帖子")[0].assertExists()
        onAllNodesWithText(firstTitle)[0].assertExists()
        onAllNodesWithText("笔记")[0].assertExists()
    }

    @Test
    fun rendersHeaderSectionsAndRowsOnPhone() = runComposeUiTest {
        setContent { Host(390.dp, 844.dp) }
        waitForIdle()
        onNodeWithText("资料库").assertExists()
        onAllNodesWithText(firstTitle)[0].assertExists()
        onNodeWithText("全部").assertExists()
    }

    @Test
    fun removeRequiresConfirmationThenDropsTheRow() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithContentDescription("移除收藏")[0].performClick()
        onNodeWithText("移除收藏？").assertExists()
        onNodeWithText("取消").performClick()
        onAllNodesWithText(firstTitle)[0].assertExists()

        onAllNodesWithContentDescription("移除收藏")[0].performClick()
        onNodeWithText("移除").performClick()
        onNodeWithText(firstTitle).assertDoesNotExist()
    }

    @Test
    fun typeFilterHidesOtherKinds() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithText("笔记")[0].performClick()
        onNodeWithText("笔记：阅读摘录").assertExists()
        onNodeWithText(firstTitle).assertDoesNotExist()
    }
}
