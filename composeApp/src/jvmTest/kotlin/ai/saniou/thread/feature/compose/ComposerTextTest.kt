package ai.saniou.thread.feature.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The selection-aware insertion kernel behind every toolbar button.
 *
 * These are the pure rules the two composer surfaces call; a toolbar that acted on a copy
 * would fail here before it could ship.
 */
class ComposerTextTest {

    @Test
    fun insertAtTheCaretLandsInTheMiddleNotAtTheEnd() {
        val edit = composerInsert("你好世界", ComposerSelection.caret(2), "，")

        assertEquals("你好，世界", edit.text)
        assertEquals(3, edit.selection.start)
    }

    @Test
    fun insertReplacesARealSelectionAndNormalizesABackwardsOne() {
        val forwards = composerInsert("abcdef", ComposerSelection(1, 4), "X")
        assertEquals("aXef", forwards.text)
        assertEquals(2, forwards.selection.start)

        val backwards = composerInsert("abcdef", ComposerSelection(4, 1), "X")
        assertEquals("aXef", backwards.text)
        assertEquals(2, backwards.selection.start)
    }

    @Test
    fun insertClampsASelectionThatOutlivedTheText() {
        val edit = composerInsert("abc", ComposerSelection(10, 20), "!")

        assertEquals("abc!", edit.text)
        assertEquals(4, edit.selection.start)
    }

    @Test
    fun wrapKeepsTheWrappedTextSelectedForASecondTool() {
        val edit = composerWrap("这是正文", ComposerSelection(1, 3), "**", "**")

        assertEquals("这**是正**文", edit.text)
        assertEquals("是正", edit.text.substring(edit.selection.normalizedStart, edit.selection.normalizedEnd))
    }

    @Test
    fun wrapWithACaretInsertsThePlaceholderSelectedSoTypingReplacesIt() {
        val edit = composerWrap("ab", ComposerSelection.caret(1), "**", "**", "加粗")

        assertEquals("a**加粗**b", edit.text)
        assertEquals(
            "加粗",
            edit.text.substring(edit.selection.normalizedStart, edit.selection.normalizedEnd),
        )
    }

    @Test
    fun theBoldToolWrapsTheSelectionAndTheLinkToolKeepsTheUrlShape() {
        val bold = composerApplyTool(ComposerTool.Bold, "标题", ComposerSelection(0, 2))
        assertNotNull(bold)
        assertEquals("**标题**", bold.text)

        val link = composerApplyTool(ComposerTool.Link, "看看这里", ComposerSelection(2, 4))
        assertNotNull(link)
        assertEquals("看看[这里](https://)", link.text)
    }

    @Test
    fun quotingPrefixesEverySelectedLineOnce() {
        val edit = composerPrefixLines("第一行\n第二行\n第三行", ComposerSelection(0, 5), "> ")

        assertEquals("> 第一行\n> 第二行\n第三行", edit.text)

        val again = composerPrefixLines(edit.text, edit.selection, "> ")
        assertEquals("> 第一行\n> 第二行\n第三行", again.text, "a second tap must not stack > >")
    }

    @Test
    fun aListTapOnOneLineLeavesTheNeighbouringLinesAlone() {
        val edit = composerPrefixLines("a\nb", ComposerSelection.caret(2), "- ")

        assertEquals("a\n- b", edit.text)
    }

    @Test
    fun blockToolsLandOnTheirOwnParagraphAndPlaceTheCaretInside() {
        val table = composerApplyTool(ComposerTool.Table, "前面的话", ComposerSelection.caret(4))
        assertNotNull(table)
        assertEquals(
            "前面的话\n\n| 列 1 | 列 2 |\n| --- | --- |\n|  |  |",
            table.text,
        )
        val beforeCaret = table.text.substring(0, table.selection.start)
        val afterCaret = table.text.substring(table.selection.start)
        assertTrue(beforeCaret.endsWith("| "), beforeCaret)
        assertTrue(afterCaret.startsWith(" |"), afterCaret)

        val toc = composerApplyTool(ComposerTool.Toc, "", ComposerSelection.Empty)
        assertNotNull(toc)
        assertEquals("[toc]", toc.text)
        assertEquals(5, toc.selection.start)
    }

    @Test
    fun insertBlockAddsNoBlankLinesWhenTheBufferAlreadyEndsInParagraphs() {
        val edit = composerInsertBlock("正文\n\n", ComposerSelection.caret(4), "[toc]\u0000")

        assertEquals("正文\n\n[toc]", edit.text)
    }

    @Test
    fun triggerQueryFindsTheTokenAtTheCaretOnly() {
        val mention = composerTriggerQuery("hi @ali", 7)
        assertEquals('@', mention?.trigger)
        assertEquals("ali", mention?.query)
        assertEquals(3, mention?.start)

        val tag = composerTriggerQuery("#kotlin", 7)
        assertEquals('#', tag?.trigger)

        assertNull(composerTriggerQuery("mail a@b", 9), "an email must not open the picker")
        assertNull(composerTriggerQuery("plain", 5))
    }

    @Test
    fun replaceTriggerSwapsTheQueryAndKeepsTheRestOfTheLine() {
        val edit = composerReplaceTrigger("hi @ali 世界", 7, "@alice ")

        assertEquals("hi @alice  世界", edit.text)
        assertEquals(10, edit.selection.start)
    }

    @Test
    fun diceSnippetsMatchTheReferenceDialog() {
        assertEquals("[2,12]", composerDiceSnippet(2, 12))
        assertEquals("[7]", composerDiceSnippet(7, 0))
        assertEquals("[3,9]", composerDiceSnippet(9, 3))
    }
}
