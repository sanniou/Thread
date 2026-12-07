package ai.saniou.coreui.v2.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * TOC extraction rules (DiscoTOC): first post only, three headings by default, the
 * `data-theme-toc` marker overrides the threshold, spoilers are not part of the outline.
 */
class BodyOutlineV2Test {

    @Test
    fun htmlHeadingsKeepDocumentOrderAndLevel() {
        val outline = BodyOutlineV2.outline("<h2>甲</h2><p>x</p><h3>乙</h3><h1>丙</h1>")

        assertEquals(listOf(2, 3, 1), outline.map { it.level })
        assertEquals(listOf("甲", "乙", "丙"), outline.map { it.text })
    }

    @Test
    fun markdownHeadingsAreParsedToo() {
        val outline = BodyOutlineV2.outline("# 甲\n\ntext\n\n### 乙\n")

        assertEquals(listOf(1, 3), outline.map { it.level })
        assertEquals(listOf("甲", "乙"), outline.map { it.text })
    }

    @Test
    fun inlineMarkupIsStrippedFromTheHeadingText() {
        val outline = BodyOutlineV2.outline("<h2>Hello <strong>world</strong> &amp; more</h2>")

        assertEquals("Hello world & more", outline.single().text)
    }

    @Test
    fun threeHeadingsAreEnoughWithoutAMarker() {
        assertTrue(BodyOutlineV2.hasToc("<h2>甲</h2><h2>乙</h2><h2>丙</h2>"))
        assertFalse(BodyOutlineV2.hasToc("<h2>甲</h2><h2>乙</h2>"))
    }

    @Test
    fun theMarkerAllowsASingleHeading() {
        assertTrue(BodyOutlineV2.hasToc("""<div data-theme-toc="true"><h2>只有一节</h2></div>"""))
    }

    @Test
    fun headingsInsideASpoilerAreNotInTheOutline() {
        val source = """
            <h2>可见</h2>
            <details><summary>剧透</summary><h2>隐藏</h2></details>
        """.trimIndent()

        assertEquals(listOf("可见"), BodyOutlineV2.outline(source).map { it.text })
    }

    @Test
    fun anEmptyBodyHasNoOutline() {
        assertTrue(BodyOutlineV2.outline("").isEmpty())
        assertFalse(BodyOutlineV2.hasToc("   "))
    }
}
