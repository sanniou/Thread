package ai.saniou.thread.feature

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadWindowGeometry
import ai.saniou.thread.domain.model.activity.ActivityDeepLink
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.feature.home.WorkbenchActivityItem
import ai.saniou.thread.feature.home.WorkbenchHomeContent
import ai.saniou.thread.feature.home.WorkbenchHomePage
import ai.saniou.thread.feature.home.WorkbenchHomeUiState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Activity rows expose only actions the repositories actually support: the real
 * retry request, the repository deep link, and the clear-completed writer. A topic
 * draft the composer cannot restore is labelled 只读 instead of offering a click.
 */
@OptIn(ExperimentalTestApi::class)
class WorkbenchHomeActivityTest {

    @Test
    fun retryUsesTheRepositoryRequestAndRowClickUsesItsDeepLink() = runComposeUiTest {
        val item = WorkbenchActivityItem(
            id = "source:discourse:linux.do",
            title = "linux.do 刷新失败",
            meta = "linux.do · 3 分钟前",
            source = ThreadSource.Discourse,
            state = ActivityState.FAILED,
            primaryAction = ProductActionRequest(
                ProductActionType.REFRESH_SOURCE,
                sourceId = "linux.do",
            ),
            deepLink = ActivityDeepLink(
                WorkspaceDestination.OPERATIONS,
                sourceId = "linux.do",
            ),
        )
        val actions = mutableListOf<ProductActionRequest>()
        val opened = mutableListOf<String>()
        val state = WorkbenchHomeUiState(
            loading = false,
            content = WorkbenchHomeContent(activity = listOf(item)),
        )

        setContent {
            WorkbenchTestTheme(ThreadWindowGeometry.Desktop) {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchHomePage(
                        state = state,
                        onActivity = { opened += it.id },
                        onActivityAction = { actions += it },
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithTag("home-row-activity:source:discourse:linux.do").performClick()
        assertEquals(listOf("source:discourse:linux.do"), opened)

        onNodeWithText("重试").performClick()
        assertEquals(ProductActionType.REFRESH_SOURCE, actions.single().type)
        assertEquals("linux.do", actions.single().sourceId)
    }

    @Test
    fun completedRowsOfferTheRealClearAction() = runComposeUiTest {
        var cleared = 0
        val state = WorkbenchHomeUiState(
            loading = false,
            content = WorkbenchHomeContent(
                activity = listOf(
                    WorkbenchActivityItem(
                        id = "action:1",
                        title = "刷新完成",
                        meta = "刚刚",
                        source = ThreadSource.Discourse,
                        state = ActivityState.COMPLETED,
                        deepLink = ActivityDeepLink(WorkspaceDestination.SETTINGS),
                    ),
                ),
            ),
        )

        setContent {
            WorkbenchTestTheme(ThreadWindowGeometry.Desktop) {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchHomePage(
                        state = state,
                        onClearCompletedActivities = { cleared += 1 },
                    )
                }
            }
        }
        waitForIdle()

        onNodeWithText("清理已完成").performClick()
        assertEquals(1, cleared)
    }

    @Test
    fun anUnsupportedTopicDraftIsReadOnlyInsteadOfADeadClick() = runComposeUiTest {
        val state = WorkbenchHomeUiState(
            loading = false,
            content = WorkbenchHomeContent(
                activity = listOf(
                    WorkbenchActivityItem(
                        id = "draft:1",
                        title = "继续回复",
                        meta = "3 分钟前",
                        source = ThreadSource.Tieba,
                        state = ActivityState.READY,
                        deepLink = ActivityDeepLink(
                            WorkspaceDestination.FORUM,
                            sourceId = "tieba",
                            contentId = "42",
                            draftKey = PostDraftKey("tieba", PostDraftTargetKind.TOPIC, "42"),
                        ),
                    ),
                ),
            ),
        )

        setContent {
            WorkbenchTestTheme(ThreadWindowGeometry.Desktop) {
                Box(Modifier.size(1280.dp, 800.dp)) {
                    WorkbenchHomePage(state = state)
                }
            }
        }
        waitForIdle()

        onNodeWithText("只读").assertExists()
        assertTrue(
            state.content.activity.single().canOpen.not(),
            "a TOPIC draft is not openable by the composer",
        )
    }
}
