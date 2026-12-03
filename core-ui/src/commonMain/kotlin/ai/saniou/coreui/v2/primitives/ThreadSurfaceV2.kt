package ai.saniou.coreui.v2.primitives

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
import ai.saniou.coreui.v2.theme.ThreadColorsV2
import ai.saniou.coreui.v2.theme.ThreadElevationLevelV2
import ai.saniou.coreui.v2.theme.ThreadElevationV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/**
 * Adds the token elevation to a surface. `e0`/`e3` are flat; AMOLED replaces
 * shadows with a 1dp `lineStrong` outline (never a translucent black shadow).
 */
@Composable
fun Modifier.threadElevationV2(
    level: ThreadElevationLevelV2,
    shape: Shape,
): Modifier {
    val colors = ThreadThemeV2.colors
    val elevation: ThreadElevationV2 = ThreadThemeV2.elevation
    if (level == ThreadElevationLevelV2.E0 || level == ThreadElevationLevelV2.E3) return this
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
    shape: Shape = ThreadThemeV2.radii.smShape,
    color: Color = ThreadThemeV2.colors.surface,
    elevation: ThreadElevationLevelV2 = ThreadElevationLevelV2.E0,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val surfaceModifier = modifier
        .threadElevationV2(elevation, shape)
        .clip(shape)
        .background(color)
        .then(
            if (borderColor != null) Modifier.border(borderWidth, borderColor, shape) else Modifier,
        )
    Box(modifier = surfaceModifier, content = content)
}

/** Convenience: a flat surface raised above [ThreadColorsV2.canvas] using e1. */
@Composable
fun ThreadOverlaySurface(
    modifier: Modifier = Modifier,
    shape: Shape = ThreadThemeV2.radii.smShape,
    color: Color = ThreadThemeV2.colors.surfaceOverlay,
    elevation: ThreadElevationLevelV2 = ThreadElevationLevelV2.E1,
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
