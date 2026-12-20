package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.thread.ThreadPost
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics

/**
 * Right-edge floor rail of contract §8.3: a 2dp track with one tick per *loaded* post, accent
 * for the ticks currently in view, hairline for the rest. Clicking a tick scrolls to that post,
 * and dragging along the rail scrubs through the loaded floors — the contract's "可拖动跳转".
 *
 * It replaces the `12 / 38` pill rather than duplicating it: the rail says how far the reader
 * has scrolled, the floor header says which post this is. Ticks are loaded posts only, so a
 * thread with unloaded pages shows a shorter rail, never an invented length.
 *
 * The 2dp track is continuous; a tick sits centred in its own slot and never grows past
 * [ThreadLayout.floorRailTick], so two loaded floors read as two ticks on a track instead
 * of one long bar. Ticks are drawn in `drawBehind` (no per-post subcomposition): a 500-floor
 * thread used to mount 500 `BoxWithConstraints` nodes just to measure a 10dp tick.
 */
@Composable
internal fun ThreadFloorRail(
    posts: List<ThreadPost>,
    visibleIndices: Set<Int>,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val count = posts.size
    val visibleMin = visibleIndices.minOrNull()
    val visibleMax = visibleIndices.maxOrNull()
    Box(
        modifier = modifier
            .width(ThreadLayout.floorRailWidth)
            .fillMaxHeight()
            // One gesture loop handles both tap and drag: the rail maps pointer Y to a
            // loaded post index, so scrubbing is continuous instead of one click per floor.
            .pointerInput(count) {
                if (count <= 0) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun indexAt(y: Float): Int =
                        ((y / size.height.toFloat()) * count).toInt().coerceIn(0, count - 1)
                    var last = indexAt(down.position.y)
                    onJump(last)
                    down.consume()
                    drag(down.id) { change ->
                        val next = indexAt(change.position.y)
                        if (next != last) {
                            last = next
                            onJump(next)
                        }
                        change.consume()
                    }
                }
            },
    ) {
        // Viewport band: where the reader currently is inside the loaded floors. A subtle
        // wash behind the ticks reads as a scrollbar thumb without competing with the accent.
        // Only a partial viewport needs a thumb: when every loaded floor is on screen the
        // band would cover the whole rail and read as a coloured border, not a position.
        if (count > 1 && visibleMin != null && visibleMax != null &&
            visibleMax - visibleMin + 1 < count
        ) {
            Box(
                modifier = Modifier
                    .viewportBand(
                        heightFraction = (visibleMax - visibleMin + 1f) / count,
                        topFraction = visibleMin.toFloat() / count,
                    )
                    .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                    .background(colors.accent.copy(alpha = 0.10f)),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(ThreadLayout.floorRailTrack)
                .fillMaxHeight()
                .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                .background(colors.hairline),
        )
        Column(modifier = Modifier.fillMaxHeight()) {
            posts.forEachIndexed { index, post ->
                // Position comes from the loaded row's index, never from a floor/post id:
                // an 8-digit NMB id must not stretch the rail or move its thumb.
                val description = railTickDescription(post, index)
                val visible = index in visibleIndices
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .drawBehind {
                            val tick = minOf(size.height, ThreadLayout.floorRailTick.toPx())
                            val track = ThreadLayout.floorRailTrack.toPx()
                            drawRoundRect(
                                color = if (visible) colors.accent else colors.inkDisabled,
                                topLeft = Offset(
                                    x = (size.width - track) / 2f,
                                    y = (size.height - tick) / 2f,
                                ),
                                size = Size(track, tick),
                                cornerRadius = CornerRadius(track / 2f),
                            )
                        }
                        .semantics {
                            contentDescription = description
                            onClick {
                                onJump(index)
                                true
                            }
                        },
                )
            }
        }
    }
}

/**
 * Positions the viewport band at a fraction of the rail without a subcomposition.
 *
 * `Modifier.offset` takes Dp, not a fraction, so the band is placed with a custom layout
 * that reads the measured rail height once.
 */
private fun Modifier.viewportBand(heightFraction: Float, topFraction: Float): Modifier =
    layout { measurable, constraints ->
        val width = constraints.maxWidth
        val available = constraints.maxHeight
        val height = (available * heightFraction).toInt().coerceIn(1, available.coerceAtLeast(1))
        // A 4dp centred thumb behind the 2dp tick track; a full-width wash reads as a border.
        val bandWidth = 4.dp.roundToPx().coerceAtMost(width)
        val placeable = measurable.measure(Constraints.fixed(bandWidth, height))
        val top = (available * topFraction).toInt().coerceIn(0, available - height)
        layout(width, height) {
            placeable.place((width - bandWidth) / 2, top)
        }
    }

/** Talkback label for one rail tick; the tick's geometry is index-based, not label-based. */
internal fun railTickDescription(post: ThreadPost, index: Int): String =
    post.postLabel?.takeIf { it.isNotBlank() }?.let { "跳到 $it" }
        ?: post.floor?.takeIf { it > 0 }?.let { "跳到第 $it 楼" }
        ?: "跳到第 ${index + 1} 条"
