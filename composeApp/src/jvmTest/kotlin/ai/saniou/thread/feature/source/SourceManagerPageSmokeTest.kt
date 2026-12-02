package ai.saniou.thread.feature.source

import ai.saniou.forum.workflow.source.SourceManagerPage
import ai.saniou.thread.feature.PageTestHost
import ai.saniou.thread.feature.testAppDi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import org.kodein.di.DI

// Mirrors SourceManagerPage.ADD_ACTION_TAG (feature-forum internal seam).
private const val ADD_ACTION_TAG = "source-manager-add"

/** Rendered smoke coverage for [SourceManagerPage] against the real in-memory catalog. */
@OptIn(ExperimentalTestApi::class)
class SourceManagerPageSmokeTest {

    @Test
    fun rendersSeededDescriptorsAndOpensTheEditor() = runComposeUiTest {
        val di: DI = testAppDi()
        setContent {
            PageTestHost(di = di, page = SourceManagerPage())
        }
        waitForIdle()

        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Linux.do").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Linux.do").assertIsDisplayed()

        onNodeWithTag(ADD_ACTION_TAG).performClick()
        waitUntil(timeoutMillis = 10_000) {
            onAllNodesWithText("Base URL").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Base URL").assertIsDisplayed()
    }
}
