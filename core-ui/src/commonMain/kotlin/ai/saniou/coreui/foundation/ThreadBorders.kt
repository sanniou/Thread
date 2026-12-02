package ai.saniou.coreui.foundation

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Border tokens: one hairline width and three opacity steps.
 *
 * Borders carry hierarchy instead of shadows; every surface that needs an edge
 * must use [threadBorder] so the alpha stays consistent.
 */
@Immutable
object ThreadBorders {
    /** Single hairline width used by dividers, cards and panes. */
    val hairline: Dp = 0.5.dp

    /** Barely-there separation for adjacent panes. */
    const val subtleAlpha: Float = 0.28f

    /** Default card and section edge. */
    const val softAlpha: Float = 0.40f

    /** Emphasis edge for selected or modal surfaces. */
    const val strongAlpha: Float = 0.65f
}

/** Visual weight of a [ThreadBorders] hairline. */
enum class ThreadBorderStrength { Subtle, Soft, Strong }

/** Opacity applied to `outlineVariant` for this strength. */
val ThreadBorderStrength.alpha: Float
    get() = when (this) {
        ThreadBorderStrength.Subtle -> ThreadBorders.subtleAlpha
        ThreadBorderStrength.Soft -> ThreadBorders.softAlpha
        ThreadBorderStrength.Strong -> ThreadBorders.strongAlpha
    }

/**
 * Hairline border for the given [strength].
 *
 * The color defaults to `MaterialTheme.colorScheme.outlineVariant`, so light and
 * dark themes stay in sync without per-page color math.
 */
@Composable
fun threadBorder(
    strength: ThreadBorderStrength = ThreadBorderStrength.Soft,
    color: Color = MaterialTheme.colorScheme.outlineVariant,
): BorderStroke = BorderStroke(ThreadBorders.hairline, color.copy(alpha = strength.alpha))

/** Color-only variant for callers that draw borders themselves (canvas, dividers). */
@Composable
fun threadBorderColor(
    strength: ThreadBorderStrength = ThreadBorderStrength.Soft,
    color: Color = MaterialTheme.colorScheme.outlineVariant,
): Color = color.copy(alpha = strength.alpha)
