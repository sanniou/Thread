package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.tokens.ThreadColorScheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate

/**
 * Deterministic board-style preview art for one theme, painted from that theme's own
 * tokens.
 *
 * The board's theme cards are landscape thumbnails. Shipping four photographs would add
 * assets that can disagree with the palette, so the same silhouette is generated here from
 * the scheme itself: sky from `canvas` → `surface`, sun from `accent`, far ridge from
 * `accentSoft`, near ridge from `ink`, water from `surfaceSunken` with an `accent` sheen.
 * Every shape sits at a fixed normalized coordinate, so the art is identical on every
 * launch and every platform — no randomness, no clock, no image file.
 *
 * [secondary] paints a second palette over the right half, which is what 跟随系统 really
 * does: it resolves to the light or the dark scheme depending on the OS. A split card says
 * that without pretending to know which side the OS will pick.
 */
@Composable
internal fun ThemePreviewArt(
    primary: ThreadThemeMode,
    modifier: Modifier = Modifier,
    secondary: ThreadThemeMode? = null,
) {
    val schemes = remember(primary, secondary) {
        listOfNotNull(primary, secondary).map { mode ->
            ThreadColorScheme.of(mode, mode.defaultAccent)
        }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        val split = schemes.size > 1
        if (split) {
            val half = size.width / 2f
            clipRect(right = half) { drawScene(schemes[0], Size(half, size.height)) }
            clipRect(left = half) {
                translate(left = half) { drawScene(schemes[1], Size(half, size.height)) }
            }
            // A single hairline where the two palettes meet; the seam is the message.
            drawRect(
                color = lerp(schemes[0].hairline, schemes[1].hairline, 0.5f),
                topLeft = Offset(half - 0.5f, 0f),
                size = Size(1f, size.height),
            )
        } else {
            drawScene(schemes[0], size)
        }
    }
}

/** Draws one palette into [canvas] starting at the current origin. */
private fun DrawScope.drawScene(scheme: ThreadColorScheme, canvas: Size) {
    val w = canvas.width
    val h = canvas.height
    if (w <= 0f || h <= 0f) return

    // Sky: the theme's canvas at the top, its surface at the horizon.
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(scheme.canvas, scheme.surface),
            startY = 0f,
            endY = h * 0.72f,
        ),
        size = Size(w, h),
    )

    // Sun / moon disc: the theme's own accent, sitting above the far ridge.
    drawCircle(
        color = scheme.accent.copy(alpha = 0.85f),
        radius = h * 0.11f,
        center = Offset(w * 0.70f, h * 0.26f),
    )
    drawCircle(
        color = scheme.accentSoft.copy(alpha = 0.55f),
        radius = h * 0.17f,
        center = Offset(w * 0.70f, h * 0.26f),
    )

    // Two thin cloud strokes from the hairline colour, so they read on every palette.
    drawLine(
        color = scheme.hairline,
        start = Offset(w * 0.12f, h * 0.30f),
        end = Offset(w * 0.34f, h * 0.30f),
        strokeWidth = h * 0.012f,
    )
    drawLine(
        color = scheme.hairline,
        start = Offset(w * 0.18f, h * 0.36f),
        end = Offset(w * 0.30f, h * 0.36f),
        strokeWidth = h * 0.010f,
    )

    // Far ridge: soft accent plate, low and wide.
    val far = Path().apply {
        moveTo(0f, h * 0.74f)
        lineTo(w * 0.22f, h * 0.48f)
        lineTo(w * 0.44f, h * 0.70f)
        lineTo(w * 0.62f, h * 0.52f)
        lineTo(w, h * 0.72f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    // A mix of the surface and the accent, so the ridge separates from the sky on a light
    // paper scheme and on a near-black graphite one with the same two tokens.
    drawPath(far, color = lerp(scheme.surface, scheme.accent, 0.42f))

    // Near ridge: the ink colour at low alpha, which keeps contrast on light and dark.
    val near = Path().apply {
        moveTo(0f, h * 0.90f)
        lineTo(w * 0.30f, h * 0.62f)
        lineTo(w * 0.52f, h * 0.84f)
        lineTo(w * 0.78f, h * 0.66f)
        lineTo(w, h * 0.86f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(near, color = lerp(scheme.surfaceSunken, scheme.ink, 0.62f))

    // Water band with an accent sheen, so the card reads as a lake like the boards.
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                scheme.surfaceSunken.copy(alpha = 0.55f),
                scheme.surface.copy(alpha = 0.15f),
            ),
            startY = h * 0.86f,
            endY = h,
        ),
        topLeft = Offset(0f, h * 0.86f),
        size = Size(w, h * 0.14f),
    )
    drawRect(
        color = scheme.accent.copy(alpha = 0.22f),
        topLeft = Offset(w * 0.52f, h * 0.885f),
        size = Size(w * 0.20f, h * 0.014f),
    )
}
