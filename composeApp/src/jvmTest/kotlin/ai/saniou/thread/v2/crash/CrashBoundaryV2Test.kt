package ai.saniou.thread.v2.crash

import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import ai.saniou.thread.v2.V2TestTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CrashReducerV2Test {

    @Test
    fun aCaughtErrorShowsTheFallbackAndCounts() {
        val state = CrashReducerV2.reduce(
            CrashStateV2(),
            CrashEventV2.Caught(IllegalStateException("slot table exploded")),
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
        assertEquals("IllegalStateException: first line", error.describeCrashV2())
    }

    @Test
    fun anErrorWithoutAMessageStillNamesItsClass() {
        assertEquals("IllegalStateException", IllegalStateException().describeCrashV2())
    }

    @Test
    fun retryClearsTheReportAndRecomposes() {
        val crashed = CrashReducerV2.reduce(
            CrashStateV2(),
            CrashEventV2.Caught(RuntimeException("boom")),
        )
        val retried = CrashReducerV2.reduce(crashed, CrashEventV2.Retry)
        assertFalse(retried.fallbackVisible)
        assertNull(retried.report)
        // The count is kept: it is what re-keys the retried subtree.
        assertEquals(1, retried.caughtCount)
    }

    @Test
    fun twoCrashesProduceTwoDistinctReportIds() {
        var state = CrashReducerV2.reduce(CrashStateV2(), CrashEventV2.Caught(RuntimeException("a")))
        val first = assertNotNull(state.report).id
        state = CrashReducerV2.reduce(state, CrashEventV2.Retry)
        state = CrashReducerV2.reduce(state, CrashEventV2.Caught(RuntimeException("b")))
        assertEquals(first + 1, assertNotNull(state.report).id)
        assertEquals(2, state.caughtCount)
    }
}

@OptIn(ExperimentalTestApi::class)
class CrashBoundaryV2Test {

    @Test
    fun theContentRendersWhileNoCrashWasReported() = runComposeUiTest {
        val holder = CrashStateHolderV2()
        setContent {
            V2TestTheme {
                CrashBoundaryV2(holder = holder) {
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
        val holder = CrashStateHolderV2()
        setContent {
            V2TestTheme {
                CrashBoundaryV2(holder = holder) {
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
        val holder = CrashStateHolderV2()
        setContent {
            V2TestTheme {
                CrashBoundaryV2(holder = holder) {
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
        val holder = CrashStateHolderV2()
        setContent {
            V2TestTheme {
                CrashBoundaryV2(holder = holder) {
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
