package ai.saniou.thread.v2.history

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.V2TestTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.time.Instant

/**
 * Compose smoke tests for the History page.
 *
 * The fake port answers every `Load` from a fixed catalog, so the page's own
 * loading, empty and row rendering are what is under test — not a coroutine-backed
 * store. The empty case is only asserted when the fake really returns nothing.
 */
@OptIn(ExperimentalTestApi::class)
class HistoryPageV2SmokeTest {

    private val rows = listOf(row("t1", "第一个帖子"), row("t2", "第二个帖子"))

    @Composable
    private fun Host(
        width: Dp = 1280.dp,
        height: Dp = 800.dp,
        initial: HistoryStateV2? = null,
        catalog: List<HistoryRowV2> = rows,
        readLaterAvailable: Boolean = false,
        onSaveForLater: (String) -> Unit = {},
    ) {
        // The page is stateless and never dispatches its own first load (the store
        // does), so the fake starts in the state a real first page would produce.
        var state by remember {
            mutableStateOf(
                initial ?: HistoryStateV2(
                    items = catalog,
                    phase = HistoryPhaseV2.Ready,
                    totalItems = catalog.size,
                    readLaterAvailable = readLaterAvailable,
                ),
            )
        }
        V2TestTheme(width = width, height = height) {
            HistoryPageV2(
                state = state,
                onEvent = { event ->
                    val reduction = HistoryReducerV2.reduce(state, event)
                    state = reduction.state
                    reduction.effects.forEach { effect ->
                        when (effect) {
                            is HistoryEffectV2.Load -> {
                                state = HistoryReducerV2.reduce(
                                    state,
                                    HistoryEventV2.Loaded(
                                        items = catalog,
                                        nextToken = null,
                                        append = effect.append,
                                        totalItems = catalog.size,
                                    ),
                                ).state
                            }

                            is HistoryEffectV2.SaveForLater -> onSaveForLater(effect.row.id)
                            else -> Unit
                        }
                    }
                },
            )
        }
    }

    @Test
    fun rendersEveryRowFromTheFake() = runComposeUiTest {
        setContent { Host() }
        waitForIdle()
        onNodeWithTag(HISTORY_PAGE_TAG).assertExists()
        onNodeWithText("历史").assertExists()
        onAllNodesWithText("第一个帖子")[0].assertExists()
        onAllNodesWithText("第二个帖子")[0].assertExists()
    }

    @Test
    fun emptyStateAppearsOnlyWhenTheFakeReturnsNothing() = runComposeUiTest {
        setContent { Host(catalog = emptyList()) }
        waitForIdle()
        onNodeWithText("还没有内容").assertExists()
        onNodeWithText("第一个帖子").assertDoesNotExist()
    }

    @Test
    fun rowsRenderOnPhoneGeometryToo() = runComposeUiTest {
        setContent { Host(width = 390.dp, height = 844.dp) }
        waitForIdle()
        onAllNodesWithText("第一个帖子")[0].assertExists()
    }

    @Test
    fun filterChipSwitchesTheQueryAndShowsFilteredEmpty() = runComposeUiTest {
        setContent {
            var state by remember {
                mutableStateOf(
                    HistoryStateV2(
                        items = rows,
                        phase = HistoryPhaseV2.Ready,
                        totalItems = rows.size,
                    ),
                )
            }
            V2TestTheme(width = 1280.dp, height = 800.dp) {
                HistoryPageV2(
                    state = state,
                    onEvent = { event ->
                        val reduction = HistoryReducerV2.reduce(state, event)
                        state = reduction.state
                        reduction.effects.forEach { effect ->
                            if (effect is HistoryEffectV2.Load) {
                                // The fake has posts only, so the 文章 chip is
                                // genuinely empty rather than filtered in memory.
                                val page = if (effect.query.filter == HistoryFilterV2.Articles) {
                                    emptyList()
                                } else {
                                    rows
                                }
                                state = HistoryReducerV2.reduce(
                                    state,
                                    HistoryEventV2.Loaded(items = page, totalItems = page.size),
                                ).state
                            }
                        }
                    },
                )
            }
        }
        waitForIdle()
        onAllNodesWithText("文章")[0].performClick()
        waitForIdle()
        onNodeWithText("没有符合筛选的条目").assertExists()
        onNodeWithText("查看全部").performClick()
        waitForIdle()
        onAllNodesWithText("第一个帖子")[0].assertExists()
    }

    @Test
    fun clearHistoryIsConfirmedBeforeAnythingIsCleared() = runComposeUiTest {
        setContent { Host() }
        waitForIdle()
        onNodeWithText("清空历史").performClick()
        onNodeWithText("清空历史？").assertExists()
        onNodeWithText("取消").performClick()
        onAllNodesWithText("第一个帖子")[0].assertExists()
    }

    @Test
    fun removeOneOffersTheConfirmationAndKeepsTheRowOnCancel() = runComposeUiTest {
        setContent { Host() }
        waitForIdle()
        onAllNodesWithContentDescription("移除这条历史")[0].performClick()
        onNodeWithText("移除这条历史？").assertExists()
        onNodeWithText("取消").performClick()
        onAllNodesWithText("第一个帖子")[0].assertExists()
    }

    @Test
    fun readLaterActionIsAbsentWhenNoWriterIsBound() = runComposeUiTest {
        setContent { Host() }
        waitForIdle()
        // No writer => no button. A control that cannot write must not render.
        onAllNodesWithContentDescription("稍后读").assertCountEquals(0)
    }

    @Test
    fun readLaterActionWritesOnceWhenAWriterIsBound() = runComposeUiTest {
        var saved = mutableListOf<String>()
        setContent {
            Host(
                readLaterAvailable = true,
                onSaveForLater = { id -> saved += id },
            )
        }
        waitForIdle()
        onAllNodesWithContentDescription("稍后读")[0].performClick()
        waitForIdle()
        // The fake port does not dispatch SavedForLater, so the row still offers the
        // action; what matters is that the page emitted exactly one write request.
        kotlin.test.assertEquals(1, saved.size)
    }

    private fun row(id: String, title: String): HistoryRowV2 = HistoryRowV2(
        item = HistoryPost(
            post = Topic(
                id = id,
                channelId = "4",
                channelName = "Channel",
                title = title,
                content = "content",
                summary = "summary",
                author = Author(id = "author", name = "Author"),
                createdAt = Instant.fromEpochMilliseconds(1),
                commentCount = 0,
                sourceId = "nmb",
                sourceName = "nmb",
                sourceUrl = "https://forum.test/t/$id",
            ),
            accessTime = Instant.fromEpochMilliseconds(1_000),
            historyId = id.removePrefix("t").toLong(),
        ),
        title = title,
        sourceName = "nmb",
        relativeLabel = "1 小时前",
        absoluteLabel = "2026-12-05 10:00",
        unread = true,
    )

    @Suppress("unused")
    private fun token(value: String) = PageToken(value)
}
