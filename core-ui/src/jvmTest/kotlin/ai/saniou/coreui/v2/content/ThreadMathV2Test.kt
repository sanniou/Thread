package ai.saniou.coreui.v2.content

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The TeX subset the reading surface renders. Unknown commands must survive as literal text:
 * a formula the parser cannot model is still readable, never silently blank.
 */
class ThreadMathV2Test {

    @Test
    fun aFractionCarriesBothArguments() {
        val nodes = MathTexV2.parse("""\frac{1}{2}""")

        val fraction = assertIs<MathNodeV2.Frac>(nodes.single())
        assertEquals("1", fraction.numerator.single().plainTextForTest())
        assertEquals("2", fraction.denominator.single().plainTextForTest())
    }

    @Test
    fun aSuperscriptAttachesToItsBase() {
        val nodes = MathTexV2.parse("x^2")

        val script = assertIs<MathNodeV2.Script>(nodes.single())
        assertEquals("x", script.base.single().plainTextForTest())
        assertEquals("2", script.superscript?.single()?.plainTextForTest())
        assertEquals(null, script.subscript)
    }

    @Test
    fun aSubscriptAndSuperscriptShareOneBase() {
        val nodes = MathTexV2.parse("x_i^2")

        val script = assertIs<MathNodeV2.Script>(nodes.single())
        assertEquals("x", script.base.single().plainTextForTest())
        assertEquals("2", script.superscript?.single()?.plainTextForTest())
        assertEquals("i", script.subscript?.single()?.plainTextForTest())
    }

    @Test
    fun aSquareRootWrapsItsBody() {
        val nodes = MathTexV2.parse("""\sqrt{x+1}""")

        val root = assertIs<MathNodeV2.Sqrt>(nodes.single())
        assertEquals("x+1", root.body.joinToString("") { it.plainTextForTest() })
    }

    @Test
    fun greekLettersAndOperatorsUseTheirSymbols() {
        val nodes = MathTexV2.parse("""\alpha \le \beta \times \gamma""")

        assertEquals("α≤β×γ", nodes.joinToString("") { it.plainTextForTest() })
    }

    @Test
    fun anUnknownCommandIsKeptVerbatim() {
        val nodes = MathTexV2.parse("""\unknown{x}""")

        assertEquals("""\unknown""", nodes.first().plainTextForTest())
        assertTrue(nodes.size >= 1)
    }

    @Test
    fun mermaidUrlIsBase64UrlOfTheSource() {
        assertEquals(
            "https://mermaid.ink/img/Z3JhcGggVEQ7?theme=default",
            mermaidImageUrlV2("graph TD;"),
        )
    }
}

private fun MathNodeV2.plainTextForTest(): String = when (this) {
    is MathNodeV2.Run -> text
    is MathNodeV2.Group -> body.joinToString("") { it.plainTextForTest() }
    is MathNodeV2.Frac ->
        numerator.joinToString("") { it.plainTextForTest() } + "/" +
            denominator.joinToString("") { it.plainTextForTest() }
    is MathNodeV2.Sqrt -> "√" + body.joinToString("") { it.plainTextForTest() }
    is MathNodeV2.Script -> base.joinToString("") { it.plainTextForTest() }
}
