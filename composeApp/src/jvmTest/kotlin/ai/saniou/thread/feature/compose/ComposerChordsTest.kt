package ai.saniou.thread.feature.compose

import androidx.compose.ui.input.key.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The composer chords that the audit lists as missing: `Ctrl/Cmd+Shift+7/8/9` for
 * 无序列表 / 有序列表 / 引用 and `Ctrl/Cmd+Alt+1..4` for 标题 1–4.
 *
 * Both families are aliases onto [ComposerTool] and apply through `composerApplyTool`, so
 * these cases also prove the chord reaches the same registry (and the same grammar) as the
 * rail button — there is no second formatting path.
 */
class ComposerChordsTest {

    private fun chord(key: Key, shift: Boolean = false, alt: Boolean = false) =
        composerShortcut(key = key, command = true, shift = shift, alt = alt)

    @Test
    fun listAndQuoteChordsAliasTheToolRegistry() {
        assertEquals(ComposerTool.BulletList, chord(Key.Seven, shift = true)?.tool)
        assertEquals(ComposerTool.OrderedList, chord(Key.Eight, shift = true)?.tool)
        assertEquals(ComposerTool.Quote, chord(Key.Nine, shift = true)?.tool)
        // No level: only the heading family carries one.
        assertNull(chord(Key.Seven, shift = true)?.headingLevel)
    }

    @Test
    fun headingChordsCarryLevelsOneToFour() {
        assertEquals(ComposerShortcut(ComposerTool.Heading, 1), chord(Key.One, alt = true))
        assertEquals(ComposerShortcut(ComposerTool.Heading, 2), chord(Key.Two, alt = true))
        assertEquals(ComposerShortcut(ComposerTool.Heading, 3), chord(Key.Three, alt = true))
        assertEquals(ComposerShortcut(ComposerTool.Heading, 4), chord(Key.Four, alt = true))
        // Levels outside 1–4 are not bound.
        assertNull(chord(Key.Five, alt = true))
        assertNull(chord(Key.Seven, alt = true))
    }

    @Test
    fun theOldRichTextChordsStillMap() {
        assertEquals(ComposerTool.Bold, chord(Key.B)?.tool)
        assertEquals(ComposerTool.Italic, chord(Key.I)?.tool)
        assertEquals(ComposerTool.InlineCode, chord(Key.E)?.tool)
        assertEquals(ComposerTool.Link, chord(Key.K)?.tool)
        assertEquals(ComposerTool.Strike, chord(Key.X, shift = true)?.tool)
        assertEquals(ComposerTool.Details, chord(Key.D, shift = true)?.tool)
        // A chord needs the command modifier.
        assertNull(composerShortcut(Key.Seven, command = false, shift = true))
    }

    @Test
    fun theChordEditsTheSameBufferTheButtonDoes() {
        val bullet = chord(Key.Seven, shift = true)!!
        assertEquals(
            "- 第一行\n- 第二行",
            composerApplyShortcut(bullet, "第一行\n第二行", ComposerSelection(0, 7))?.text,
        )

        val ordered = chord(Key.Eight, shift = true)!!
        assertEquals(
            "1. 第一行\n1. 第二行",
            composerApplyShortcut(ordered, "第一行\n第二行", ComposerSelection(0, 7))?.text,
        )

        val quoted = chord(Key.Nine, shift = true)!!
        assertEquals(
            "> 第一行\n> 第二行",
            composerApplyShortcut(quoted, "第一行\n第二行", ComposerSelection(0, 7))?.text,
        )

        // 标题 3 through the chord equals 标题 through the button at level 3 — one path.
        val heading3 = chord(Key.Three, alt = true)!!
        assertEquals(
            "### 正文",
            composerApplyShortcut(heading3, "正文", ComposerSelection.caret(0))?.text,
        )
        assertEquals(
            "### 正文",
            composerApplyTool(ComposerTool.Heading, "正文", ComposerSelection.caret(0), headingLevel = 3)?.text,
        )
        // The H button's own level is unchanged (## — the historical toolbar grammar).
        assertEquals(
            "## 正文",
            composerApplyTool(ComposerTool.Heading, "正文", ComposerSelection.caret(0))?.text,
        )
    }

    @Test
    fun theHeadingButtonReplacesAnExistingLevel() {
        // Pressing 标题 1 on an existing `### title` sets the level instead of stacking.
        val pressed = composerApplyShortcut(
            chord(Key.One, alt = true)!!,
            "### 标题",
            ComposerSelection.caret(0),
        )

        assertEquals("# 标题", pressed?.text)
    }
}
