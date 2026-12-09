package ai.saniou.thread.feature.crash

import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import ai.saniou.thread.feature.TestTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CrashReducerTest {

    @Test
    fun aCaughtErrorShowsTheFallbackAndCounts() {
        val state = CrashReducer.reduce(
            CrashState(),
            CrashEvent.Caught(IllegalStateException("slot table exploded")),
        )
        assertTrue(state.fallbackVisible)
        assertEquals(1, state.caughtCount)
        val report = assertNotNull(state.report)
        assertEquals("IllegalStateException: slot table exploded", report.summary)
        assertEquals("slot table exploded", report.detail)
    }

    @Test
    fun theSummaryUsesTheClassSimpleNameAndTheFirstMessageLineOnly() {
        val error = IllegalStateException("first line\nsecond line")
        assertEquals("IllegalStateException: first line", error.describeCrash())
    }

    @Test
    fun anErrorWithoutAMessageStillNamesItsClass() {
        assertEquals("IllegalStateException", IllegalStateException().describeCrash())
    }

    @Test
    fun retryClearsTheReportAndRecomposes() {
        val crashed = CrashReducer.reduce(
            CrashState(),
            CrashEvent.Caught(RuntimeException("boom")),
        )
        val retried = CrashReducer.reduce(crashed, CrashEvent.Retry)
        assertFalse(retried.fallbackVisible)
        assertNull(retried.report)
        // The count is kept: it is what re-keys the retried subtree.
        assertEquals(1, retried.caughtCount)
    }

    @Test
    fun twoCrashesProduceTwoDistinctReportIds() {
        var state = CrashReducer.reduce(CrashState(), CrashEvent.Caught(RuntimeException("a")))
        val first = assertNotNull(state.report).id
        state = CrashReducer.reduce(state, CrashEvent.Retry)
        state = CrashReducer.reduce(state, CrashEvent.Caught(RuntimeException("b")))
        assertEquals(first + 1, assertNotNull(state.report).id)
        assertEquals(2, state.caughtCount)
    }
}

@OptIn(ExperimentalTestApi::class)
class CrashBoundaryTest {

    @Test
    fun theContentRendersWhileNoCrashWasReported() = runComposeUiTest {
        val holder = CrashStateHolder()
        setContent {
            TestTheme {
                CrashBoundary(holder = holder) {
                    Text(text = "工作台", modifier = Modifier.testTag("content"))
                }
            }
        }
        waitForIdle()
        onNodeWithTag("content").assertExists()
        onNodeWithTag(CRASH_FALLBACK_TAG).assertDoesNotExist()
    }

    @Test
    fun aReportedCrashReplacesTheContentWithTheFallback() = runComposeUiTest {
        val holder = CrashStateHolder()
        setContent {
            TestTheme {
                CrashBoundary(holder = holder) {
                    Text(text = "工作台", modifier = Modifier.testTag("content"))
                }
            }
        }
        waitForIdle()
        holder.report(IllegalStateException("渲染失败"))
        waitForIdle()

        onNodeWithTag(CRASH_FALLBACK_TAG).assertExists()
        onNodeWithTag("content").assertDoesNotExist()
        // The real message is shown, not a placeholder.
        onNodeWithText("IllegalStateException: 渲染失败").assertExists()
    }

    @Test
    fun theRetryButtonClearsTheFallbackAndTheContentRecomposes() = runComposeUiTest {
        val holder = CrashStateHolder()
        setContent {
            TestTheme {
                CrashBoundary(holder = holder) {
                    Text(text = "工作台", modifier = Modifier.testTag("content"))
                }
            }
        }
        waitForIdle()
        holder.report(IllegalStateException("渲染失败"))
        waitForIdle()
        onNodeWithTag(CRASH_FALLBACK_TAG).assertExists()

        onNodeWithTag(CRASH_FALLBACK_RETRY_TAG).performClick()
        waitForIdle()

        onNodeWithTag("content").assertExists()
        onNodeWithTag(CRASH_FALLBACK_TAG).assertDoesNotExist()
        assertEquals(1, holder.state.value.caughtCount)
    }

    @Test
    fun theFallbackOffersNoReportUploadButtonBecauseNothingUploadsOne() = runComposeUiTest {
        val holder = CrashStateHolder()
        setContent {
            TestTheme {
                CrashBoundary(holder = holder) {
                    Text("工作台")
                }
            }
        }
        waitForIdle()
        holder.report(IllegalStateException("渲染失败"))
        waitForIdle()

        onNodeWithText("发送报告").assertDoesNotExist()
        onNodeWithText("重试").assertExists()
    }
}
