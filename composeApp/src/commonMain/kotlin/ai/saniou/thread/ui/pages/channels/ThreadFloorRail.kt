package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.thread.ThreadPost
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
 * [ThreadLayout.floorRailTick], so two loaded floors read as two ticks on a track instead
 * of one long bar.
 */
@Composable
internal fun ThreadFloorRail(
    posts: List<ThreadPost>,
    visibleIndices: Set<Int>,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val radii = ThreadTheme.radius
    Box(modifier = modifier.width(ThreadLayout.floorRailWidth).fillMaxHeight()) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(ThreadLayout.floorRailTrack)
                .fillMaxHeight()
                .clip(RoundedCornerShape(radii.sm))
                .background(colors.hairline),
        )
        Column(modifier = Modifier.fillMaxHeight()) {
            posts.forEachIndexed { index, post ->
                // Position comes from the loaded row's index, never from a floor/post id:
                // an 8-digit NMB id must not stretch the rail or move its thumb.
                val description = railTickDescription(post, index)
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
                            .width(ThreadLayout.floorRailTrack)
                            .height(minOf(maxHeight, ThreadLayout.floorRailTick))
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

/** Talkback label for one rail tick; the tick's geometry is index-based, not label-based. */
internal fun railTickDescription(post: ThreadPost, index: Int): String =
    post.postLabel?.takeIf { it.isNotBlank() }?.let { "跳到 $it" }
        ?: post.floor?.takeIf { it > 0 }?.let { "跳到第 $it 楼" }
        ?: "跳到第 ${index + 1} 条"
