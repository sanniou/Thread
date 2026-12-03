package ai.saniou.thread.v2.thread

import ai.saniou.thread.v2.V2TestTheme
import ai.saniou.thread.v2.preview.previewThreadState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The report sheet is a page-level overlay: it renders real server reasons and
 * only the chosen one reaches the submit callback.
 */
@OptIn(ExperimentalTestApi::class)
class ThreadReportDialogV2SmokeTest {

    @Test
    fun reportSheetShowsReasonsAndSubmitsTheChosenOne() = runComposeUiTest {
        val post = previewThreadState().posts.last()
        var submitted: Pair<Int, String>? = null
        setContent {
            V2TestTheme(width = 392.dp, height = 844.dp) {
                ThreadReportDialogV2(
                    post = post,
                    reasons = listOf(
                        ReportReasonV2(id = 7, label = "垃圾内容"),
                        ReportReasonV2(id = 8, label = "其他"),
                    ),
                    loading = false,
                    error = null,
                    onDismiss = {},
                    onSubmit = { reasonId, message ->
                        if (reasonId != null) submitted = reasonId to message
                    },
                )
            }
        }
        waitForIdle()

        onNodeWithText("垃圾内容").assertIsDisplayed()
        onNodeWithText("其他").performClick()
        onNodeWithText("提交举报").performClick()

        assertEquals(8 to "", submitted)
    }

    @Test
    fun reasonRequiringAMessageBlocksSubmitUntilItIsWritten() = runComposeUiTest {
        val post = previewThreadState().posts.last()
        var submitted: Pair<Int, String>? = null
        setContent {
            V2TestTheme(width = 392.dp, height = 844.dp) {
                ThreadReportDialogV2(
                    post = post,
                    reasons = listOf(
                        ReportReasonV2(id = 9, label = "侵权", requiresMessage = true),
                    ),
                    loading = false,
                    error = null,
                    onDismiss = {},
                    onSubmit = { reasonId, message ->
                        if (reasonId != null) submitted = reasonId to message
                    },
                )
            }
        }
        waitForIdle()

        onNodeWithText("提交举报").assertIsNotEnabled()
        onNode(hasSetTextAction()).performTextInput("侵权链接")
        onNodeWithText("提交举报").performClick()

        assertEquals(9 to "侵权链接", submitted)
    }

    @Test
    fun reportSheetSubmitsWithoutReasonsWhenTheSourceOffersNone() = runComposeUiTest {
        val post = previewThreadState().posts.last()
        var submitted = false
        setContent {
            V2TestTheme(width = 392.dp, height = 844.dp) {
                ThreadReportDialogV2(
                    post = post,
                    reasons = emptyList(),
                    loading = false,
                    error = null,
                    onDismiss = {},
                    onSubmit = { _, _ -> submitted = true },
                )
            }
        }
        waitForIdle()

        onNodeWithText("提交举报").performClick()

        assertEquals(true, submitted)
    }
}
