package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.preview.PreviewTiebaCapabilities
import ai.saniou.thread.v2.preview.previewThreadState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 楼中楼 smoke: the reading page must offer a real server read, not just expand the preview.
 *
 * The defect this guards is a visible one — a Tieba thread whose header says "全部回复 660"
 * rendered only the ≤4 inline preview rows, and the "查看全部" button never asked the server.
 * These tests assert the *event* the button emits, so a future change that quietly reverts to
 * preview-only expansion fails here instead of on a device.
 */
@OptIn(ExperimentalTestApi::class)
class NestedRepliesSmokeTest {

    private fun stateWithParent(
        nestedTotal: Int,
        previewCount: Int = 2,
        nestedPages: Map<String, NestedRepliesStateV2> = emptyMap(),
        nestedTotalKnown: Boolean = true,
    ): ThreadStateV2 {
        val base = previewThreadState(PreviewTiebaCapabilities)
        // A short body keeps the 楼中楼 block inside the 768px test surface: the assertions are
        // about the nested section, not about scrolling a long post.
        val parent = base.posts.first().copy(
            id = "r-nested",
            kind = PostKindV2.Reply,
            floor = 7,
            body = "楼中楼测试",
            images = emptyList(),
            quote = null,
            poll = null,
            media = emptyList(),
            nestedTotal = nestedTotal,
            nestedTotalKnown = nestedTotalKnown,
            nestedReplies = List(previewCount) { index ->
                ThreadNestedReplyV2("p$index", "预览用户", "预览楼中楼 $index")
            },
        )
        return base.copy(
            posts = listOf(parent),
            nestedPages = nestedPages,
        )
    }

    @Composable
    private fun Host(state: ThreadStateV2, events: MutableList<ThreadEventV2>) {
        V2TestTheme(width = 900.dp, height = 1400.dp) {
            Box(Modifier.fillMaxSize()) {
                ThreadPageV2(state = state, onEvent = { events += it })
            }
        }
    }

    @Test
    fun theFirstRequestAsksTheServerInsteadOfOnlyExpandingThePreview() = runComposeUiTest {
        val events = mutableListOf<ThreadEventV2>()
        setContent { Host(stateWithParent(nestedTotal = 40), events) }
        waitForIdle()

        onNodeWithText("查看全部 40 条回复").assertIsDisplayed().performClick()
        waitForIdle()

        assertEquals(
            listOf<ThreadEventV2>(ThreadEventV2.LoadNestedReplies("r-nested")),
            events,
        )
    }

    @Test
    fun aLoadedPageRendersTheServerRowsAndOffersMoreOnlyWithAServerCursor() = runComposeUiTest {
        val events = mutableListOf<ThreadEventV2>()
        val state = stateWithParent(
            nestedTotal = 40,
            nestedPages = mapOf(
                "r-nested" to NestedRepliesStateV2(
                    replies = listOf(
                        ThreadNestedReplyV2("s1", "服务端用户", "服务端楼中楼一"),
                        ThreadNestedReplyV2("s2", "服务端用户", "服务端楼中楼二"),
                        ThreadNestedReplyV2("s3", "服务端用户", "服务端楼中楼三"),
                    ),
                    nextCursor = "subcomment:page:2",
                ),
            ),
        )
        setContent { Host(state, events) }
        waitForIdle()

        // The server page replaces the preview, so a preview row must not survive next to it.
        onNodeWithText("服务端楼中楼一").assertIsDisplayed()
        onNodeWithText("服务端楼中楼三").assertIsDisplayed()
        onNodeWithText("预览楼中楼 0").assertDoesNotExist()

        onNodeWithText("加载更多回复").assertIsDisplayed().performClick()
        waitForIdle()

        assertEquals(listOf<ThreadEventV2>(ThreadEventV2.LoadNestedReplies("r-nested")), events)
    }

    @Test
    fun aPageWithoutANextCursorShowsNoLoadMore() = runComposeUiTest {
        val state = stateWithParent(
            nestedTotal = 40,
            nestedPages = mapOf(
                "r-nested" to NestedRepliesStateV2(
                    replies = listOf(ThreadNestedReplyV2("s1", "服务端用户", "唯一一条")),
                    nextCursor = null,
                ),
            ),
        )
        setContent { Host(state, mutableListOf()) }
        waitForIdle()

        onNodeWithText("唯一一条").assertIsDisplayed()
        onNodeWithText("加载更多回复").assertDoesNotExist()
        onNodeWithText("查看全部 40 条回复").assertDoesNotExist()
    }

    @Test
    fun aFailureKeepsThePreviewAndOffersRetry() = runComposeUiTest {
        val events = mutableListOf<ThreadEventV2>()
        val state = stateWithParent(
            nestedTotal = 40,
            nestedPages = mapOf(
                "r-nested" to NestedRepliesStateV2(error = "该来源未接入楼中楼"),
            ),
        )
        setContent { Host(state, events) }
        waitForIdle()

        onNodeWithText("该来源未接入楼中楼").assertIsDisplayed()
        onNodeWithText("预览楼中楼 0").assertIsDisplayed()

        onNodeWithText("重试").assertIsDisplayed().performClick()
        waitForIdle()

        assertTrue(events.any { it == ThreadEventV2.LoadNestedReplies("r-nested") })
    }

    @Test
    fun anUnknownServerTotalNeverPrintsThePreviewLengthAsATotal() = runComposeUiTest {
        // Tieba caps the preview at 4 rows. When it withholds `sub_post_number`, those four
        // rows are not "four replies"; the action must drop the number instead of inventing it.
        val state = stateWithParent(
            nestedTotal = 0,
            previewCount = 4,
            nestedTotalKnown = false,
        )
        setContent { Host(state, mutableListOf()) }
        waitForIdle()

        onNodeWithText("查看楼中楼").assertIsDisplayed()
        onNodeWithText("查看全部 4 条回复").assertDoesNotExist()
        onNodeWithText("展开 0 条回复").assertDoesNotExist()
    }

    @Test
    fun aSourceWithoutSubCommentsNeverShowsTheServerAction() = runComposeUiTest {
        // `previewThreadState` defaults to Tieba capabilities; a source without 楼中楼 has
        // `showsNestedReplies == false`, so neither the preview nor the button may render.
        val base = stateWithParent(nestedTotal = 40)
        val state = base.copy(dialect = threadDialectV2(ai.saniou.thread.domain.model.SourceCapabilities()))
        setContent { Host(state, mutableListOf()) }
        waitForIdle()

        onNodeWithText("查看全部 40 条回复").assertDoesNotExist()
        onNodeWithText("展开 40 条回复").assertDoesNotExist()
    }
}
