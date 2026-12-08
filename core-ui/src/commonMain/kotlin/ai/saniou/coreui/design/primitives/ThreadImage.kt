package ai.saniou.coreui.design.primitives

import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.github.panpf.sketch.AsyncImage
import com.github.panpf.sketch.rememberAsyncImageState
import com.github.panpf.sketch.request.ComposableImageOptions
import com.github.panpf.sketch.state.ColorPainterStateImage

/**
 * Remote image of the thread surface: the same Sketch loader the product already ships, so
 * cookies and the desktop cache stay shared. Placeholder and error fills come from the thread
 * token set, never from MaterialTheme, and the caller owns the clip/size.
 *
 * A blank or null [url] composes nothing at all — the board's channel banner falls back to
 * a flat `accentSoft` band instead of a placeholder rectangle, and a channel without a logo
 * paints its own colour/emoji tile.
 */
@Composable
fun ThreadRemoteImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    if (url.isNullOrBlank()) return
    val colors = ThreadTheme.colors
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
