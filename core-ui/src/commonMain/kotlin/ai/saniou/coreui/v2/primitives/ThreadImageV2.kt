package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.github.panpf.sketch.AsyncImage
import com.github.panpf.sketch.rememberAsyncImageState
import com.github.panpf.sketch.request.ComposableImageOptions
import com.github.panpf.sketch.state.ColorPainterStateImage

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
        uri = url,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        state = state,
    )
}
