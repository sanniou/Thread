package ai.saniou.thread.ui.pages.compose

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The 表格 key inserts a complete GFM table at the caret, never a half row. */
class ComposeTableToolTest {

    @Test
    fun tableInsertsASkeletonAndSelectsTheFirstHeaderCell() {
        val result = applyComposeTool(TextFieldValue(""), ComposeMarkupTool.Table)

        assertEquals(
            "| 列 1 | 列 2 |\n| --- | --- |\n| 内容 | 内容 |",
            result.text,
        )
        assertEquals(
            "列 1",
            result.text.substring(result.selection.start, result.selection.end),
            "typing must replace the placeholder",
        )
    }

    @Test
    fun tableInRunningTextGetsItsOwnMarkdownBlock() {
        val value = TextFieldValue("前文", selection = TextRange(2, 2))
        val result = applyComposeTool(value, ComposeMarkupTool.Table)

        assertTrue(result.text.startsWith("前文\n\n| 列 1 | 列 2 |"), result.text)
        assertTrue(result.text.contains("\n| --- | --- |\n"), result.text)
    }

    @Test
    fun tableReplacesTheSelectionInsteadOfDuplicatingIt() {
        val value = TextFieldValue("AB", selection = TextRange(0, 2))
        val result = applyComposeTool(value, ComposeMarkupTool.Table)

        assertTrue(result.text.startsWith("| 列 1 | 列 2 |"), result.text)
        assertTrue(!result.text.contains("AB"), "the replaced selection must not survive")
    }
}
