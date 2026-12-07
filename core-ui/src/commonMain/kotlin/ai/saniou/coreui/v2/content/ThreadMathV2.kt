package ai.saniou.coreui.v2.content

import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
 * The parser is deliberately separate from the composable: [MathTexV2.parse] is pure and a
 * test can assert the tree without a Compose runtime.
 */
internal sealed interface MathNodeV2 {

    data class Run(val text: String) : MathNodeV2

    data class Group(val body: List<MathNodeV2>) : MathNodeV2

    data class Frac(val numerator: List<MathNodeV2>, val denominator: List<MathNodeV2>) : MathNodeV2

    data class Sqrt(val body: List<MathNodeV2>) : MathNodeV2

    data class Script(
        val base: List<MathNodeV2>,
        val superscript: List<MathNodeV2>?,
        val subscript: List<MathNodeV2>?,
    ) : MathNodeV2
}

internal object MathTexV2 {

    fun parse(tex: String): List<MathNodeV2> = MathParserV2(tex).parseAll()
}

private class MathParserV2(private val source: String) {

    private var index = 0

    fun parseAll(): List<MathNodeV2> = parseSequence(stop = null)

    private fun parseSequence(stop: Char?): List<MathNodeV2> {
        val nodes = mutableListOf<MathNodeV2>()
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
                    nodes += MathNodeV2.Group(parseSequence('}'))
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
                    nodes += MathNodeV2.Run(" ")
                }
                c.isWhitespace() -> {
                    index++
                    if (nodes.lastOrNull() !is MathNodeV2.Run) nodes += MathNodeV2.Run(" ")
                }
                else -> nodes += MathNodeV2.Run(readRun())
            }
        }
        return nodes
    }

    private fun attach(nodes: MutableList<MathNodeV2>, superscript: Boolean): MathNodeV2 {
        val base = nodes.removeLastOrNull()
        val argument = argument()
        val previous = base as? MathNodeV2.Script
        return if (previous != null) {
            previous.copy(
                superscript = if (superscript) argument else previous.superscript,
                subscript = if (superscript) previous.subscript else argument,
            )
        } else {
            MathNodeV2.Script(
                base = listOfNotNull(base),
                superscript = if (superscript) argument else null,
                subscript = if (superscript) null else argument,
            )
        }
    }

    private fun argument(): List<MathNodeV2> {
        while (index < source.length && source[index].isWhitespace()) index++
        if (index >= source.length) return emptyList()
        return when (source[index]) {
            '{' -> {
                index++
                parseSequence('}')
            }
            '\\' -> listOf(command())
            else -> listOf(MathNodeV2.Run(source[index++].toString()))
        }
    }

    private fun command(): MathNodeV2 {
        index++ // backslash
        if (index >= source.length) return MathNodeV2.Run("\\")
        val start = index
        if (!source[index].isLetter()) {
            index++
            val symbol = source.substring(start, index)
            return MathNodeV2.Run(ESCAPED[symbol] ?: symbol)
        }
        while (index < source.length && source[index].isLetter()) index++
        val name = source.substring(start, index)
        return when (name) {
            "frac", "dfrac", "tfrac" -> MathNodeV2.Frac(argument(), argument())
            "sqrt" -> {
                if (index < source.length && source[index] == '[') {
                    while (index < source.length && source[index] != ']') index++
                    if (index < source.length) index++
                }
                MathNodeV2.Sqrt(argument())
            }
            "text", "mathrm", "operatorname" -> MathNodeV2.Run(rawGroup())
            "left", "right" -> MathNodeV2.Run(argument().joinToString("") { it.plainText() })
            "quad", "qquad", ",", ";", ":", "!" -> MathNodeV2.Run(" ")
            else -> MathNodeV2.Run(SYMBOLS[name] ?: "\\$name")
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

private fun MathNodeV2.plainText(): String = when (this) {
    is MathNodeV2.Run -> text
    is MathNodeV2.Group -> body.joinToString("") { it.plainText() }
    is MathNodeV2.Frac -> "${numerator.joinToString("") { it.plainText() }}/${denominator.joinToString("") { it.plainText() }}"
    is MathNodeV2.Sqrt -> "√${body.joinToString("") { it.plainText() }}"
    is MathNodeV2.Script -> base.joinToString("") { it.plainText() }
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
fun ThreadMathV2(
    tex: String,
    display: Boolean,
    modifier: Modifier = Modifier,
    color: Color = ThreadThemeV2.colors.ink,
    style: TextStyle = ThreadThemeV2.typography.postBody,
) {
    val nodes = remember(tex) { MathTexV2.parse(tex) }
    val textStyle = if (display) style else style.copy(fontSize = style.fontSize * 0.95f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = ThreadThemeV2.colors.surfaceSunken,
                shape = RoundedCornerShape(6.dp),
            )
            .padding(ThreadThemeV2.spacing.s3),
        contentAlignment = if (display) Alignment.Center else Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            MathNodesV2(nodes, textStyle, color)
        }
    }
}

@Composable
private fun MathNodesV2(nodes: List<MathNodeV2>, style: TextStyle, color: Color) {
    nodes.forEach { node ->
        when (node) {
            is MathNodeV2.Run -> Text(text = node.text, style = style, color = color, softWrap = false)
            is MathNodeV2.Group -> MathNodesV2(node.body, style, color)
            is MathNodeV2.Frac -> FractionV2(node, style, color)
            is MathNodeV2.Sqrt -> SqrtV2(node, style, color)
            is MathNodeV2.Script -> ScriptV2(node, style, color)
        }
    }
}

@Composable
private fun FractionV2(node: MathNodeV2.Frac, style: TextStyle, color: Color) {
    val small = style.copy(fontSize = style.fontSize * 0.85f)
    Column(
        modifier = Modifier.width(IntrinsicSize.Max),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            MathNodesV2(node.numerator, small, color)
        }
        HorizontalDivider(
            modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
            thickness = 1.dp,
            color = color.copy(alpha = 0.7f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            MathNodesV2(node.denominator, small, color)
        }
    }
}

@Composable
private fun SqrtV2(node: MathNodeV2.Sqrt, style: TextStyle, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = "√", style = style, color = color, softWrap = false)
        Column(modifier = Modifier.width(IntrinsicSize.Max)) {
            HorizontalDivider(thickness = 1.dp, color = color.copy(alpha = 0.7f))
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                MathNodesV2(node.body, style, color)
            }
        }
    }
}

@Composable
private fun ScriptV2(node: MathNodeV2.Script, style: TextStyle, color: Color) {
    val small = style.copy(fontSize = style.fontSize * 0.72f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
            MathNodesV2(node.base, style, color)
        }
        Column {
            node.superscript?.let { script ->
                MathNodesV2(script, small, color)
            }
            node.subscript?.let { script ->
                Row(Modifier.padding(top = 2.dp)) {
                    MathNodesV2(script, small, color)
                }
            }
        }
    }
}
