package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.media.MediaRefV2
import ai.saniou.coreui.v2.media.ThreadMediaSlotV2
import ai.saniou.coreui.v2.primitives.LocalThreadMediaViewerV2
import ai.saniou.coreui.v2.primitives.ThreadImageThumbV2
import ai.saniou.coreui.v2.primitives.ThreadMediaItemV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * C33 MediaGrid: 1/2/3/4+ deterministic layouts with a `+N` tile. Cells reserve
 * their aspect box before load so the stream never shifts.
 *
 * Every cell is one [ThreadImageThumbV2], so the reader's display policy (thumb vs
 * original, 无图), the night mask and hold-to-peek apply identically here and to any
 * other inline image instead of being re-implemented per layout.
 */
@Composable
internal fun PostMediaGridV2(images: List<PostMediaV2>) {
    val spacing = ThreadThemeV2.spacing
    if (images.isEmpty()) return
    val openViewer = LocalThreadMediaViewerV2.current
    val viewerItems = remember(images) { images.map { it.toViewerItemV2() } }

    Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        when (images.size) {
            1 -> MediaCellV2(
                index = 0,
                total = 1,
                label = "1",
                image = images[0],
                onClick = { openViewer?.invoke(viewerItems, 0) },
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )

            2 -> Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                MediaCellV2(0, 2, "1", Modifier.weight(1f).aspectRatio(1f), images[0]) { openViewer?.invoke(viewerItems, 0) }
                MediaCellV2(1, 2, "2", Modifier.weight(1f).aspectRatio(1f), images[1]) { openViewer?.invoke(viewerItems, 1) }
            }

            3 -> Row(
                modifier = Modifier.height(200.dp),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                MediaCellV2(0, 3, "1", Modifier.weight(2f).fillMaxHeight(), images[0]) { openViewer?.invoke(viewerItems, 0) }
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    MediaCellV2(1, 3, "2", Modifier.weight(1f).fillMaxWidth(), images[1]) { openViewer?.invoke(viewerItems, 1) }
                    MediaCellV2(2, 3, "3", Modifier.weight(1f).fillMaxWidth(), images[2]) { openViewer?.invoke(viewerItems, 2) }
                }
            }

            else -> {
                // Six tiles is what the 3-column layout can show at full size; the
                // last visible cell carries the remainder instead of listing it.
                val visible = images.take(6)
                val remainder = images.size - visible.size
                visible.chunked(3).forEachIndexed { rowIndex, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                        row.forEachIndexed { columnIndex, _ ->
                            val index = rowIndex * 3 + columnIndex
                            val isLast = index == visible.lastIndex
                            MediaCellV2(
                                index = index,
                                total = images.size,
                                label = if (isLast && remainder > 0) "+$remainder" else "${index + 1}",
                                image = visible.getOrNull(index),
                                onClick = { openViewer?.invoke(viewerItems, index) },
                                modifier = Modifier.weight(1f).aspectRatio(1f),
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaCellV2(
    index: Int,
    total: Int,
    label: String,
    modifier: Modifier,
    image: PostMediaV2? = null,
    onClick: () -> Unit,
) {
    // A filler cell of the 4+ layout has no picture; it keeps the box so the row
    // keeps its rhythm, and its tap still opens the viewer at that index.
    val item = remember(image) {
        image?.toViewerItemV2() ?: ThreadMediaItemV2(url = "")
    }
    ThreadImageThumbV2(
        item = item,
        onClick = onClick,
        modifier = modifier,
        contentDescription = image?.description ?: "图片 ${index + 1}/$total",
        badge = label.takeIf { it.startsWith("+") },
    )
}

/** One post media row as the viewer/slot wants it; dimensions survive. */
private fun PostMediaV2.toViewerItemV2(): ThreadMediaItemV2 = ThreadMediaItemV2(
    url = url,
    thumbnailUrl = thumbnailUrl,
    description = description,
    width = width,
    height = height,
)

/**
 * Video/audio clips of one post: body URLs plus attachments that are really
 * media. Each slot mounts its player only after the reader presses play, and a
 * platform without a player shows the external-open action instead.
 */
@Composable
internal fun PostMediaClipsV2(clips: List<MediaRefV2>) {
    val spacing = ThreadThemeV2.spacing
    if (clips.isEmpty()) return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        clips.forEach { clip ->
            ThreadMediaSlotV2(clip = clip)
        }
    }
}
