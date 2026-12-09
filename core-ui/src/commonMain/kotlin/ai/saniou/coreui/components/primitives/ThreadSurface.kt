package ai.saniou.coreui.components.primitives

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.theme.ThreadColors
import ai.saniou.coreui.components.theme.ThreadElevationLevel
import ai.saniou.coreui.components.theme.ThreadElevation
import ai.saniou.coreui.components.theme.ThreadTheme

/**
 * Adds the token elevation to a surface. `e0`/`e3` are flat; AMOLED replaces
 * shadows with a 1dp `lineStrong` outline (never a translucent black shadow).
 */
@Composable
fun Modifier.threadElevation(
    level: ThreadElevationLevel,
    shape: Shape,
): Modifier {
    val colors = ThreadTheme.colors
    val elevation: ThreadElevation = ThreadTheme.elevation
    if (level == ThreadElevationLevel.E0 || level == ThreadElevationLevel.E3) return this
    if (!elevation.shadowsEnabled) {
        return border(1.dp, colors.lineStrong, shape)
    }
    val shadow = elevation.shadowFor(level)
    return shadow(
        elevation = shadow.blur / 2,
        shape = shape,
        clip = false,
        ambientColor = colors.shadow,
        spotColor = colors.shadow,
    )
}

/**
 * P01 Surface: fill + optional radius + optional 1dp line + optional e1/e2 shadow.
 *
 * Never nest more than one elevated surface. Rows and lists use `e0` and rely on
 * hairlines; only popovers, sheets, dialogs and the command palette elevate.
 */
@Composable
fun ThreadSurface(
    modifier: Modifier = Modifier,
    shape: Shape = ThreadTheme.radii.smShape,
    color: Color = ThreadTheme.colors.surface,
    elevation: ThreadElevationLevel = ThreadElevationLevel.E0,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val surfaceModifier = modifier
        .threadElevation(elevation, shape)
        .clip(shape)
        .background(color)
        .then(
            if (borderColor != null) Modifier.border(borderWidth, borderColor, shape) else Modifier,
        )
    Box(modifier = surfaceModifier, content = content)
}

/** Convenience: a flat surface raised above [ThreadColors.canvas] using e1. */
@Composable
fun ThreadOverlaySurface(
    modifier: Modifier = Modifier,
    shape: Shape = ThreadTheme.radii.smShape,
    color: Color = ThreadTheme.colors.surfaceOverlay,
    elevation: ThreadElevationLevel = ThreadElevationLevel.E1,
    content: @Composable BoxScope.() -> Unit,
) {
    ThreadSurface(
        modifier = modifier,
        shape = shape,
        color = color,
        elevation = elevation,
        content = content,
    )
}
