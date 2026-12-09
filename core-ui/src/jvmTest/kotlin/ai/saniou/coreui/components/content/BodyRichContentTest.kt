package ai.saniou.coreui.components.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Rich payload extraction: the reading surface must lift emoticons, onebox cards, mermaid and
 * math out of the body without losing text, and must not guess a URL it cannot resolve.
 */
class BodyRichContentTest {

    @Test
    fun tiebaTokenBecomesAnInlineEmoticon() {
        val prepared = BodyRichContent.prepare("你好#(呵呵)再见")

        assertEquals("你好${BodyRichContent.PLACEHOLDER}再见", prepared.source)
        assertEquals(1, prepared.emoji.size)
        assertEquals("呵呵", prepared.emoji.single().label)
        assertEquals(
            "https://static.tieba.baidu.com/tb/editor/images/client/image_emoticon14.png",
            prepared.emoji.single().url,
        )
    }

    @Test
    fun anUnknownTiebaTokenStaysText() {
        val prepared = BodyRichContent.prepare("前缀#(不存在)后缀")

        assertEquals("前缀#(不存在)后缀", prepared.source)
        assertTrue(prepared.emoji.isEmpty())
    }

    @Test
    fun discourseEmojiIsLiftedWithItsAbsoluteSource() {
        val prepared = BodyRichContent.prepare(
            """<p>hi <img src="https://forum.example/images/emoji/smile.png" class="emoji" alt=":smile:"> there</p>""",
        )

        assertEquals(1, prepared.emoji.size)
        assertEquals("https://forum.example/images/emoji/smile.png", prepared.emoji.single().url)
        assertEquals(":smile:", prepared.emoji.single().label)
        assertFalse("<img" in prepared.source)
        assertTrue(BodyRichContent.PLACEHOLDER in prepared.source)
    }

    @Test
    fun aRelativeEmojiWithoutABaseUrlKeepsItsAltText() {
        val prepared = BodyRichContent.prepare(
            """<p>hi <img src="/images/emoji/smile.png" class="emoji" alt=":smile:"></p>""",
        )

        assertTrue(prepared.emoji.isEmpty())
        assertTrue(":smile:" in prepared.source)
    }

    @Test
    fun aRelativeEmojiResolvesAgainstTheBaseUrl() {
        val prepared = BodyRichContent.prepare(
            """<img class="emoji" src="/images/emoji/smile.png" alt=":smile:">""",
            baseUrl = "https://forum.example/",
        )

        assertEquals("https://forum.example/images/emoji/smile.png", prepared.emoji.single().url)
    }

    @Test
    fun aNonEmojiImageIsLeftForTheBodyParser() {
        val prepared = BodyRichContent.prepare(
            """<img src="https://forum.example/uploads/a.png" class="thumbnail">""",
        )

        assertTrue(prepared.emoji.isEmpty())
        assertTrue("<img" in prepared.source)
    }

    @Test
    fun oneboxBecomesACardAndLeavesTheBody() {
        val prepared = BodyRichContent.prepare(
            """
            <p>look</p>
            <aside class="onebox allowlistedgeneric" data-onebox-src="https://example.com/a">
              <header><a href="https://example.com/a">Example title</a></header>
              <article>
                <img src="https://example.com/a.png" class="thumbnail">
                <h3><a href="https://example.com/a">Example title</a></h3>
                <p>A short description</p>
              </article>
            </aside>
            """.trimIndent(),
        )

        val card = prepared.blocks.single() as BodyRichBlock.Onebox
        assertEquals("Example title", card.title)
        assertEquals("https://example.com/a", card.url)
        assertEquals("example.com", card.host)
        assertEquals("A short description", card.description)
        assertEquals("https://example.com/a.png", card.imageUrl)
        assertFalse("onebox" in prepared.source)
        assertTrue("look" in prepared.source)
    }

    @Test
    fun mermaidBlockIsLiftedAndUnescaped() {
        val prepared = BodyRichContent.prepare(
            """<pre><code class="lang-mermaid">graph TD; A--&gt;B</code></pre>""",
        )

        assertEquals("graph TD; A-->B", (prepared.blocks.single() as BodyRichBlock.Mermaid).code)
        assertFalse("<pre" in prepared.source)
    }

    @Test
    fun mathSpanAndDivAreLiftedWithTheirDisplayMode() {
        val inline = BodyRichContent.prepare("""<p>so <span class="math">\(x^2\)</span></p>""")
        val display = BodyRichContent.prepare("""<div class="math">\[\frac{1}{2}\]</div>""")

        assertEquals("x^2", (inline.blocks.single() as BodyRichBlock.Math).tex)
        assertFalse((inline.blocks.single() as BodyRichBlock.Math).display)
        assertEquals("""\frac{1}{2}""", (display.blocks.single() as BodyRichBlock.Math).tex)
        assertTrue((display.blocks.single() as BodyRichBlock.Math).display)
    }

    @Test
    fun aSpoilerBodyKeepsItsBlocksAsText() {
        val prepared = BodyRichContent.prepare(
            """<aside class="onebox"><header><a href="https://example.com">T</a></header></aside>""",
            extractBlocks = false,
        )

        assertTrue(prepared.blocks.isEmpty())
        assertTrue("onebox" in prepared.source)
    }

    @Test
    fun emoticonIdsFollowDocumentOrder() {
        val prepared = BodyRichContent.prepare("#(哈哈) middle #(酷)")

        assertEquals(listOf("emoji-0", "emoji-1"), prepared.emoji.map { it.id })
        assertEquals(listOf("哈哈", "酷"), prepared.emoji.map { it.label })
        assertEquals(2, prepared.source.count { it == BodyRichContent.PLACEHOLDER })
    }
}
