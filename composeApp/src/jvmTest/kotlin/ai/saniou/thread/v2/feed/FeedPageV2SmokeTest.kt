package ai.saniou.thread.v2.feed

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.preview.PreviewFeedState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class FeedPageV2SmokeTest {

    private val firstTitle = PreviewFeedState.items.first().title

    @Composable
    private fun Host(width: Dp, height: Dp) {
        var state by remember { mutableStateOf(PreviewFeedState) }
        V2TestTheme(width = width, height = height) {
            FeedPageV2(
                state = state,
                onEvent = { event -> state = FeedReducerV2.reduce(state, event).state },
            )
        }
    }

    @Test
    fun rendersHeaderFiltersAndRowsOnPhone() = runComposeUiTest {
        setContent { Host(392.dp, 844.dp) }
        waitForIdle()
        onNodeWithText("动态").assertIsDisplayed()
        onNodeWithText("最新").assertIsDisplayed()
        onAllNodesWithText(firstTitle)[0].assertIsDisplayed()
    }

    @Test
    fun rendersHeaderFiltersAndRowsOnTablet() = runComposeUiTest {
        setContent { Host(1024.dp, 768.dp) }
        waitForIdle()
        onNodeWithText("动态").assertIsDisplayed()
        onNodeWithText("全部来源 ▾").assertIsDisplayed()
        onAllNodesWithText(firstTitle)[0].assertIsDisplayed()
    }

    @Test
    fun rendersHeaderFiltersAndRowsOnDesktop() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onNodeWithText("动态").assertIsDisplayed()
        onAllNodesWithText(firstTitle)[0].assertIsDisplayed()
    }

    @Test
    fun headerOverflowEntersMultiSelectAndRowTogglesSelection() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithContentDescription("更多操作")[0].performClick()
        onNodeWithText("多选").performClick()
        onNodeWithText("已选 0 项").assertIsDisplayed()

        onAllNodesWithText(firstTitle)[0].performClick()
        onNodeWithText("已选 1 项").assertIsDisplayed()
    }

    @Test
    fun longPressOpensTheRowContextMenu() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithText(firstTitle)[0].performTouchInput { longClick() }
        onNodeWithText("不感兴趣").assertIsDisplayed()
        onNodeWithText("复制链接").assertIsDisplayed()
    }
}
