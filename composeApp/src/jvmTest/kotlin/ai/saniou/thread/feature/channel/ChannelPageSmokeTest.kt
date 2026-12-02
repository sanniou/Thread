package ai.saniou.thread.feature.channel

import ai.saniou.forum.workflow.home.ChannelPage
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.PageTestSourceRepository
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import org.kodein.di.DI
import org.kodein.di.bindProvider

// Mirrors EMPTY_STATE_TAG / ADD_SOURCE_ACTION_TAG (feature-forum internal seam).
private const val EMPTY_STATE_TAG = "channel-empty-state"
private const val ADD_SOURCE_TAG = "channel-empty-add-source"

/** Page smoke coverage for [ChannelPage] in the workspace-empty configuration. */
@OptIn(ExperimentalTestApi::class)
class ChannelPageSmokeTest {

    @Test
    fun emptyWorkspaceRendersTheEmptyStateAndOpensTheSourceManager() =
        runComposeUiTest {
            val di: DI = testAppDi {
                bindProvider<SourceRepository>(overrides = true) {
                    PageTestSourceRepository(emptyList())
                }
            }
            setContent {
                PageTestHost(di = di, page = ChannelPage())
            }
            // The drawer keeps a skeleton animation mounted, so wait on the real state node
            // instead of requiring the whole tree to become idle.
            waitUntil(timeoutMillis = 10_000) {
                onAllNodes(hasTestTag(EMPTY_STATE_TAG)).fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag(EMPTY_STATE_TAG).assertIsDisplayed()

            // Add source is a navigator push from the empty state (not a coroutine effect),
            // so it is the stable interaction seam for this page smoke.
            onNodeWithTag(ADD_SOURCE_TAG).performClick()
            waitUntil(timeoutMillis = 10_000) {
                onAllNodesWithText("Linux.do").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Linux.do").assertIsDisplayed()
        }
}
