package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.thread.PostMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Test tag on each visible image cell, so a test can count the grid without reading pixels. */
const val ThreadPostImageTileTag: String = "thread-post-image-tile"

/**
 * Image grid: one image fills the measure at its own ratio; two tile 2×1, three 3×1,
 * four 2×2 and five to nine fill a 3-column grid. The board shows a single wide image above
 * the poll; keeping the same measure means the image never looks wider than the text it
 * belongs to.
 *
 * The grid is also the only place that knows the viewer's paging list: it hands over every
 * image (URL plus the source's own alt text) and the index of the cell that was clicked, so
 * the viewer pages the whole post even though the grid shows at most nine cells.
 */
@Composable
internal fun PostImages(images: List<PostMedia>, postId: String? = null) {
    if (images.isEmpty()) return
    // The appearance document can hide inline images; the reader still shows the
    // attachment rows so a file is not silently lost.
    if (!ThreadTheme.showPostImages) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val shape = RoundedCornerShape(radii.md)
    // The board shows up to nine images in a 3-column grid; a tenth is represented
    // by the +N badge on the last tile, never silently dropped.
    val visible = images.take(9)
    val hidden = images.size - visible.size
    val opener = LocalThreadImageOpener.current
    // The viewer previews the whole thread, not this floor: the ambient collection carries every
    // loaded floor's pictures in reading order, and `indexOf` maps this floor's N-th picture onto
    // its absolute position so the tap still lands on the cell that was clicked. Without a
    // collection (a preview or a standalone test) the floor's own list is the honest fallback.
    val collection = LocalThreadImageCollection.current
    val threadWide = postId != null && collection.items.isNotEmpty() &&
        collection.indexOf(postId, 0) != null
    val items = if (threadWide) {
        collection.items
    } else {
        images.map { ThreadImageItem(url = it.url, description = it.description) }
    }
    fun openAt(localIndex: Int) {
        val absolute = if (threadWide) {
            collection.indexOf(postId!!, localIndex) ?: localIndex
        } else {
            localIndex
        }
        opener?.open(items, absolute)
    }
    if (visible.size == 1) {
        val single = visible.first()
        ImageCell(
            url = single.url,
            contentDescription = single.description,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(single.aspectRatio())
                .clip(shape),
            onClick = { openAt(0) },
        )
        return
    }
    val columns = when (visible.size) {
        2 -> 2
        3 -> 3
        4 -> 2
        else -> 3
    }
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
        visible.chunked(columns).forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
                row.forEachIndexed { columnIndex, image ->
                    // Index into the full list, not the visible window: the viewer must open
                    // on the image that was clicked and still page through the rest.
                    val imageIndex = rowIndex * columns + columnIndex
                    ImageCell(
                        url = image.thumbnailUrl ?: image.url,
                        contentDescription = image.description,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(16f / 9f)
                            .clip(shape),
                        onClick = { openAt(imageIndex) },
                    ) {
                        if (hidden > 0 && imageIndex == visible.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(colors.scrim.copy(alpha = 0.55f))
                                    .semantics { contentDescription = "还有 $hidden 张图片" },
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    text = "+$hidden",
                                    style = typography.heading.copy(color = colors.onAccent),
                                )
                            }
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * One clickable cell. The loader's own states are drawn inside the cell, so a slow or failed
 * image keeps the cell's geometry and the `+N` overlay above it still reports the real count.
 */
@Composable
private fun ImageCell(
    url: String,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier,
    onClick: () -> Unit,
    overlay: @Composable () -> Unit = {},
) {
    Box(modifier = modifier.testTag(ThreadPostImageTileTag).clickable(onClick = onClick)) {
        ThreadRemoteImage(
            url = url,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            contentScale = contentScale,
            showLoadStates = true,
        )
        overlay()
    }
}

/** Server-provided ratio, clamped so a corrupt pair cannot collapse the layout. */
private fun PostMedia.aspectRatio(): Float {
    val w = width ?: return 16f / 9f
    val h = height ?: return 16f / 9f
    if (w <= 0 || h <= 0) return 16f / 9f
    return (w.toFloat() / h.toFloat()).coerceIn(0.6f, 2.4f)
}
