package ai.saniou.coreui.atoms

import ai.saniou.coreui.foundation.ThreadBorderStrength
import ai.saniou.coreui.foundation.threadBorderColor
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Hairline separator.
 *
 * Only one thickness exists; use [strength] to change opacity and [insetStart] /
 * [insetEnd] to align the line with text instead of the card edge.
 */
@Composable
fun ThreadDivider(
    modifier: Modifier = Modifier,
    insetStart: Dp = 0.dp,
    insetEnd: Dp = 0.dp,
    strength: ThreadBorderStrength = ThreadBorderStrength.Subtle,
) {
    HorizontalDivider(
        modifier = modifier.fillMaxWidth().padding(start = insetStart, end = insetEnd),
        thickness = 0.5.dp,
        color = threadBorderColor(strength),
    )
}

/** Vertical variant of [ThreadDivider] for toolbars and split rows. */
@Composable
fun ThreadVerticalDivider(
    modifier: Modifier = Modifier,
    height: Dp = 24.dp,
    strength: ThreadBorderStrength = ThreadBorderStrength.Subtle,
) {
    VerticalDivider(
        modifier = modifier.height(height),
        thickness = 0.5.dp,
        color = threadBorderColor(strength),
    )
}
