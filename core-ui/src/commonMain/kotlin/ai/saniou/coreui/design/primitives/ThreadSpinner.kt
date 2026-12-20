package ai.saniou.coreui.design.primitives

import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The design stack's static indeterminate arc.
 *
 * Replaces the legacy `components.primitives.ThreadSpinner` for new pages; it keeps the
 * same "no infinite spin" rule as [ThreadArcSpinner] so reduced motion needs no special
 * path. Colour defaults to the scheme's inkSecondary.
 */
@Composable
fun ThreadSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: androidx.compose.ui.graphics.Color = ThreadTheme.colors.inkSecondary,
) {
    ThreadArcSpinner(color = color, modifier = modifier, diameter = size)
}
