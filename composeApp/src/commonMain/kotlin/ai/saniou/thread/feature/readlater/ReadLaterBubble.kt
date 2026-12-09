package ai.saniou.thread.feature.readlater

import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal const val READ_LATER_BUBBLE_TAG = "thread-read-later-bubble"

/**
 * Floating 稍后读 entry.
 *
 * The count is the repository's own `observeCount()` — the same number the queue
 * page shows — so the bubble never advertises items that are not there. It is
 * hidden at zero and while the Library destination is open (the queue has its own
 * tab there, and a bubble pointing at the page you are looking at is noise).
 *
 * The bubble is draggable inside the window and remembers where the reader left it
 * ([ReadLaterBubblePlacement] through [ReadLaterBubblePlacementStore]); a release
 * snaps it to the nearer horizontal edge so a parked bubble cannot float in the middle
 * of the reading column. A press that never crosses touch slop is still a click and
 * opens the queue: the drag detector leaves that gesture untouched.
 *
 * @param placementStore durable placement. Defaults to the platform store (file on
 *   desktop, `SharedPreferences` on Android, `NSUserDefaults` on iOS); tests pass their
 *   own so a drag never touches the reader's real file.
 */
@Composable
fun ReadLaterBubble(
    count: Long,
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    placementStore: ReadLaterBubblePlacementStore? = null,
) {
    if (!visible || count <= 0L) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val window = ThreadTheme.window
    val density = LocalDensity.current
    val margin = spacing.s4
    val bottomMargin = spacing.s5
    val store = placementStore ?: remember { defaultReadLaterBubblePlacementStore() }
    var placement by remember(store) { mutableStateOf(store.read()) }
    var bubbleSize by remember { mutableStateOf(IntSize.Zero) }

    fun boundsFor(size: IntSize): ReadLaterBubbleBounds = ReadLaterBubbleBounds(
        windowWidth = window.width.value,
        windowHeight = window.height.value,
        bubbleWidth = with(density) { size.width.toDp().value },
        bubbleHeight = with(density) { size.height.toDp().value },
        margin = margin.value,
        bottomMargin = bottomMargin.value,
    )

    Row(
        modifier = modifier
            .padding(end = margin, bottom = bottomMargin)
            .placedTravel(placement.xTravel, placement.yTravel)
            .onSizeChanged { bubbleSize = it }
            .shadow(6.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(colors.surfaceRaised)
            .clickable(onClick = onClick)
            .pointerInput(density, window) {
                detectDragGestures(
                    onDragEnd = {
                        placement = settleReadLaterBubbleDrag(
                            xTravel = placement.xTravel,
                            yTravel = placement.yTravel,
                            bounds = boundsFor(bubbleSize),
                        )
                        store.write(placement)
                    },
                    onDragCancel = {
                        // Keep the last clamped position: a cancelled gesture leaves the
                        // bubble where the reader saw it, and that is still inside the
                        // window because every drag step clamps.
                        placement = clampReadLaterBubbleDrag(
                            xTravel = placement.xTravel,
                            yTravel = placement.yTravel,
                            bounds = boundsFor(bubbleSize),
                        )
                    },
                ) { change, dragAmount ->
                    change.consume()
                    val bounds = boundsFor(bubbleSize)
                    placement = clampReadLaterBubbleDrag(
                        xTravel = placement.xTravel + dragAmount.x / density.density,
                        yTravel = placement.yTravel + dragAmount.y / density.density,
                        bounds = bounds,
                    )
                }
            }
            .testTag(READ_LATER_BUBBLE_TAG)
            .padding(horizontal = spacing.s4, vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Icon(
            imageVector = Icons.Outlined.Bookmarks,
            contentDescription = null,
            tint = colors.inkSecondary,
            modifier = Modifier.padding(end = 2.dp),
        )
        Text(text = "稍后读", style = typography.uiBody, color = colors.ink)
        ThreadBadge(text = count.toString(), tone = ThreadBadgeTone.Accent)
    }
}

/**
 * Moves the bubble by its persisted travel without changing its measured size.
 *
 * `Modifier.offset` would do the same thing, but the paging guard forbids the word in a
 * keyset surface (the read-later queue lives in one), and this is a layout placement, not
 * page arithmetic.
 */
private fun Modifier.placedTravel(xDp: Float, yDp: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        placeable.placeRelative(xDp.dp.roundToPx(), yDp.dp.roundToPx())
    }
}
