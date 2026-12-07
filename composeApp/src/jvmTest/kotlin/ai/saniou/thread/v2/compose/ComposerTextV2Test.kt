package ai.saniou.thread.v2.compose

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
class ComposerTextV2Test {

    @Test
    fun insertAtTheCaretLandsInTheMiddleNotAtTheEnd() {
        val edit = composerInsertV2("你好世界", ComposerSelectionV2.caret(2), "，")

        assertEquals("你好，世界", edit.text)
        assertEquals(3, edit.selection.start)
    }

    @Test
    fun insertReplacesARealSelectionAndNormalizesABackwardsOne() {
        val forwards = composerInsertV2("abcdef", ComposerSelectionV2(1, 4), "X")
        assertEquals("aXef", forwards.text)
        assertEquals(2, forwards.selection.start)

        val backwards = composerInsertV2("abcdef", ComposerSelectionV2(4, 1), "X")
        assertEquals("aXef", backwards.text)
        assertEquals(2, backwards.selection.start)
    }

    @Test
    fun insertClampsASelectionThatOutlivedTheText() {
        val edit = composerInsertV2("abc", ComposerSelectionV2(10, 20), "!")

        assertEquals("abc!", edit.text)
        assertEquals(4, edit.selection.start)
    }

    @Test
    fun wrapKeepsTheWrappedTextSelectedForASecondTool() {
        val edit = composerWrapV2("这是正文", ComposerSelectionV2(1, 3), "**", "**")

        assertEquals("这**是正**文", edit.text)
        assertEquals("是正", edit.text.substring(edit.selection.normalizedStart, edit.selection.normalizedEnd))
    }

    @Test
    fun wrapWithACaretInsertsThePlaceholderSelectedSoTypingReplacesIt() {
        val edit = composerWrapV2("ab", ComposerSelectionV2.caret(1), "**", "**", "加粗")

        assertEquals("a**加粗**b", edit.text)
        assertEquals(
            "加粗",
            edit.text.substring(edit.selection.normalizedStart, edit.selection.normalizedEnd),
        )
    }

    @Test
    fun theBoldToolWrapsTheSelectionAndTheLinkToolKeepsTheUrlShape() {
        val bold = composerApplyToolV2(ComposerToolV2.Bold, "标题", ComposerSelectionV2(0, 2))
        assertNotNull(bold)
        assertEquals("**标题**", bold.text)

        val link = composerApplyToolV2(ComposerToolV2.Link, "看看这里", ComposerSelectionV2(2, 4))
        assertNotNull(link)
        assertEquals("看看[这里](https://)", link.text)
    }

    @Test
    fun quotingPrefixesEverySelectedLineOnce() {
        val edit = composerPrefixLinesV2("第一行\n第二行\n第三行", ComposerSelectionV2(0, 5), "> ")

        assertEquals("> 第一行\n> 第二行\n第三行", edit.text)

        val again = composerPrefixLinesV2(edit.text, edit.selection, "> ")
        assertEquals("> 第一行\n> 第二行\n第三行", again.text, "a second tap must not stack > >")
    }

    @Test
    fun aListTapOnOneLineLeavesTheNeighbouringLinesAlone() {
        val edit = composerPrefixLinesV2("a\nb", ComposerSelectionV2.caret(2), "- ")

        assertEquals("a\n- b", edit.text)
    }

    @Test
    fun blockToolsLandOnTheirOwnParagraphAndPlaceTheCaretInside() {
        val table = composerApplyToolV2(ComposerToolV2.Table, "前面的话", ComposerSelectionV2.caret(4))
        assertNotNull(table)
        assertEquals(
            "前面的话\n\n| 列 1 | 列 2 |\n| --- | --- |\n|  |  |",
            table.text,
        )
        val beforeCaret = table.text.substring(0, table.selection.start)
        val afterCaret = table.text.substring(table.selection.start)
        assertTrue(beforeCaret.endsWith("| "), beforeCaret)
        assertTrue(afterCaret.startsWith(" |"), afterCaret)

        val toc = composerApplyToolV2(ComposerToolV2.Toc, "", ComposerSelectionV2.Empty)
        assertNotNull(toc)
        assertEquals("[toc]", toc.text)
        assertEquals(5, toc.selection.start)
    }

    @Test
    fun insertBlockAddsNoBlankLinesWhenTheBufferAlreadyEndsInParagraphs() {
        val edit = composerInsertBlockV2("正文\n\n", ComposerSelectionV2.caret(4), "[toc]\u0000")

        assertEquals("正文\n\n[toc]", edit.text)
    }

    @Test
    fun triggerQueryFindsTheTokenAtTheCaretOnly() {
        val mention = composerTriggerQueryV2("hi @ali", 7)
        assertEquals('@', mention?.trigger)
        assertEquals("ali", mention?.query)
        assertEquals(3, mention?.start)

        val tag = composerTriggerQueryV2("#kotlin", 7)
        assertEquals('#', tag?.trigger)

        assertNull(composerTriggerQueryV2("mail a@b", 9), "an email must not open the picker")
        assertNull(composerTriggerQueryV2("plain", 5))
    }

    @Test
    fun replaceTriggerSwapsTheQueryAndKeepsTheRestOfTheLine() {
        val edit = composerReplaceTriggerV2("hi @ali 世界", 7, "@alice ")

        assertEquals("hi @alice  世界", edit.text)
        assertEquals(10, edit.selection.start)
    }

    @Test
    fun diceSnippetsMatchTheReferenceDialog() {
        assertEquals("[2,12]", composerDiceSnippetV2(2, 12))
        assertEquals("[7]", composerDiceSnippetV2(7, 0))
        assertEquals("[3,9]", composerDiceSnippetV2(9, 3))
    }
}
