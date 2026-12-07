package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Test tag on an inline cell that is not fetching because the reader chose 无图. */
const val ThreadImageThumbUnloadedTestTagV2: String = "thread-image-thumb-unloaded"

/**
 * One inline image cell: reserved box, loading placeholder, reader-level display
 * policy, night dim, hold-to-peek and the tap that opens [ThreadImageViewerV2].
 *
 * The URL is chosen by [ThreadImageDisplayV2.listUrlFor]:
 * - [ThreadImageLoadPolicyV2.Smart] draws the thumbnail and never the original twice;
 * - [ThreadImageLoadPolicyV2.Original] (原图模式) draws the original in the list;
 * - [ThreadImageLoadPolicyV2.Never] draws no bytes at all — the box keeps its size
 *   and a "无图" label, and the cell still opens the viewer, which is the reader's
 *   explicit request for that one image.
 *
 * The image itself is decorative (`contentDescription = null`); the container
 * carries the single description and button role, so accessibility sees one
 * actionable node instead of an image nested inside a click target.
 *
 * @param badge optional overlay text, used by the 4+ grid for its `+N` tile.
 */
@Composable
fun ThreadImageThumbV2(
    item: ThreadMediaItemV2,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    badge: String? = null,
    peekEnabled: Boolean = true,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val display = LocalThreadImageDisplayV2.current
    val description = contentDescription ?: item.description ?: "Open image"
    val url = display.listUrlFor(item)
    val dim = display.dimsAt(colors.isDark)

    ThreadImagePeekableV2(
        item = item,
        contentDescription = description,
        onClick = onClick,
        modifier = modifier
            .sizeIn(
                minWidth = ThreadMinTouchTargetV2,
                minHeight = ThreadMinTouchTargetV2,
            ),
        enabled = peekEnabled,
    ) { imageModifier ->
        if (url == null && item.url.isNotBlank()) {
            // 无图: no request is issued, but the box keeps its geometry so the stream
            // does not shift when the policy changes back.
            Box(
                modifier = imageModifier
                    .testTag(ThreadImageThumbUnloadedTestTagV2)
                    .semantics { this.contentDescription = "无图模式：$description" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "无图",
                    style = typography.micro,
                    color = colors.inkMuted,
                )
            }
        } else {
            // A filler cell of the 4+ layout has no picture at all: it keeps its
            // background instead of claiming the reader hid something.
            ThreadImageV2(
                url = url,
                contentDescription = null,
                modifier = imageModifier,
                contentScale = ContentScale.Crop,
                dim = dim,
            )
        }
        if (!badge.isNullOrBlank()) {
            // The 4+ tile hides the pictures under a scrim so the remainder count is
            // the only thing read from that cell.
            Box(
                modifier = Modifier.fillMaxSize().background(colors.scrim),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badge,
                    style = typography.sectionTitle,
                    color = colors.onAccent,
                )
            }
        }
    }
}
