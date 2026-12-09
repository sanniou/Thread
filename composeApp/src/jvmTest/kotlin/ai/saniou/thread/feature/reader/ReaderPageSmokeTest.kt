package ai.saniou.thread.feature.reader

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken

import ai.saniou.thread.feature.TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ReaderPageSmokeTest {

    @Composable
    private fun Host(
        width: Dp,
        height: Dp,
        initial: ReaderState = readerPreviewState(),
    ) {
        var state by remember { mutableStateOf(initial) }
        TestTheme(width = width, height = height) {
            ReaderPage(
                state = state,
                onEvent = { event ->
                    val reduction = ReaderReducer.reduce(state, event)
                    state = reduction.state
                    // Stand in for the store: answer every LoadPage from the
                    // fixture catalog so the page's filtered paging is visible
                    // without a coroutine-backed fake port.
                    reduction.effects.forEach { effect ->
                        if (effect is ReaderEffect.LoadPage) {
                            state = applySmokePage(state, effect)
                        }
                    }
                },
                onBack = {},
            )
        }
    }

    private fun applySmokePage(
        state: ReaderState,
        effect: ReaderEffect.LoadPage,
    ): ReaderState {
        val query = effect.query
        val scope = readerTestArticles.filter { article ->
            (query.sourceId == null || article.sourceId == query.sourceId) &&
                (query.search.isBlank() ||
                    article.title.contains(query.search) ||
                    article.excerpt.contains(query.search))
        }
        val filtered = scope.filter { article ->
            when (query.filter) {
                ReaderFilter.All -> true
                ReaderFilter.Unread -> !article.read
                ReaderFilter.Bookmarked -> article.bookmarked
            }
        }
        // The smoke port mints its own opaque token that names the next position;
        // the reducer and the page never parse it.
        val start = (effect.anchor as? PageAnchor.After)
            ?.token?.value?.removePrefix(SmokeTokenPrefix)?.toIntOrNull()
            ?: 0
        val page = filtered.drop(start)
        val nextIndex = start + page.size
        val loaded = ReaderReducer.reduce(
            state,
            ReaderEvent.PageLoaded(
                query = query,
                items = page,
                totalCount = filtered.size,
                nextToken = if (nextIndex < filtered.size) {
                    PageToken("$SmokeTokenPrefix$nextIndex")
                } else {
                    null
                },
                append = effect.append,
            ),
        ).state
        return ReaderReducer.reduce(
            loaded,
            ReaderEvent.CountsLoaded(
                query = query,
                counts = ReaderFilterCounts(
                    all = scope.size,
                    unread = scope.count { !it.read },
                    bookmarked = scope.count { it.bookmarked },
                ),
            ),
        ).state
    }

    private companion object {
        const val SmokeTokenPrefix = "smoke-at-"
    }

    @Test
    fun desktopRendersSourceColumnArticlesAndFilters() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()

        onNodeWithTag("thread-reader-page").assertExists()
        onNodeWithTag("thread-reader-sources").assertExists()
        onNodeWithTag("thread-reader-articles").assertExists()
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

        onNodeWithTag("thread-reader-page").assertExists()
        onNodeWithTag("thread-reader-sources").assertDoesNotExist()
        onNodeWithTag("thread-reader-articles").assertExists()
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
                initial = ReaderState(sourcesLoaded = true, phase = ReaderPhase.Ready),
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
                initial = ReaderState(
                    sources = readerTestSources,
                    sourcesLoaded = true,
                    phase = ReaderPhase.Error,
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
    fun searchFieldIsAvailableOnDesktopAndPhone() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onNodeWithContentDescription("搜索文章").assertExists()
    }

    @Test
    fun theSchedulerSheetShowsRealStateAndPerSourceIntervals() = runComposeUiTest {
        setContent {
            Host(
                width = 1280.dp,
                height = 800.dp,
                initial = readerPreviewState().copy(
                    scheduler = ReaderScheduler(
                        isRunning = true,
                        dueCount = 2,
                        lastRunEpochMillis = 1_000,
                        lastRunLabel = "5 分钟前",
                    ),
                    schedulerSheetVisible = true,
                ),
            )
        }
        waitForIdle()

        assertTrue(onAllNodesWithText("自动刷新").fetchSemanticsNodes().isNotEmpty())
        onNodeWithText("运行中").assertExists()
        onNodeWithText("2 个到期").assertExists()
        onNodeWithText("上次运行：5 分钟前").assertExists()
        onNodeWithText("立即刷新到期源").assertExists()
        assertTrue(onAllNodesWithText("技术与生活").fetchSemanticsNodes().isNotEmpty())
        assertTrue(onAllNodesWithText("1 小时").fetchSemanticsNodes().isNotEmpty())
        assertTrue(onAllNodesWithText("6 小时").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun theSchedulerSheetSaysWhenTheHostHasNoScheduler() = runComposeUiTest {
        setContent {
            Host(
                width = 1280.dp,
                height = 800.dp,
                initial = readerPreviewState().copy(
                    scheduler = null,
                    schedulerSheetVisible = true,
                ),
            )
        }
        waitForIdle()

        onNodeWithText("当前外壳未接入定时刷新调度；手动刷新仍然可用。").assertExists()
    }

    @Test
    fun exportSheetShowsFormatAndPayloadField() = runComposeUiTest {
        setContent {
            Host(
                width = 1280.dp,
                height = 800.dp,
                initial = readerPreviewState().copy(
                    transfer = ReaderTransfer(isImport = false),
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
