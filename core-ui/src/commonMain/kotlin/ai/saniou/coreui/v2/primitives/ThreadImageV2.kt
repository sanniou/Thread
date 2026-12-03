package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.github.panpf.sketch.AsyncImage
import com.github.panpf.sketch.rememberAsyncImageState
import com.github.panpf.sketch.request.ComposableImageOptions
import com.github.panpf.sketch.state.ColorPainterStateImage

/**
 * Optional URL rewrite applied to every v2 image before Sketch sees it.
 *
 * core-ui deliberately does not depend on core-network, so the image-CDN builder is
 * injected by the app root (which owns the Network settings) instead of imported
 * here. The default is identity: previews, tests and a CDN-off configuration send the
 * original URL, byte for byte.
 */
val LocalThreadImageUrlTransformer = staticCompositionLocalOf<(String) -> String> { { it } }

/**
 * The loader's resolution point. Extracted so a test can assert the exact expression
 * `ThreadImageV2` feeds to Sketch (identity by default, the app's CDN transformer when
 * one is provided) without depending on Sketch's request internals.
 */
@Composable
internal fun resolveThreadImageUrlV2(url: String): String =
    LocalThreadImageUrlTransformer.current(url)

/**
 * One image primitive for the whole v2 surface.
 *
 * Uses the same Sketch loader as the legacy shell so cookies, caching and the
 * desktop network stack stay shared. The placeholder/error colours come from the
 * v2 token set instead of MaterialTheme, which keeps AMOLED from flashing a light
 * container while a remote image resolves.
 */
@Composable
fun ThreadImageV2(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    if (url.isNullOrBlank()) return
    val resolvedUrl = resolveThreadImageUrlV2(url)
    val colors = ThreadThemeV2.colors
    val state = rememberAsyncImageState(
        ComposableImageOptions {
            placeholder(ColorPainterStateImage(colors.surfaceSunken))
            error(ColorPainterStateImage(colors.surfaceSunken))
            crossfade()
            resizeOnDraw()
        },
    )
    AsyncImage(
        uri = resolvedUrl,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        state = state,
    )
}
