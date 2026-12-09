package ai.saniou.coreui.components.primitives

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.theme.ThreadTheme

/**
 * P20 inline spinner. Use it inline (buttons, rows, "syncing") only; waits longer
 * than ~2s use [ThreadSkeletonLine] instead. Reduced motion renders a static arc.
 */
@Composable
fun ThreadSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    color: Color = ThreadTheme.colors.accent,
    strokeWidth: Dp = 2.dp,
) {
    val motion = ThreadTheme.motion
    val rotation = if (motion.reducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "thread-spinner")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
            ),
            label = "thread-spinner-rotation",
        )
        value
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
    ) {
        val stroke = strokeWidth.toPx().coerceAtMost(this.size.minDimension / 3f)
        val inset = stroke / 2f
        drawArc(
            color = color,
            startAngle = rotation - 90f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(this.size.width - stroke, this.size.height - stroke),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}
