package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.v2.preview.previewHeader
import ai.saniou.thread.v2.preview.previewPosts
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test

/**
 * 阅读 -> 楼中楼 defaults are consumed by the real tree surface: a default-expanded
 * topic seeds the roots page, and with auto-load off the node waits for the
 * reader's explicit 读取回复 instead of firing a request.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadTreePreferencesV2Test {

    private val root = NestedNodeV2(
        postId = "n1",
        postNumber = 2,
        depth = 0,
        authorName = "alice",
        timeLabel = "1 小时前",
        body = "根节点正文",
        childCount = 2,
    )

    private fun discourseTree(): ThreadStateV2 = ThreadStateV2(
        header = previewHeader(PreviewDiscourseCapabilities),
        dialect = threadDialectV2(PreviewDiscourseCapabilities),
        posts = previewPosts(),
        phase = ThreadPhaseV2.Ready,
        viewMode = ThreadViewModeV2.Tree,
        nestedTree = NestedTreeStateV2(roots = listOf(root)),
    )

    @Test
    fun defaultExpandedWithManualLoadShowsTheReadRepliesRow() = runComposeUiTest {
        setContent {
            TreeHost(
                preferences = NestedTreePreferencesV2(
                    defaultExpanded = true,
                    autoLoadChildren = false,
                ),
            )
        }
        waitForIdle()

        // The roots page was seeded open, but no request fired: the row is the request.
        onNodeWithText("读取回复").assertExists()

        onNodeWithText("读取回复").performClick()
        waitForIdle()
        onNodeWithText("加载子回复…").assertExists()
    }

    @Test
    fun defaultExpandedWithAutoLoadRequestsImmediately() = runComposeUiTest {
        setContent {
            TreeHost(
                preferences = NestedTreePreferencesV2(
                    defaultExpanded = true,
                    autoLoadChildren = true,
                ),
            )
        }
        waitForIdle()

        onNodeWithText("加载子回复…").assertExists()
    }

    @Test
    fun collapsedOnEntryExpandsWithTheManualLoadRule() = runComposeUiTest {
        setContent {
            TreeHost(
                preferences = NestedTreePreferencesV2(
                    defaultExpanded = false,
                    autoLoadChildren = false,
                ),
            )
        }
        waitForIdle()

        onNodeWithText("读取回复").assertDoesNotExist()
        onNodeWithText("展开 2 条").performClick()
        waitForIdle()
        onNodeWithText("读取回复").assertExists()
    }

    @androidx.compose.runtime.Composable
    private fun TreeHost(preferences: NestedTreePreferencesV2) {
        var state by remember { mutableStateOf(discourseTree()) }
        V2TestTheme {
            CompositionLocalProvider(LocalNestedTreePreferencesV2 provides preferences) {
                ThreadTreeV2(
                    state = state,
                    listState = rememberLazyListState(),
                    onEvent = { event ->
                        state = ThreadReducerV2.reduce(state, event).state
                    },
                )
            }
        }
    }
}
