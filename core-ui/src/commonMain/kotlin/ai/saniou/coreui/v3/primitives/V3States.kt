package ai.saniou.coreui.v3.primitives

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
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme

/** Empty vs error: same geometry, different copy, action set and accent. */
enum class V3EmptyKind { Empty, Error }

/**
 * Empty or error state (contract §4/§7): one sentence of reason, one primary
 * action, optionally a secondary diagnostic entry. Never a dead end and never a
 * fake number.
 */
@Composable
fun V3Empty(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    kind: V3EmptyKind = V3EmptyKind.Empty,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing

    Column(
        modifier = modifier
            .widthIn(max = ThreadV3Layout.emptyMaxWidth)
            .padding(spacing.s24),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        if (icon != null) icon()
        BasicText(
            text = title,
            style = typography.display.copy(
                color = if (kind == V3EmptyKind.Error) colors.danger else colors.ink,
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
                V3Button(
                    text = actionLabel,
                    onClick = onAction,
                    variant = if (kind == V3EmptyKind.Error) V3ButtonVariant.Danger else V3ButtonVariant.Primary,
                )
            }
            if (secondaryLabel != null && onSecondary != null) {
                V3Button(
                    text = secondaryLabel,
                    onClick = onSecondary,
                    variant = V3ButtonVariant.Ghost,
                )
            }
        }
    }
}

/**
 * Skeleton block (contract §4). [height] must equal the height of the real content
 * it replaces, so "loading → content" never collapses or jumps. The shimmer is the
 * only permitted loop and it stops entirely under reduced motion.
 */
@Composable
fun V3Skeleton(
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp = ThreadV3Layout.skeletonBlock,
    shapeRadius: Dp = ThreadV3Theme.radius.md,
) {
    val colors = ThreadV3Theme.colors
    val motion = ThreadV3Theme.motion
    val shape = RoundedCornerShape(shapeRadius)
    val brush = if (motion.shimmerEnabled) {
        val transition = rememberInfiniteTransition(label = "v3-skeleton")
        val progress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "v3-skeleton-sheen",
        )
        val travel = 320f
        Brush.linearGradient(
            colors = listOf(colors.skeletonBase, colors.skeletonSheen, colors.skeletonBase),
            start = Offset(progress * travel * 2f - travel, 0f),
            end = Offset(progress * travel * 2f, travel),
        )
    } else {
        SolidColor(colors.skeletonBase)
    }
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
fun V3SkeletonRow(modifier: Modifier = Modifier) {
    val spacing = ThreadV3Theme.spacing
    val density = ThreadV3Theme.density
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(density.rowHeight)
            .padding(horizontal = density.rowPaddingHorizontal),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(density.rowIconGap),
    ) {
        V3Skeleton(
            width = ThreadV3Layout.unreadDot,
            height = ThreadV3Layout.unreadDot,
            shapeRadius = spacing.s4,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s6),
        ) {
            V3Skeleton(
                height = spacing.s12,
                shapeRadius = spacing.s4,
                modifier = Modifier.fillMaxWidth(0.7f),
            )
            V3Skeleton(
                height = spacing.s8,
                shapeRadius = spacing.s4,
                modifier = Modifier.fillMaxWidth(0.4f),
            )
        }
    }
}
