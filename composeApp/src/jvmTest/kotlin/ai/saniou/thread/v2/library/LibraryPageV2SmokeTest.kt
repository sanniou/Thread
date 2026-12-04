package ai.saniou.thread.v2.library

import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class LibraryPageV2SmokeTest {

    private val fixture = libraryPreviewState()
    private val firstTitle = fixture.items.first().title

    /**
     * Stands in for the store: answers every `Load` from the fixture catalog so
     * the page's DB-filtered paging is visible without a coroutine-backed port.
     */
    @Composable
    private fun Host(width: Dp, height: Dp) {
        var state by remember { mutableStateOf(fixture) }
        V2TestTheme(width = width, height = height) {
            LibraryPageV2(
                state = state,
                onEvent = { event ->
                    val reduction = LibraryReducerV2.reduce(state, event)
                    state = reduction.state
                    reduction.effects.forEach { effect ->
                        if (effect is LibraryEffectV2.Load) state = applySmokePage(state, effect)
                    }
                },
            )
        }
    }

    private fun applySmokePage(state: LibraryStateV2, effect: LibraryEffectV2.Load): LibraryStateV2 {
        val query = effect.query
        val scoped = fixture.items.filter { item ->
            (query.type == LibraryTypeV2.All || item.type == query.type) &&
                (query.tags.isEmpty() || item.tags.any { it in query.tags }) &&
                (query.keyword.isBlank() || item.title.contains(query.keyword))
        }
        // The smoke port mints its own opaque token that names the next position;
        // the reducer and the page never parse it.
        val start = (query.anchor as? PageAnchor.After)
            ?.token?.value?.removePrefix(SmokeTokenPrefix)?.toIntOrNull()
            ?: 0
        val page = scoped.drop(start).take(2)
        val nextIndex = start + page.size
        return LibraryReducerV2.reduce(
            state,
            LibraryEventV2.Loaded(
                items = page,
                nextToken = if (nextIndex < scoped.size) {
                    PageToken("$SmokeTokenPrefix$nextIndex")
                } else {
                    null
                },
                append = effect.append,
                totalCount = scoped.size,
                typeCounts = LibraryTypeV2.concrete.mapNotNull { type ->
                    val count = fixture.items.count { it.type == type }
                    if (count == 0) null else type to count
                }.toMap(),
            ),
        ).state
    }

    private companion object {
        const val SmokeTokenPrefix = "smoke-at-"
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
    fun removeRequiresConfirmationThenDropsTheRowWithUndo() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithContentDescription("移除收藏")[0].performClick()
        onNodeWithText("移除收藏？").assertExists()
        onNodeWithText("取消").performClick()
        onAllNodesWithText(firstTitle)[0].assertExists()

        onAllNodesWithContentDescription("移除收藏")[0].performClick()
        onNodeWithText("移除").performClick()
        onNodeWithText(firstTitle).assertDoesNotExist()
        onNodeWithText("撤销").assertExists()

        onNodeWithText("撤销").performClick()
        onAllNodesWithText(firstTitle)[0].assertExists()
    }

    @Test
    fun typeChipReloadsTheDatabaseFilteredPage() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithText("笔记")[0].performClick()
        waitForIdle()
        onNodeWithText("笔记：阅读摘录").assertExists()
        onNodeWithText(firstTitle).assertDoesNotExist()
    }

    @Test
    fun clickingARowOpensTheStoredNoteDetail() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithText("笔记：阅读摘录")[0].performClick()
        waitForIdle()
        onNodeWithTag("v2-library-detail-sheet").assertExists()
        onNodeWithText("笔记：阅读摘录 的笔记正文").assertExists()
        onNodeWithText("本机收藏").assertExists()
        onAllNodesWithText("收藏时间")[0].assertExists()
    }

    @Test
    fun linkDetailShowsTheStoredPayloadAndCopiesIt() = runComposeUiTest {
        setContent { Host(1280.dp, 800.dp) }
        waitForIdle()
        onAllNodesWithText("链接收藏：Kotlin")[0].performClick()
        waitForIdle()
        onNodeWithText("https://example.test/l1").assertExists()
        onNodeWithText("关于 链接收藏：Kotlin 的描述").assertExists()
        onNodeWithText("复制链接").assertExists()
        onNodeWithText("打开链接").assertExists()
    }
}
