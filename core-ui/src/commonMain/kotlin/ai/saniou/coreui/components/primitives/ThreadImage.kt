package ai.saniou.coreui.components.primitives

import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.ContentScale
import com.github.panpf.sketch.AsyncImage
import com.github.panpf.sketch.rememberAsyncImageState
import com.github.panpf.sketch.request.ComposableImageOptions
import com.github.panpf.sketch.state.ColorPainterStateImage

/**
 * Optional URL rewrite applied to every component image before Sketch sees it.
 *
 * core-ui deliberately does not depend on core-network, so the image-CDN builder is
 * injected by the app root (which owns the Network settings) instead of imported
 * here. The default is identity: previews, tests and a CDN-off configuration send the
 * original URL, byte for byte.
 */
val LocalThreadImageUrlTransformer = staticCompositionLocalOf<(String) -> String> { { it } }

/**
 * The loader's resolution point. Extracted so a test can assert the exact expression
 * `ThreadImage` feeds to Sketch (identity by default, the app's CDN transformer when
 * one is provided) without depending on Sketch's request internals.
 */
@Composable
internal fun resolveThreadImageUrl(url: String): String =
    LocalThreadImageUrlTransformer.current(url)

/**
 * One image primitive for the whole component surface.
 *
 * Uses the same Sketch loader as the legacy shell so cookies, caching and the
 * desktop network stack stay shared. The placeholder/error colours come from the
 * component token set instead of MaterialTheme, which keeps AMOLED from flashing a light
 * container while a remote image resolves.
 *
 * [dim] paints the night mask on top of the pixels (60 % of [ThreadColors.scrim],
 * the reference's `#99000000`, `TiebaLite-4.0-dev/.../Images.kt:239-244`). It is
 * applied with `drawWithContent` on the image node itself, so the mask never
 * covers a caption, a badge or a neighbouring row, and the reserved box does not
 * gain a layout node. Reading surfaces pass the reader's own setting; the viewer
 * never dims an image the reader explicitly opened full-screen.
 */
@Composable
fun ThreadImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    dim: Boolean = false,
) {
    if (url.isNullOrBlank()) return
    val resolvedUrl = resolveThreadImageUrl(url)
    val colors = ThreadTheme.colors
    val state = rememberAsyncImageState(
        ComposableImageOptions {
            placeholder(ColorPainterStateImage(colors.surfaceSunken))
            error(ColorPainterStateImage(colors.surfaceSunken))
            crossfade()
            resizeOnDraw()
        },
    )
    val dimColor = colors.scrim.copy(alpha = NightDimAlpha)
    AsyncImage(
        uri = resolvedUrl,
        contentDescription = contentDescription,
        modifier = if (dim) {
            modifier.drawWithContent {
                drawContent()
                drawRect(color = dimColor)
            }
        } else {
            modifier
        },
        contentScale = contentScale,
        state = state,
    )
}

/** 0x99 over black in the reference; kept as one constant so the mask is uniform. */
private const val NightDimAlpha: Float = 0.6f
