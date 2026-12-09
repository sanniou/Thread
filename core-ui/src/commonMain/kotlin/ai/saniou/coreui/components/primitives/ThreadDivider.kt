package ai.saniou.coreui.components.primitives

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.theme.ThreadTheme

/** Line weight for [ThreadDivider]. Decorative separators use [Hairline]. */
enum class ThreadDividerTone { Hairline, Strong }

/** Inset presets from spec P02. */
enum class ThreadDividerInset { None, Start16, Start64 }

enum class ThreadDividerOrientation { Horizontal, Vertical }

/**
 * P02 Divider: exactly 1dp, [ThreadDividerTone.Hairline] by default. No 0.5dp,
 * no alpha borders, never the only boundary of a control.
 */
@Composable
fun ThreadDivider(
    modifier: Modifier = Modifier,
    tone: ThreadDividerTone = ThreadDividerTone.Hairline,
    inset: ThreadDividerInset = ThreadDividerInset.None,
    orientation: ThreadDividerOrientation = ThreadDividerOrientation.Horizontal,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val color = when (tone) {
        ThreadDividerTone.Hairline -> colors.hairline
        ThreadDividerTone.Strong -> colors.lineStrong
    }
    val insetDp = when (inset) {
        ThreadDividerInset.None -> spacing.s0
        ThreadDividerInset.Start16 -> spacing.s5
        ThreadDividerInset.Start64 -> 64.dp
    }
    when (orientation) {
        ThreadDividerOrientation.Horizontal -> Box(
            modifier = modifier
                .fillMaxWidth()
                .height(1.dp)
                .padding(start = insetDp)
                .background(color),
        )

        ThreadDividerOrientation.Vertical -> Box(
            modifier = modifier
                .fillMaxHeight()
                .width(1.dp)
                .padding(top = insetDp)
                .background(color),
        )
    }
}
