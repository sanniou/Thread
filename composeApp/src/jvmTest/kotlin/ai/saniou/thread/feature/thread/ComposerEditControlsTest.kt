package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.JumpTarget
import ai.saniou.thread.feature.TestTheme
import ai.saniou.thread.feature.compose.ComposerClipboard
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.previewHeader
import ai.saniou.thread.feature.preview.previewPosts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The dock's 内容操作 row and the new chords at the composition level.
 *
 * Every case asserts the *state change* the button or chord promises — the dock's draft text
 * and the field's real caret — not that a control rendered. A button wired to a shadow copy
 * (or an always-enabled 撤销) fails here.
 */
@OptIn(ExperimentalTestApi::class)
class ComposerEditControlsTest {

    /** A clipboard the test drives: it can hold text, and it can refuse. */
    private class FakeClipboard(
        var text: String = "",
    ) : ComposerClipboard {

        var refusal: String? = null

        override fun copyText(text: String): Result<Unit> {
            val reason = refusal
            if (reason != null) return Result.failure(IllegalStateException(reason))
            this.text = text
            return Result.success(Unit)
        }

        override fun readText(): Result<String> {
            val reason = refusal
            return if (reason != null) {
                Result.failure(IllegalStateException(reason))
            } else {
                Result.success(text)
            }
        }
    }

    private class Harness(
        text: String = "ab",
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
                composer = ComposerState(expanded = true, text = text),
            ),
        )
        val onEvent: (ThreadEvent) -> Unit = { event ->
            state = ThreadReducer.reduce(state, event).state
        }
    }

    @Composable
    private fun Dock(harness: Harness, clipboard: ComposerClipboard) {
        TestTheme(width = 720.dp, height = 900.dp) {
            ComposerDock(
                state = harness.state,
                onEvent = harness.onEvent,
                clipboard = clipboard,
            )
        }
    }

    @Test
    fun undoAndRedoAreDisabledWithoutHistoryAndUndoTheRealBuffer() = runComposeUiTest {
        val harness = Harness()
        val clipboard = FakeClipboard()
        setContent { Dock(harness, clipboard) }
        waitForIdle()

        // A fresh composer has nothing to undo: no always-enabled control.
        onNodeWithContentDescription("撤销", substring = true).assertIsNotEnabled()
        onNodeWithContentDescription("重做", substring = true).assertIsNotEnabled()

        onNodeWithContentDescription("回复内容").performClick()
        onNodeWithContentDescription("回复内容").performTextInputSelection(TextRange(2, 2))
        onNodeWithContentDescription("回复内容").performTextInput("X")
        waitForIdle()
        assertEquals("abX", harness.state.composer.text)

        onNodeWithContentDescription("撤销", substring = true).assertIsEnabled()
        onNodeWithContentDescription("撤销", substring = true).performClick()
        waitForIdle()
        // The reducer's draft is the same buffer the field renders.
        assertEquals("ab", harness.state.composer.text)

        onNodeWithContentDescription("重做", substring = true).performClick()
        waitForIdle()
        assertEquals("abX", harness.state.composer.text)
    }

    @Test
    fun theCaretPadMovesTheRealCaretSoTheNextToolActsThere() = runComposeUiTest {
        val harness = Harness()
        setContent { Dock(harness, FakeClipboard()) }
        waitForIdle()

        onNodeWithContentDescription("回复内容").performClick()
        onNodeWithContentDescription("回复内容").performTextInputSelection(TextRange(0, 0))
        // The cursor pad lives in 内容操作 (the reference's one menu button).
        onNodeWithContentDescription("内容操作").performClick()
        waitForIdle()
        onNodeWithContentDescription("光标右移一个字符").performClick()
        waitForIdle()

        // 加粗 at caret 1 wraps nothing, so it inserts the placeholder *at 1* — `ab` would
        // prove the caret never moved (the tool would land at 0 or 2).
        onNodeWithContentDescription("更多工具").performClick()
        waitForIdle()
        onNodeWithText("B 加粗").performClick()
        waitForIdle()

        assertEquals("a**加粗**b", harness.state.composer.text)
    }

    @Test
    fun pasteInsertsAtTheCaretReplacingTheSelection() = runComposeUiTest {
        val harness = Harness()
        val clipboard = FakeClipboard(text = "XY")
        setContent { Dock(harness, clipboard) }
        waitForIdle()

        onNodeWithContentDescription("回复内容").performClick()
        onNodeWithContentDescription("回复内容").performTextInputSelection(TextRange(0, 2))
        onNodeWithContentDescription("内容操作").performClick()
        waitForIdle()
        onNodeWithText("⎘ 粘贴").performClick()
        waitForIdle()

        assertEquals("XY", harness.state.composer.text)
    }

    @Test
    fun copyAndCutWithoutASelectionAreAbsentFromTheEnabledSet() = runComposeUiTest {
        val harness = Harness()
        setContent { Dock(harness, FakeClipboard()) }
        waitForIdle()

        onNodeWithContentDescription("回复内容").performClick()
        onNodeWithContentDescription("回复内容").performTextInputSelection(TextRange(1, 1))
        waitForIdle()

        onNodeWithContentDescription("内容操作").performClick()
        waitForIdle()
        onNodeWithText("⧉ 复制").assertIsNotEnabled()
        onNodeWithText("✂ 剪切").assertIsNotEnabled()
        onNodeWithText("未选中文字 · 剪切/复制需要先选中（粘贴按光标位置插入）").assertExists()

        // Dismiss the sheet, select a real range, and the same items turn on.
        onNodeWithTag(ai.saniou.thread.feature.compose.COMPOSER_EDIT_SHEET_TAG).performKeyInput {
            pressKey(Key.Escape)
        }
        waitForIdle()
        onNodeWithContentDescription("回复内容").performTextInputSelection(TextRange(0, 2))
        onNodeWithContentDescription("内容操作").performClick()
        waitForIdle()
        onNodeWithText("⧉ 复制").assertIsEnabled()
        onNodeWithText("✂ 剪切").assertIsEnabled()
        onNodeWithText("已选中 2 字 · 剪切/复制作用于选中内容").assertExists()
    }

    @Test
    fun aRefusedClipboardIsVisibleAndCutKeepsTheText() = runComposeUiTest {
        val harness = Harness()
        val clipboard = FakeClipboard().apply { refusal = "剪贴板被锁定" }
        setContent { Dock(harness, clipboard) }
        waitForIdle()

        onNodeWithContentDescription("回复内容").performClick()
        onNodeWithContentDescription("回复内容").performTextInputSelection(TextRange(0, 2))
        onNodeWithContentDescription("内容操作").performClick()
        waitForIdle()
        onNodeWithText("⧉ 复制").performClick()
        waitForIdle()
        // The platform's own reason is on screen; no 「已复制」 claim anywhere.
        onNodeWithText("剪贴板被锁定").assertExists()

        // 剪切 copies first: a refused copy must not delete the reader's text.
        onNodeWithContentDescription("回复内容").performTextInputSelection(TextRange(0, 2))
        onNodeWithContentDescription("内容操作").performClick()
        waitForIdle()
        onNodeWithText("✂ 剪切").performClick()
        waitForIdle()
        assertEquals("ab", harness.state.composer.text)
        onNodeWithText("剪贴板被锁定").assertExists()
        assertTrue(clipboard.text.isEmpty())
    }

    @Test
    fun theListChordsEditTheDockBuffer() = runComposeUiTest {
        val harness = Harness(text = "第一行\n第二行")
        setContent { Dock(harness, FakeClipboard()) }
        waitForIdle()

        onNodeWithContentDescription("回复内容").performClick()
        onNodeWithContentDescription("回复内容").performTextInputSelection(TextRange(0, 7))
        onNodeWithContentDescription("回复内容").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.ShiftLeft)
            keyDown(Key.Seven)
            keyUp(Key.Seven)
            keyUp(Key.ShiftLeft)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()
        assertEquals("- 第一行\n- 第二行", harness.state.composer.text)

        // 有序列表: the same registry, the same line grammar, one more alias.
        onNodeWithContentDescription("回复内容").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.ShiftLeft)
            keyDown(Key.Eight)
            keyUp(Key.Eight)
            keyUp(Key.ShiftLeft)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()
        assertEquals("1. - 第一行\n1. - 第二行", harness.state.composer.text)

        // 引用: Shift+9 on the same selection.
        onNodeWithContentDescription("回复内容").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.ShiftLeft)
            keyDown(Key.Nine)
            keyUp(Key.Nine)
            keyUp(Key.ShiftLeft)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()
        assertEquals(
            "> 1. - 第一行\n> 1. - 第二行",
            harness.state.composer.text,
        )
    }

    @Test
    fun theHeadingChordEditsTheDockBuffer() = runComposeUiTest {
        val harness = Harness(text = "正文")
        setContent { Dock(harness, FakeClipboard()) }
        waitForIdle()

        onNodeWithContentDescription("回复内容").performClick()
        onNodeWithContentDescription("回复内容").performTextInputSelection(TextRange(0, 0))
        onNodeWithContentDescription("回复内容").performKeyInput {
            keyDown(Key.CtrlLeft)
            keyDown(Key.AltLeft)
            keyDown(Key.Three)
            keyUp(Key.Three)
            keyUp(Key.AltLeft)
            keyUp(Key.CtrlLeft)
        }
        waitForIdle()
        assertEquals("### 正文", harness.state.composer.text)
    }
}
