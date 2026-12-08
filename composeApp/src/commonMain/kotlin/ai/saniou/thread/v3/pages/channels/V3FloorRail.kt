package ai.saniou.thread.v3.pages.channels

import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.thread.v2.thread.ThreadPostV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * Right-edge floor rail of contract §8.3: a 2dp track with one tick per *loaded* post, accent
 * for the ticks currently in view, hairline for the rest. Clicking a tick scrolls to that post.
 *
 * It replaces the `12 / 38` pill rather than duplicating it: the rail says how far the reader
 * has scrolled, the floor header says which post this is. Ticks are loaded posts only, so a
 * thread with unloaded pages shows a shorter rail, never an invented length.
 *
 * The 2dp track is continuous; a tick sits centred in its own slot and never grows past
 * [ThreadV3Layout.floorRailTick], so two loaded floors read as two ticks on a track instead
 * of one long bar.
 */
@Composable
internal fun V3FloorRail(
    posts: List<ThreadPostV2>,
    visibleIndices: Set<Int>,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadV3Theme.colors
    val radii = ThreadV3Theme.radius
    Box(modifier = modifier.width(ThreadV3Layout.floorRailWidth).fillMaxHeight()) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(ThreadV3Layout.floorRailTrack)
                .fillMaxHeight()
                .clip(RoundedCornerShape(radii.sm))
                .background(colors.hairline),
        )
        Column(modifier = Modifier.fillMaxHeight()) {
            posts.forEachIndexed { index, post ->
                val floor = post.floor ?: (index + 1).toLong()
                val description = "跳到第 $floor 楼"
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onJump(index) },
                        )
                        .semantics { contentDescription = description },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(ThreadV3Layout.floorRailTrack)
                            .height(minOf(maxHeight, ThreadV3Layout.floorRailTick))
                            .clip(RoundedCornerShape(radii.sm))
                            .background(
                                if (index in visibleIndices) colors.accent else colors.inkDisabled,
                            ),
                    )
                }
            }
        }
    }
}
