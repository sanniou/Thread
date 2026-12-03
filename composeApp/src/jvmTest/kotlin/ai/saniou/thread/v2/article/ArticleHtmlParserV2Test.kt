package ai.saniou.thread.v2.article

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Block parser coverage: the HTML subset, entities and the plain-text fallback. */
class ArticleHtmlParserV2Test {

    @Test
    fun paragraphsHeadingsQuotesListsAndCodeBecomeBlocks() {
        val html = """
            <p>Hello &amp; <b>world</b></p>
            <h2>Next</h2>
            <blockquote>Quoted line</blockquote>
            <ul><li>one</li><li>two</li></ul>
            <ol><li>first</li><li>second</li></ol>
            <pre>val x = 1
val y = 2</pre>
        """.trimIndent()

        val blocks = ArticleHtmlParserV2.parse(html)

        assertEquals(
            listOf(
                ArticleBlockKindV2.Paragraph,
                ArticleBlockKindV2.Heading,
                ArticleBlockKindV2.Quote,
                ArticleBlockKindV2.Bullet,
                ArticleBlockKindV2.Bullet,
                ArticleBlockKindV2.Numbered,
                ArticleBlockKindV2.Numbered,
                ArticleBlockKindV2.Code,
            ),
            blocks.map { it.kind },
        )
        assertEquals("Hello & world", blocks[0].text)
        assertEquals("Next", blocks[1].text)
        assertEquals(2, blocks[1].level)
        assertEquals("Quoted line", blocks[2].text)
        assertEquals(listOf("one", "two"), blocks.subList(3, 5).map { it.text })
        assertEquals(listOf("• ", "• "), blocks.subList(3, 5).map { it.marker })
        assertEquals(listOf("first", "second"), blocks.subList(5, 7).map { it.text })
        assertEquals(listOf("1. ", "2. "), blocks.subList(5, 7).map { it.marker })
        assertEquals("val x = 1\nval y = 2", blocks[7].text)
    }

    @Test
    fun aParagraphInsideAListItemKeepsTheBulletMarker() {
        val blocks = ArticleHtmlParserV2.parse("<ul><li><p>nested text</p></li></ul>")

        assertEquals(1, blocks.size)
        assertEquals(ArticleBlockKindV2.Bullet, blocks.single().kind)
        assertEquals("nested text", blocks.single().text)
        assertEquals("• ", blocks.single().marker)
    }

    @Test
    fun aParagraphInsideABlockquoteStaysOneQuote() {
        val blocks = ArticleHtmlParserV2.parse(
            "<blockquote><p>first line</p><p>second line</p></blockquote>",
        )

        assertEquals(listOf(ArticleBlockKindV2.Quote, ArticleBlockKindV2.Quote), blocks.map { it.kind })
        assertEquals(listOf("first line", "second line"), blocks.map { it.text })
    }

    @Test
    fun brBecomesANewlineInsideTheParagraph() {
        val blocks = ArticleHtmlParserV2.parse("<p>line one<br>line two</p>")

        assertEquals(1, blocks.size)
        assertEquals("line one\nline two", blocks.single().text)
    }

    @Test
    fun entitiesAreDecodedIncludingNumericAndHexForms() {
        val blocks = ArticleHtmlParserV2.parse(
            "<p>&lt;tag&gt; &#39;quoted&#39; &#x4E2D; &nbsp; &hellip; &unknown;</p>",
        )

        assertEquals("<tag> 'quoted' 中 … &unknown;", blocks.single().text)
    }

    @Test
    fun scriptAndStyleBodiesAreDropped() {
        val blocks = ArticleHtmlParserV2.parse(
            "<style>.x{color:red}</style><p>visible</p><script>alert(1)</script>",
        )

        assertEquals(listOf("visible"), blocks.map { it.text })
    }

    @Test
    fun whitespaceAndEmptyBlocksAreCollapsed() {
        val blocks = ArticleHtmlParserV2.parse("<p>  </p><div>\n\n  text  here \n</div><p></p>")

        assertEquals(listOf("text here"), blocks.map { it.text })
    }

    @Test
    fun plainTextUsesBlankLineParagraphsAndMarkdownLiteMarkers() {
        val text = """
            # Heading

            First paragraph.

            > quoted

            - bullet
            1. numbered

            ```
            code block
            ```
        """.trimIndent()

        val blocks = ArticleHtmlParserV2.parse(text)

        assertEquals(
            listOf(
                ArticleBlockKindV2.Heading,
                ArticleBlockKindV2.Paragraph,
                ArticleBlockKindV2.Quote,
                ArticleBlockKindV2.Bullet,
                ArticleBlockKindV2.Numbered,
                ArticleBlockKindV2.Code,
            ),
            blocks.map { it.kind },
        )
        assertEquals("Heading", blocks[0].text)
        assertEquals(1, blocks[0].level)
        assertEquals("First paragraph.", blocks[1].text)
        assertEquals("quoted", blocks[2].text)
        assertEquals("bullet", blocks[3].text)
        assertEquals("numbered", blocks[4].text)
        assertEquals("code block", blocks[5].text)
    }

    @Test
    fun plainTextKeepsLineBreaksInsideAParagraph() {
        val blocks = ArticleHtmlParserV2.parse("first line\nsecond line\n\nsecond paragraph")

        assertEquals(2, blocks.size)
        assertEquals("first line\nsecond line", blocks[0].text)
        assertEquals("second paragraph", blocks[1].text)
    }

    @Test
    fun toPlainTextJoinsBlocksForReadingTime() {
        val plain = ArticleHtmlParserV2.toPlainText("<h2>Title</h2><p>Body</p>")

        assertEquals("Title\n\nBody", plain)
    }

    @Test
    fun emptyInputProducesNoBlocks() {
        assertTrue(ArticleHtmlParserV2.parse("   ").isEmpty())
        assertTrue(ArticleHtmlParserV2.parse("").isEmpty())
    }

    @Test
    fun angledTextWithoutTagsIsTreatedAsPlainText() {
        val blocks = ArticleHtmlParserV2.parse("a < b and c > d")

        assertEquals(listOf("a < b and c > d"), blocks.map { it.text })
    }
}
