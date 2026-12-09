package ai.saniou.coreui.design.primitives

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme

/** Empty vs error: same geometry, different copy, action set and accent. */
enum class ThreadEmptyKind { Empty, Error }

/**
 * Empty or error state (contract §4/§7): one sentence of reason, one primary
 * action, optionally a secondary diagnostic entry. Never a dead end and never a
 * fake number.
 */
@Composable
fun ThreadEmpty(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    kind: ThreadEmptyKind = ThreadEmptyKind.Empty,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing

    Column(
        modifier = modifier
            .widthIn(max = ThreadLayout.emptyMaxWidth)
            .padding(spacing.s24),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        if (icon != null) icon()
        BasicText(
            text = title,
            style = typography.display.copy(
                color = if (kind == ThreadEmptyKind.Error) colors.danger else colors.ink,
                textAlign = TextAlign.Center,
            ),
        )
        BasicText(
            text = message,
            style = typography.body.copy(
                color = colors.inkSecondary,
                textAlign = TextAlign.Center,
            ),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            if (actionLabel != null && onAction != null) {
                ThreadButton(
                    text = actionLabel,
                    onClick = onAction,
                    variant = if (kind == ThreadEmptyKind.Error) ThreadButtonVariant.Danger else ThreadButtonVariant.Primary,
                )
            }
            if (secondaryLabel != null && onSecondary != null) {
                ThreadButton(
                    text = secondaryLabel,
                    onClick = onSecondary,
                    variant = ThreadButtonVariant.Ghost,
                )
            }
        }
    }
}

/**
 * The one skeleton fill of the system: a diagonal sheen travelling across the token set's
 * `skeletonBase` / `skeletonSheen` colours. Under reduced motion it is a flat base fill, so
 * a placeholder never animates — image tiles and text skeletons share this exact brush.
 */
@Composable
fun threadSkeletonBrush(): Brush {
    val colors = ThreadTheme.colors
    val motion = ThreadTheme.motion
    if (!motion.shimmerEnabled) return SolidColor(colors.skeletonBase)
    val transition = rememberInfiniteTransition(label = "thread-skeleton")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "thread-skeleton-sheen",
    )
    val travel = 320f
    return Brush.linearGradient(
        colors = listOf(colors.skeletonBase, colors.skeletonSheen, colors.skeletonBase),
        start = Offset(progress * travel * 2f - travel, 0f),
        end = Offset(progress * travel * 2f, travel),
    )
}

/**
 * Skeleton block (contract §4). [height] must equal the height of the real content
 * it replaces, so "loading → content" never collapses or jumps. The shimmer is the
 * only permitted loop and it stops entirely under reduced motion.
 */
@Composable
fun ThreadSkeleton(
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp = ThreadLayout.skeletonBlock,
    shapeRadius: Dp = ThreadTheme.radius.md,
) {
    val shape = RoundedCornerShape(shapeRadius)
    val brush = threadSkeletonBrush()
    Box(
        modifier = modifier
            .then(if (width != null) Modifier.width(width) else Modifier)
            .height(height)
            .clip(shape)
            .background(brush, shape),
    )
}

/** A skeleton row with the leading dot and two text bars of a real list row. */
@Composable
fun ThreadSkeletonRow(modifier: Modifier = Modifier) {
    val spacing = ThreadTheme.spacing
    val density = ThreadTheme.density
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(density.rowHeight)
            .padding(horizontal = density.rowPaddingHorizontal),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(density.rowIconGap),
    ) {
        ThreadSkeleton(
            width = ThreadLayout.unreadDot,
            height = ThreadLayout.unreadDot,
            shapeRadius = spacing.s4,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s6),
        ) {
            ThreadSkeleton(
                height = spacing.s12,
                shapeRadius = spacing.s4,
                modifier = Modifier.fillMaxWidth(0.7f),
            )
            ThreadSkeleton(
                height = spacing.s8,
                shapeRadius = spacing.s4,
                modifier = Modifier.fillMaxWidth(0.4f),
            )
        }
    }
}
