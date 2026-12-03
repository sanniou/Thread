package ai.saniou.thread.v2.reader

import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ReaderPageV2SmokeTest {

    @Composable
    private fun Host(
        width: Dp,
        height: Dp,
        initial: ReaderStateV2 = readerPreviewState(),
    ) {
        var state by remember { mutableStateOf(initial) }
        V2TestTheme(width = width, height = height) {
            ReaderPageV2(
                state = state,
                onEvent = { event -> state = ReaderReducerV2.reduce(state, event).state },
                onBack = {},
            )
        }
    }

    @Test
    fun desktopRendersSourceColumnArticlesAndFilters() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithTag("v2-reader-page").assertExists()
        onNodeWithTag("v2-reader-sources").assertExists()
        onNodeWithTag("v2-reader-articles").assertExists()
        onNodeWithText("订阅源").assertExists()
        assertTrue(onAllNodesWithText("全部文章").fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("长文阅读的排版实验").assertExists()
        onNodeWithText("从行高、字距到留白，重新安排一篇八千字文章的呼吸。").assertExists()
        onNodeWithText("未读").assertExists()
    }

    @Test
    fun phoneUsesSourceChipsAndSegmentedFilterWithoutTheSourceColumn() = runComposeUiTest {
        setContent { Host(390.dp, 844.dp) }
        waitForIdle()

        onNodeWithTag("v2-reader-page").assertExists()
        onNodeWithTag("v2-reader-sources").assertDoesNotExist()
        onNodeWithTag("v2-reader-articles").assertExists()
        assertTrue(onAllNodesWithText("全部").fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("未读").assertExists()
        assertTrue(onAllNodesWithText("技术与生活").fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("长文阅读的排版实验").assertExists()
    }

    @Test
    fun theUnreadFilterNarrowsTheListInPlace() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithText("未读").performClick()
        waitForIdle()

        onNodeWithText("长文阅读的排版实验").assertExists()
        onNodeWithText("订阅列表里的信息密度").assertDoesNotExist()
        onNodeWithText("把刷新按钮放在拇指够得到的地方").assertExists()
    }

    @Test
    fun noSourcesShowsTheAddSourceEmptyStateAndSheet() = runComposeUiTest {
        setContent {
            Host(
                width = 1280.dp,
                height = 800.dp,
                initial = ReaderStateV2(sourcesLoaded = true, phase = ReaderPhaseV2.Ready),
            )
        }
        waitForIdle()

        onNodeWithText("还没有订阅源").assertExists()
        onNodeWithText("添加订阅源").performClick()
        waitForIdle()

        onNodeWithText("名称").assertExists()
        onNodeWithText("订阅地址").assertExists()
        onNodeWithText("类型").assertExists()
        onNodeWithText("RSS").assertExists()
    }

    @Test
    fun theFirstPageFailureRetriesFromTheErrorState() = runComposeUiTest {
        setContent {
            Host(
                width = 1280.dp,
                height = 800.dp,
                initial = ReaderStateV2(
                    sources = readerTestSources,
                    sourcesLoaded = true,
                    phase = ReaderPhaseV2.Error,
                    errorMessage = "离线",
                ),
            )
        }
        waitForIdle()

        onNodeWithText("加载订阅文章失败").assertExists()
        onNodeWithText("离线").assertExists()
        onNodeWithText("重试").performClick()
        waitForIdle()

        onNodeWithText("加载订阅文章失败").assertDoesNotExist()
    }

    @Test
    fun theDeleteConfirmSheetCanBeCancelled() = runComposeUiTest {
        setContent {
            Host(
                width = 1280.dp,
                height = 800.dp,
                initial = readerPreviewState().copy(pendingDeleteId = "src-tech"),
            )
        }
        waitForIdle()

        onNodeWithText("删除订阅源？").assertExists()
        onNodeWithText("取消").performClick()
        waitForIdle()

        onNodeWithText("删除订阅源？").assertDoesNotExist()
    }

    @Test
    fun phoneSourceChipReScopesTheList() = runComposeUiTest {
        setContent { Host(390.dp, 844.dp) }
        waitForIdle()

        // The chip row is composed before the article badges, so [0] is the chip.
        onAllNodesWithText("设计周刊")[0].performClick()
        waitForIdle()

        assertTrue(onAllNodesWithText("订阅列表里的信息密度").fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("长文阅读的排版实验").assertDoesNotExist()
    }

    @Test
    fun exportSheetShowsFormatAndPayloadField() = runComposeUiTest {
        setContent {
            Host(
                width = 1280.dp,
                height = 800.dp,
                initial = readerPreviewState().copy(
                    transfer = ReaderTransferV2(isImport = false),
                ),
            )
        }
        waitForIdle()

        onNodeWithText("导出订阅").assertExists()
        onNodeWithText("格式").assertExists()
        onNodeWithText("导出内容").assertExists()
        onNodeWithText("生成").assertExists()
        onNodeWithText("OPML").assertExists()
        onNodeWithText("JSON").assertExists()
    }
}
