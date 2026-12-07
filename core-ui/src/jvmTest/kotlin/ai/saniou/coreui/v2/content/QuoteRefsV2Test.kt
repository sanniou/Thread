package ai.saniou.coreui.v2.content

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `>>No.N` quote chips: the grammar is narrow on purpose (a bare `12楼` is prose), and the
 * chip must carry the floor number, not the whole line.
 */
class QuoteRefsV2Test {

    private fun refs(source: String): List<Pair<String, Long>> {
        val text = buildAnnotatedString { append(source) }.withQuoteRefsV2(
            style = SpanStyle(color = Color.Red),
            onQuoteRef = {},
        )
        return text.getLinkAnnotations(0, text.length).mapNotNull { annotation ->
            val link = annotation.item as? LinkAnnotation.Clickable ?: return@mapNotNull null
            val tag = link.tag
            val floor = tag.substringAfter("quote-ref:").toLongOrNull() ?: return@mapNotNull null
            tag to floor
        }
    }

    @Test
    fun noDotFormIsALink() {
        assertEquals(listOf("quote-ref:12" to 12L), refs("引用 >>No.12 楼"))
    }

    @Test
    fun hashAndBareFormsAreLinks() {
        assertEquals(listOf("quote-ref:7" to 7L), refs(">>#7"))
        assertEquals(listOf("quote-ref:9" to 9L), refs(">>9"))
    }

    @Test
    fun multipleRefsAreAllLinked() {
        assertEquals(
            listOf("quote-ref:1" to 1L, "quote-ref:20" to 20L),
            refs(">>No.1 和 >>20"),
        )
    }

    @Test
    fun aBareFloorWordIsProse() {
        assertTrue(refs("12楼说得对").isEmpty())
        assertTrue(refs(">>abc").isEmpty())
    }

    @Test
    fun theChipKeepsTheSurroundingStyles() {
        val text = buildAnnotatedString {
            withStyle(SpanStyle(color = Color.Blue)) { append("看 >>No.3") }
        }.withQuoteRefsV2(SpanStyle(color = Color.Red), onQuoteRef = {})

        assertEquals("看 >>No.3", text.text)
        assertEquals(1, text.getLinkAnnotations(0, text.length).size)
    }

    @Test
    fun aMissingHeadingIsNotMarked() {
        val text = buildAnnotatedString { append("正文没有这个标题") }
            .withHeadingMarkerV2("不存在", SpanStyle(color = Color.Red))

        assertEquals("正文没有这个标题", text.text)
        assertTrue(text.spanStyles.isEmpty())
    }

    @Test
    fun theHeadingMarkerCoversTheWholeHeading() {
        val text = buildAnnotatedString { append("前言 安装步骤 后记") }
            .withHeadingMarkerV2("安装步骤", SpanStyle(color = Color.Red))

        assertEquals(1, text.spanStyles.size)
        assertEquals(3, text.spanStyles.single().start)
        assertEquals(7, text.spanStyles.single().end)
    }
}
