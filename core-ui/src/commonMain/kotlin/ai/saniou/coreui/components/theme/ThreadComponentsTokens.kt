package ai.saniou.coreui.components.theme

import ai.saniou.coreui.design.tokens.ThreadTheme as DesignThreadTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * Hands the active canonical scheme to the component stack.
 *
 * The reader installs `design.tokens.ThreadTheme`; a component that still reads
 * [LocalThreadColors] (popovers, sheets, toasts) would otherwise fall back to its own
 * static `ThreadColors.Paper` default and paint a light palette inside a dark window.
 * This bridge projects the installed scheme through [ThreadColors.from], so both stacks
 * resolve one palette — the convergence the token slice asks for, without deleting the
 * component locals yet.
 *
 * Spacing and radii need no bridge: the component ladders already mirror the canonical
 * values (`ThreadTokenConvergenceTest` is the gate).
 */
@Composable
fun ThreadComponentsTokens(content: @Composable () -> Unit) {
    val scheme = DesignThreadTheme.colors
    CompositionLocalProvider(
        LocalThreadColors provides ThreadColors.from(scheme),
        content = content,
    )
}
