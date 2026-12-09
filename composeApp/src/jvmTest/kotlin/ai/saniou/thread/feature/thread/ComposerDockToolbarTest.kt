package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.previewHeader
import ai.saniou.thread.feature.preview.previewPosts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import ai.saniou.thread.feature.compose.COMPOSER_QUICK_PANEL_TAG
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The toolbar's contract at the composition level: a format button edits the **real**
 * field, selection included, and the palette is the same tool list behind one more click.
 */
@OptIn(ExperimentalTestApi::class)
class ComposerDockToolbarTest {

    private class Harness(
        capabilities: SourceCapabilities = PreviewDiscourseCapabilities.copy(
            composerMarkup = ComposerMarkup.Markdown,
        ),
    ) {
        var state by mutableStateOf(
            ThreadState(
                header = previewHeader(capabilities),
                dialect = threadDialect(capabilities),
                posts = previewPosts(),
                phase = ThreadPhase.Ready,
                pageIndex = 1,
                totalPages = 1,
                jumpCapability = JumpCapability(JumpTarget.POST_NUMBER, JumpAccuracy.NEAREST_PAGE),
                composer = ComposerState(expanded = true, text = "ab"),
            ),
        )
        val onEvent: (ThreadEvent) -> Unit = { event ->
            state = ThreadReducer.reduce(state, event).state
        }
    }

    @Composable
    private fun Dock(harness: Harness) {
        TestTheme(width = 720.dp, height = 900.dp) {
            ComposerDock(state = harness.state, onEvent = harness.onEvent)
        }
    }

    @Test
    fun boldWrapsTheSelectedTextInTheRealField() = runComposeUiTest {
        val harness = Harness()
        setContent { Dock(harness) }
        waitForIdle()

        onNodeWithContentDescription("回复内容").performClick()
        onNodeWithContentDescription("回复内容")
            .performTextInputSelection(TextRange(0, 2))
        onNodeWithContentDescription("更多工具").performClick()
        waitForIdle()
        onNodeWithText("B 加粗").performClick()
        waitForIdle()

        assertEquals("**ab**", harness.state.composer.text)
    }

    @Test
    fun thePaletteIsARealButtonAndInsertsItsBlockIntoTheField() = runComposeUiTest {
        val harness = Harness()
        setContent { Dock(harness) }
        waitForIdle()

        // A sheet takes focus away from the field; the selection must survive the hand-off.
        onNodeWithContentDescription("回复内容").performClick()
        onNodeWithContentDescription("回复内容")
            .performTextInputSelection(TextRange(0, 2))
        onNodeWithContentDescription("工具面板").performClick()
        waitForIdle()
        onNodeWithTag(COMPOSER_QUICK_PANEL_TAG).assertExists()

        // The palette's chip is the same tool the rail calls, so it edits the same buffer.
        onNodeWithText("B 加粗").performClick()
        waitForIdle()

        assertEquals("**ab**", harness.state.composer.text)
        // Picking closes the palette instead of leaving a modal over the field.
        onNodeWithTag(COMPOSER_QUICK_PANEL_TAG).assertDoesNotExist()
    }
}
