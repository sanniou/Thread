package ai.saniou.coreui.v2.content

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/**
 * Renders forum body markup with the shared [BodyMarkupV2] grammar.
 *
 * The reading surface and the composer preview both call this composable, which is
 * what makes the preview a real render of the post rather than a styled duplicate
 * of the editor text. Links stay tappable through [androidx.compose.ui.text.LinkAnnotation.Url].
 */
@Composable
fun ThreadRichBodyV2(
    source: String,
    modifier: Modifier = Modifier,
    style: TextStyle = ThreadThemeV2.typography.postBody,
    color: Color = ThreadThemeV2.colors.ink,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val text = remember(source) { BodyMarkupV2.parse(source) }
    Text(
        text = text,
        modifier = modifier,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = overflow,
    )
}
