package ai.saniou.thread.v2.inbox

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.inboxPreviewState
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
class InboxPageV2SmokeTest {

    private val mentionTitle = "有人在帖子里提到了你"

    @Composable
    private fun Host(width: Dp, height: Dp) {
        var state by remember { mutableStateOf(inboxPreviewState()) }
        V2TestTheme(width = width, height = height) {
            InboxPageV2(
                state = state,
                onEvent = { event -> state = InboxReducerV2.reduce(state, event).state },
            )
        }
    }

    @Test
    fun rendersHeaderFiltersAndRowsOnDesktop() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onNodeWithText("收件箱").assertExists()
        onNodeWithText("全部").assertExists()
        onNodeWithText(mentionTitle).assertExists()
        onNodeWithText("2 条未读").assertExists()
        onNodeWithText("全部已读").performClick()
        onNodeWithText("2 条未读").assertDoesNotExist()
        onNodeWithText("全部已读").assertExists()
    }

    @Test
    fun rendersHeaderFiltersAndRowsOnPhone() = runComposeUiTest {
        setContent { Host(390.dp, 844.dp) }
        waitForIdle()
        onNodeWithText("收件箱").assertExists()
        onNodeWithText(mentionTitle).assertExists()
    }

    @Test
    fun mentionsFilterKeepsOnlyMentions() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithText("提到我")[0].performClick()
        onNodeWithText(mentionTitle).assertExists()
        onNodeWithText("系统维护通知").assertDoesNotExist()
    }

    @Test
    fun deleteShowsUndoAndUndoRestoresTheRow() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithContentDescription("删除通知")[0].performClick()
        onNodeWithText(mentionTitle).assertDoesNotExist()
        onNodeWithText("撤销").assertExists()
        onNodeWithText("撤销").performClick()
        onAllNodesWithText(mentionTitle)[0].assertExists()
    }
}
