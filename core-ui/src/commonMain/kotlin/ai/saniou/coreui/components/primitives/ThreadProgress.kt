package ai.saniou.coreui.components.primitives

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.theme.ThreadTheme

/**
 * P20 Progress: a 2dp linear bar in determinate and indeterminate modes.
 *
 * [fraction] is null when the transport cannot report bytes; the bar then animates
 * without a percentage and exposes [ProgressBarRangeInfo.Indeterminate], which is the
 * honest state. A determinate bar never animates its fill: the value is exactly what
 * the uploader measured. Reduced motion renders a static track in both modes.
 */
@Composable
fun ThreadProgressBar(
    fraction: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 2.dp,
    color: Color = ThreadTheme.colors.accent,
    trackColor: Color = ThreadTheme.colors.hairline,
) {
    val motion = ThreadTheme.motion
    val indeterminateOffset = if (fraction == null && !motion.reducedMotion) {
        val transition = rememberInfiniteTransition(label = "thread-progress")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100, easing = LinearEasing),
            ),
            label = "thread-progress-offset",
        )
        value
    } else {
        0f
    }
    val rangeInfo = if (fraction == null) {
        ProgressBarRangeInfo.Indeterminate
    } else {
        ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f, 0)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics { progressBarRangeInfo = rangeInfo },
    ) {
        val barHeight = this.size.height
        drawRect(color = trackColor, topLeft = Offset.Zero, size = Size(this.size.width, barHeight))
        if (fraction != null) {
            drawRect(
                color = color,
                topLeft = Offset.Zero,
                size = Size(this.size.width * fraction.coerceIn(0f, 1f), barHeight),
            )
        } else {
            val segment = this.size.width * 0.35f
            val start = (this.size.width + segment) * indeterminateOffset - segment
            drawRect(
                color = color,
                topLeft = Offset(start, 0f),
                size = Size(segment, barHeight),
            )
        }
    }
}
