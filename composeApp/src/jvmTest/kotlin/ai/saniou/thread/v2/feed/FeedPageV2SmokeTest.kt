package ai.saniou.thread.v2.feed

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.preview.PreviewFeedState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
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
    private fun Host(width: Dp, height: Dp, initial: FeedStateV2 = PreviewFeedState) {
        var state by remember(initial) { mutableStateOf(initial) }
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
    fun partialFailureBannerKeepsRowsVisibleAndExpandsDetails() = runComposeUiTest {
        val failed = PreviewFeedState.copy(
            sourceFailures = listOf(
                FeedSourceFailureV2("nmb", "NMBXD", "A岛超时"),
                FeedSourceFailureV2("tieba", "贴吧", "网络错误"),
            ),
        )
        setContent { Host(1280.dp, 800.dp, failed) }
        waitForIdle()

        onNodeWithText("2 个来源加载失败").assertIsDisplayed()
        onNodeWithText("NMBXD、贴吧").assertIsDisplayed()
        onAllNodesWithText(firstTitle)[0].assertIsDisplayed()

        onNodeWithText("详情").performClick()
        onNodeWithText("A岛超时").assertIsDisplayed()
        onNodeWithText("网络错误").assertIsDisplayed()
    }

    @Test
    fun dismissingTheFailureBannerKeepsLoadedRows() = runComposeUiTest {
        val failed = PreviewFeedState.copy(
            sourceFailures = listOf(FeedSourceFailureV2("nmb", "NMBXD", "A岛超时")),
        )
        setContent { Host(1280.dp, 800.dp, failed) }
        waitForIdle()

        onAllNodesWithContentDescription("关闭来源失败提示")[0].performClick()
        waitForIdle()

        onAllNodesWithText("1 个来源加载失败").assertCountEquals(0)
        onAllNodesWithText(firstTitle)[0].assertIsDisplayed()
    }

    @Test
    fun aggregateFilterBarUsesIntersectionAndLabelsRestriction() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithText("最新").assertIsDisplayed()
        // The aggregate scope intersects capabilities, so the note names every chip that only
        // some sources can serve — including the three the enum gained in the discovery pass.
        onNodeWithText("部分来源不支持：新、未读、未见、热门、排行").assertIsDisplayed()
        onAllNodesWithText("热门").assertCountEquals(0)
        onAllNodesWithText("新").assertCountEquals(0)
    }

    @Test
    fun unsupportedFilterIsHiddenForTheSelectedSource() = runComposeUiTest {
        val tiebaOnly = PreviewFeedState.copy(selectedSourceId = "tieba")
        setContent { Host(1280.dp, 800.dp, tiebaOnly) }
        waitForIdle()

        onNodeWithText("最新").assertIsDisplayed()
        onAllNodesWithText("热门").assertCountEquals(0)
        onAllNodesWithText("未读").assertCountEquals(0)
    }

    @Test
    fun discourseSourceShowsItsDeclaredFilters() = runComposeUiTest {
        val discourseOnly = PreviewFeedState.copy(selectedSourceId = "discourse")
        setContent { Host(1280.dp, 800.dp, discourseOnly) }
        waitForIdle()

        onNodeWithText("热门").assertIsDisplayed()
        onNodeWithText("未读").assertIsDisplayed()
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
