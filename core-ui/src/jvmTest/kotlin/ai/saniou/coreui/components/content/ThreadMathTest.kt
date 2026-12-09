package ai.saniou.coreui.components.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The TeX subset the reading surface renders. Unknown commands must survive as literal text:
 * a formula the parser cannot model is still readable, never silently blank.
 */
class ThreadMathTest {

    @Test
    fun aFractionCarriesBothArguments() {
        val nodes = MathTex.parse("""\frac{1}{2}""")

        val fraction = assertIs<MathNode.Frac>(nodes.single())
        assertEquals("1", fraction.numerator.single().plainTextForTest())
        assertEquals("2", fraction.denominator.single().plainTextForTest())
    }

    @Test
    fun aSuperscriptAttachesToItsBase() {
        val nodes = MathTex.parse("x^2")

        val script = assertIs<MathNode.Script>(nodes.single())
        assertEquals("x", script.base.single().plainTextForTest())
        assertEquals("2", script.superscript?.single()?.plainTextForTest())
        assertEquals(null, script.subscript)
    }

    @Test
    fun aSubscriptAndSuperscriptShareOneBase() {
        val nodes = MathTex.parse("x_i^2")

        val script = assertIs<MathNode.Script>(nodes.single())
        assertEquals("x", script.base.single().plainTextForTest())
        assertEquals("2", script.superscript?.single()?.plainTextForTest())
        assertEquals("i", script.subscript?.single()?.plainTextForTest())
    }

    @Test
    fun aSquareRootWrapsItsBody() {
        val nodes = MathTex.parse("""\sqrt{x+1}""")

        val root = assertIs<MathNode.Sqrt>(nodes.single())
        assertEquals("x+1", root.body.joinToString("") { it.plainTextForTest() })
    }

    @Test
    fun greekLettersAndOperatorsUseTheirSymbols() {
        val nodes = MathTex.parse("""\alpha \le \beta \times \gamma""")

        assertEquals("α≤β×γ", nodes.joinToString("") { it.plainTextForTest() })
    }

    @Test
    fun anUnknownCommandIsKeptVerbatim() {
        val nodes = MathTex.parse("""\unknown{x}""")

        assertEquals("""\unknown""", nodes.first().plainTextForTest())
        assertTrue(nodes.size >= 1)
    }

    @Test
    fun mermaidUrlIsBase64UrlOfTheSource() {
        assertEquals(
            "https://mermaid.ink/img/Z3JhcGggVEQ7?theme=default",
            mermaidImageUrl("graph TD;"),
        )
    }
}

private fun MathNode.plainTextForTest(): String = when (this) {
    is MathNode.Run -> text
    is MathNode.Group -> body.joinToString("") { it.plainTextForTest() }
    is MathNode.Frac ->
        numerator.joinToString("") { it.plainTextForTest() } + "/" +
            denominator.joinToString("") { it.plainTextForTest() }
    is MathNode.Sqrt -> "√" + body.joinToString("") { it.plainTextForTest() }
    is MathNode.Script -> base.joinToString("") { it.plainTextForTest() }
}
