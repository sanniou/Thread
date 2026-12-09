package ai.saniou.coreui.components.content

import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/**
 * A small TeX renderer for Discourse math spans.
 *
 * The reference app renders math with `flutter_math_fork`
 * (`CFluxDo/packages/fluxdo_render/lib/src/render/math_handler.dart`), a Flutter-only
 * package; its own fallback when the builder is not installed is monospace source. Thread
 * has no Compose Multiplatform TeX library, so this file implements the subset forum math
 * actually uses — fractions, roots, super/subscripts, Greek letters and operators — and
 * prints any other command literally (`\unknown`) instead of dropping it.
 *
 * The parser is deliberately separate from the composable: [MathTex.parse] is pure and a
 * test can assert the tree without a Compose runtime.
 */
internal sealed interface MathNode {

    data class Run(val text: String) : MathNode

    data class Group(val body: List<MathNode>) : MathNode

    data class Frac(val numerator: List<MathNode>, val denominator: List<MathNode>) : MathNode

    data class Sqrt(val body: List<MathNode>) : MathNode

    data class Script(
        val base: List<MathNode>,
        val superscript: List<MathNode>?,
        val subscript: List<MathNode>?,
    ) : MathNode
}

internal object MathTex {

    fun parse(tex: String): List<MathNode> = MathParser(tex).parseAll()
}

private class MathParser(private val source: String) {

    private var index = 0

    fun parseAll(): List<MathNode> = parseSequence(stop = null)

    private fun parseSequence(stop: Char?): List<MathNode> {
        val nodes = mutableListOf<MathNode>()
        while (index < source.length) {
            val c = source[index]
            if (stop != null && c == stop) {
                index++
                return nodes
            }
            when {
                c == '\\' -> nodes += command()
                c == '{' -> {
                    index++
                    nodes += MathNode.Group(parseSequence('}'))
                }
                c == '}' -> {
                    index++
                    return nodes
                }
                c == '^' -> {
                    index++
                    nodes += attach(nodes, superscript = true)
                }
                c == '_' -> {
                    index++
                    nodes += attach(nodes, superscript = false)
                }
                c == '&' || c == '$' -> index++
                c == '~' -> {
                    index++
                    nodes += MathNode.Run(" ")
                }
                c.isWhitespace() -> {
                    index++
                    if (nodes.lastOrNull() !is MathNode.Run) nodes += MathNode.Run(" ")
                }
                else -> nodes += MathNode.Run(readRun())
            }
        }
        return nodes
    }

    private fun attach(nodes: MutableList<MathNode>, superscript: Boolean): MathNode {
        val base = nodes.removeLastOrNull()
        val argument = argument()
        val previous = base as? MathNode.Script
        return if (previous != null) {
            previous.copy(
                superscript = if (superscript) argument else previous.superscript,
                subscript = if (superscript) previous.subscript else argument,
            )
        } else {
            MathNode.Script(
                base = listOfNotNull(base),
                superscript = if (superscript) argument else null,
                subscript = if (superscript) null else argument,
            )
        }
    }

    private fun argument(): List<MathNode> {
        while (index < source.length && source[index].isWhitespace()) index++
        if (index >= source.length) return emptyList()
        return when (source[index]) {
            '{' -> {
                index++
                parseSequence('}')
            }
            '\\' -> listOf(command())
            else -> listOf(MathNode.Run(source[index++].toString()))
        }
    }

    private fun command(): MathNode {
        index++ // backslash
        if (index >= source.length) return MathNode.Run("\\")
        val start = index
        if (!source[index].isLetter()) {
            index++
            val symbol = source.substring(start, index)
            return MathNode.Run(ESCAPED[symbol] ?: symbol)
        }
        while (index < source.length && source[index].isLetter()) index++
        val name = source.substring(start, index)
        return when (name) {
            "frac", "dfrac", "tfrac" -> MathNode.Frac(argument(), argument())
            "sqrt" -> {
                if (index < source.length && source[index] == '[') {
                    while (index < source.length && source[index] != ']') index++
                    if (index < source.length) index++
                }
                MathNode.Sqrt(argument())
            }
            "text", "mathrm", "operatorname" -> MathNode.Run(rawGroup())
            "left", "right" -> MathNode.Run(argument().joinToString("") { it.plainText() })
            "quad", "qquad", ",", ";", ":", "!" -> MathNode.Run(" ")
            else -> MathNode.Run(SYMBOLS[name] ?: "\\$name")
        }
    }

    /** `\text{…}` keeps its content verbatim, including spaces. */
    private fun rawGroup(): String {
        while (index < source.length && source[index].isWhitespace()) index++
        if (index >= source.length || source[index] != '{') return ""
        index++
        val start = index
        var depth = 1
        while (index < source.length && depth > 0) {
            when (source[index]) {
                '{' -> depth++
                '}' -> depth--
            }
            if (depth > 0) index++
        }
        val text = source.substring(start, index)
        if (index < source.length) index++
        return text
    }

    private fun readRun(): String {
        val start = index
        while (index < source.length) {
            val c = source[index]
            if (c.isWhitespace() || c in "\\{}^_&$~") break
            index++
        }
        return source.substring(start, index)
    }
}

private fun MathNode.plainText(): String = when (this) {
    is MathNode.Run -> text
    is MathNode.Group -> body.joinToString("") { it.plainText() }
    is MathNode.Frac -> "${numerator.joinToString("") { it.plainText() }}/${denominator.joinToString("") { it.plainText() }}"
    is MathNode.Sqrt -> "√${body.joinToString("") { it.plainText() }}"
    is MathNode.Script -> base.joinToString("") { it.plainText() }
}

private val SYMBOLS: Map<String, String> = mapOf(
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε",
    "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η", "theta" to "θ", "vartheta" to "ϑ",
    "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "nu" to "ν",
    "xi" to "ξ", "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ",
    "upsilon" to "υ", "phi" to "φ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ",
    "omega" to "ω", "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
    "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Phi" to "Φ", "Psi" to "Ψ",
    "Omega" to "Ω", "times" to "×", "cdot" to "·", "div" to "÷", "pm" to "±",
    "mp" to "∓", "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥",
    "ne" to "≠", "neq" to "≠", "approx" to "≈", "equiv" to "≡", "infty" to "∞",
    "sum" to "∑", "prod" to "∏", "int" to "∫", "partial" to "∂", "nabla" to "∇",
    "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "Rightarrow" to "⇒",
    "in" to "∈", "notin" to "∉", "subset" to "⊂", "cup" to "∪", "cap" to "∩",
    "forall" to "∀", "exists" to "∃", "angle" to "∠", "degree" to "°",
    "ldots" to "…", "cdots" to "⋯", "prime" to "′",
)

private val ESCAPED: Map<String, String> = mapOf(
    "{" to "{", "}" to "}", "%" to "%", "_" to "_", "&" to "&", "#" to "#", "$" to "$",
)

/**
 * One math span. [display] centers a block formula and uses the body type size; inline math
 * stays on the reading line's scale.
 */
@Composable
fun ThreadMath(
    tex: String,
    display: Boolean,
    modifier: Modifier = Modifier,
    color: Color = ThreadTheme.colors.ink,
    style: TextStyle = ThreadTheme.typography.postBody,
) {
    val nodes = remember(tex) { MathTex.parse(tex) }
    val textStyle = if (display) style else style.copy(fontSize = style.fontSize * 0.95f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = ThreadTheme.colors.surfaceSunken,
                shape = RoundedCornerShape(6.dp),
            )
            .padding(ThreadTheme.spacing.s3),
        contentAlignment = if (display) Alignment.Center else Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            MathNodes(nodes, textStyle, color)
        }
    }
}

@Composable
private fun MathNodes(nodes: List<MathNode>, style: TextStyle, color: Color) {
    nodes.forEach { node ->
        when (node) {
            is MathNode.Run -> Text(text = node.text, style = style, color = color, softWrap = false)
            is MathNode.Group -> MathNodes(node.body, style, color)
            is MathNode.Frac -> Fraction(node, style, color)
            is MathNode.Sqrt -> Sqrt(node, style, color)
            is MathNode.Script -> Script(node, style, color)
        }
    }
}

@Composable
private fun Fraction(node: MathNode.Frac, style: TextStyle, color: Color) {
    val small = style.copy(fontSize = style.fontSize * 0.85f)
    Column(
        modifier = Modifier.width(IntrinsicSize.Max),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            MathNodes(node.numerator, small, color)
        }
        HorizontalDivider(
            modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
            thickness = 1.dp,
            color = color.copy(alpha = 0.7f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            MathNodes(node.denominator, small, color)
        }
    }
}

@Composable
private fun Sqrt(node: MathNode.Sqrt, style: TextStyle, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = "√", style = style, color = color, softWrap = false)
        Column(modifier = Modifier.width(IntrinsicSize.Max)) {
            HorizontalDivider(thickness = 1.dp, color = color.copy(alpha = 0.7f))
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                MathNodes(node.body, style, color)
            }
        }
    }
}

@Composable
private fun Script(node: MathNode.Script, style: TextStyle, color: Color) {
    val small = style.copy(fontSize = style.fontSize * 0.72f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            MathNodes(node.base, style, color)
        }
        Column {
            node.superscript?.let { script ->
                MathNodes(script, small, color)
            }
            node.subscript?.let { script ->
                Row(Modifier.padding(top = 2.dp)) {
                    MathNodes(script, small, color)
                }
            }
        }
    }
}
