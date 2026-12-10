package ai.saniou.coreui.components.content

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The shared body grammar: HTML cooked posts (Discourse) and Markdown/plain composer
 * raw must render the same way in the reading surface and in preview.
 */
class BodyMarkupTest {

    @Test
    fun blankSourceHasNoMarkup() {
        assertEquals("", BodyMarkup.parse("").text)
        assertEquals("", BodyMarkup.parse("   \n  ").text)
    }

    @Test
    fun cookedHtmlKeepsTextAndInlineFormatting() {
        val text = BodyMarkup.parse(
            "<p>Hello <strong>world</strong> &amp; <em>italic</em></p>" +
                "<ul><li>one</li><li>two</li></ul>",
        )

        assertEquals("Hello world & italic\n\n• one\n• two", text.text)
        assertTrue(
            text.spanStyles.any { it.item.fontWeight == FontWeight.SemiBold },
            "strong must stay bold",
        )
        assertTrue(
            text.spanStyles.any { it.item.fontStyle == androidx.compose.ui.text.font.FontStyle.Italic },
            "em must stay italic",
        )
    }

    @Test
    fun linksBecomeRealLinkAnnotations() {
        val text = BodyMarkup.parse(
            """<p>see <a href="https://example.com/x">the docs</a></p>""",
        )

        assertEquals("see the docs", text.text)
        val links = text.getLinkAnnotations(0, text.length)
        assertEquals(1, links.size)
        val url = (links.single().item as LinkAnnotation.Url).url
        assertEquals("https://example.com/x", url)
    }

    @Test
    fun markdownInlineFormattingIsParsed() {
        val text = BodyMarkup.parse("**粗体** *斜体* `code` ~~删除~~ [链接](https://example.com)")

        assertEquals("粗体 斜体 code 删除 链接", text.text)
        assertTrue(text.spanStyles.any { it.item.fontWeight == FontWeight.SemiBold })
        assertTrue(text.spanStyles.any { it.item.textDecoration == TextDecoration.LineThrough })
        assertTrue(text.spanStyles.any { it.item.fontFamily != null })
        assertEquals(
            "https://example.com",
            (text.getLinkAnnotations(0, text.length).single().item as LinkAnnotation.Url).url,
        )
    }

    @Test
    fun markdownTableRendersCellsAndDropsTheAlignmentRow() {
        val text = BodyMarkup.parse(
            "| 名称 | 数量 |\n| --- | :---: |\n| 苹果 | 3 |\n| 香蕉 | 5 |",
        )

        assertTrue(text.text.contains("名称"), text.text)
        assertTrue(text.text.contains("│"), "cells must stay on one readable row: ${text.text}")
        assertTrue(text.text.contains("苹果") && text.text.contains("香蕉"), text.text)
        assertFalse(text.text.contains("---"), "the separator row is grammar, not content")
        val header = text.text.lineSequence().first()
        val headerStart = text.text.indexOf(header)
        assertTrue(
            text.spanStyles.any {
                it.start == headerStart && it.item.fontWeight == FontWeight.SemiBold
            },
            "the first row is the table header",
        )
    }

    @Test
    fun markdownHeadingsQuotesAndListsGetBlockShape() {
        val text = BodyMarkup.parse(
            "# 标题\n\n> 引用\n\n- 一\n- 二\n\n1. 第一\n2. 第二",
        ).text

        assertTrue(text.startsWith("标题"), text)
        assertTrue(text.contains("│ 引用"), text)
        assertTrue(text.contains("• 一"), text)
        assertTrue(text.contains("1. 第一"), text)
        assertTrue(text.contains("2. 第二"), text)
    }

    @Test
    fun fencedCodeKeepsItsLinesAndUsesMonospace() {
        val text = BodyMarkup.parse("```\nval x = 1\nval y = 2\n```")

        assertEquals("val x = 1\nval y = 2", text.text)
        assertTrue(text.spanStyles.any { it.item.fontFamily != null })
    }

    @Test
    fun inlineImagesAreNotDuplicatedInTheTextBody() {
        val text = BodyMarkup.parse("![alt](https://example.com/a.png)\n\n正文")

        assertFalse(text.text.contains("alt"))
        assertEquals("正文", text.text)
    }

    @Test
    fun brAndParagraphsProduceReadableBreaks() {
        val text = BodyMarkup.parse("<p>a<br>b</p><p>c</p>")

        assertEquals("a\nb\n\nc", text.text)
    }

    @Test
    fun toPlainTextMatchesTheRenderedText() {
        assertEquals("标题\n\n正文", BodyMarkup.toPlainText("# 标题\n\n正文"))
    }

    // --- `search.highlight`: match ranges come from the payload, paint from the caller ---

    @Test
    fun serverSearchHighlightSpansBecomeRangesOnlyWhenPaintIsRequested() {
        val source = "<p>a <span class=\"search-highlight\">match</span> b</p>"
        val paint = SpanStyle(background = Color(0xFFE8ECFB))

        val plain = BodyMarkup.parse(source)
        assertEquals("a match b", plain.text)
        assertTrue(plain.spanStyles.isEmpty(), "the reading surface must not paint hits")

        val highlighted = BodyMarkup.parse(source, highlightStyle = paint)
        assertEquals("a match b", highlighted.text)
        val range = highlighted.spanStyles.single()
        assertEquals(paint, range.item)
        assertEquals("match", highlighted.text.substring(range.start, range.end))
    }

    @Test
    fun plainTextPayloadsMarkTheQueryTermsInstead() {
        // Tieba sends plain text, so the caller's terms are the only highlight source.
        val paint = SpanStyle(background = Color(0xFFE8ECFB))
        val text = BodyMarkup.parse(
            source = "Kotlin 协程和 kotlin flow",
            highlightStyle = paint,
            highlightTerms = listOf("kotlin"),
        )

        val matched = text.spanStyles.map { text.text.substring(it.start, it.end) }
        assertEquals(listOf("Kotlin", "kotlin"), matched, "matching is case-insensitive")
    }

    @Test
    fun oneCharacterTermsAreNotHighlighted() {
        val text = BodyMarkup.parse(
            source = "a b c",
            highlightStyle = SpanStyle(background = Color(0xFFE8ECFB)),
            highlightTerms = listOf("a"),
        )

        assertTrue(text.spanStyles.isEmpty(), "a one-letter needle would light up the row")
    }

    @Test
    fun markupFromTheServerStillWinsOverTermMatching() {
        val paint = SpanStyle(background = Color(0xFFE8ECFB))
        val text = BodyMarkup.parse(
            source = "<p>before <span class=\"search-highlight\">hit</span> after</p>",
            highlightStyle = paint,
            highlightTerms = listOf("after"),
        )

        val matched = text.spanStyles.map { text.text.substring(it.start, it.end) }
        assertEquals(listOf("hit", "after"), matched)
    }
}
