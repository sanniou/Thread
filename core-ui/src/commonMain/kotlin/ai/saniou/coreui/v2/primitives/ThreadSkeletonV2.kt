package ai.saniou.coreui.v2.primitives

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/**
 * P21 skeleton fill.
 *
 * Shimmer only when motion is allowed and the palette permits gradients. AMOLED
 * pulses opacity 0.6 → 1.0 at 900ms; reduced motion renders a static fill.
 */
@Composable
private fun Modifier.threadSkeletonFillV2(radius: Dp): Modifier {
    val colors = ThreadThemeV2.colors
    val motion = ThreadThemeV2.motion
    val shape = RoundedCornerShape(radius)
    if (motion.reducedMotion) {
        return background(colors.skeletonBase, shape)
    }
    if (!colors.shimmerEnabled) {
        val transition = rememberInfiniteTransition(label = "thread-skeleton-pulse")
        val alpha by transition.animateFloat(
            initialValue = 0.6f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "thread-skeleton-alpha",
        )
        return background(colors.skeletonBase.copy(alpha = alpha), shape)
    }
    val transition = rememberInfiniteTransition(label = "thread-skeleton-shimmer")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = motion.skeletonMs, easing = LinearEasing),
        ),
        label = "thread-skeleton-progress",
    )
    return drawBehind {
        val width = size.width
        if (width <= 0f) return@drawBehind
        val brush = Brush.linearGradient(
            colors = listOf(colors.skeletonBase, colors.skeletonSheen, colors.skeletonBase),
            start = Offset((progress * 2f - 1f) * width, 0f),
            end = Offset(progress * 2f * width, 0f),
        )
        drawRoundRect(
            brush = brush,
            cornerRadius = CornerRadius(radius.toPx()),
            size = size,
        )
    }
}

/** A shimmer/pulse line; widths are fractions so layout never depends on content. */
@Composable
fun ThreadSkeletonLine(
    modifier: Modifier = Modifier,
    widthFraction: Float = 1f,
    height: Dp = 12.dp,
) {
    Box(
        modifier = modifier
            .fillMaxWidth(widthFraction.coerceIn(0.01f, 1f))
            .height(height)
            .threadSkeletonFillV2(4.dp),
    )
}

/** A block placeholder with the 8dp block radius. */
@Composable
fun ThreadSkeletonBlock(
    modifier: Modifier = Modifier,
    widthFraction: Float = 1f,
    height: Dp = 120.dp,
) {
    Box(
        modifier = modifier
            .fillMaxWidth(widthFraction.coerceIn(0.01f, 1f))
            .height(height)
            .threadSkeletonFillV2(8.dp),
    )
}

/** A circular avatar placeholder. */
@Composable
fun ThreadSkeletonAvatar(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size / 2))
            .threadSkeletonFillV2(size / 2),
    )
}

/**
 * C20 row skeleton: avatar 24 + two lines (80% / 50%), reserved at the density
 * row height so content landing never shifts the list.
 */
@Composable
fun ThreadSkeletonRow(modifier: Modifier = Modifier) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(spacing.density.topicRowHeight)
            .padding(horizontal = spacing.s5, vertical = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.gapRow),
    ) {
        ThreadSkeletonAvatar(size = 24.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadSkeletonLine(widthFraction = 0.8f, height = 13.dp)
            ThreadSkeletonLine(widthFraction = 0.5f, height = 10.dp)
        }
    }
}

/** C20 post skeleton: avatar 32 + name 30% + 3 body lines (100 / 96 / 72%). */
@Composable
fun ThreadSkeletonPost(modifier: Modifier = Modifier) {
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s5),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.gapRow),
        ) {
            ThreadSkeletonAvatar(size = 32.dp)
            ThreadSkeletonLine(modifier = Modifier.width(96.dp), height = 12.dp)
        }
        ThreadSkeletonLine(height = 13.dp)
        ThreadSkeletonLine(widthFraction = 0.96f, height = 13.dp)
        ThreadSkeletonLine(widthFraction = 0.72f, height = 13.dp)
    }
}
