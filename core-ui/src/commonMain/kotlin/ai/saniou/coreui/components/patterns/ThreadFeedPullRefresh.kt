package ai.saniou.coreui.components.patterns

import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * The pull-refresh threshold machine, without any Compose drawing.
 *
 * Kept separate so the numbers are unit-testable: the reference arms the gesture after 72 dp
 * (`PullToRefresh.kt:36-123`), and only a downward overscroll at the top may count. The list
 * keeps every drag it can scroll, so a pull is strictly the leftover distance the content could
 * not consume.
 */
class FeedPullRefreshController(
    private val thresholdPx: Float,
    private val maxPullPx: Float = thresholdPx * 1.6f,
) {
    var distance by mutableStateOf(0f)
        private set

    val progress: Float get() = (distance / thresholdPx).coerceIn(0f, 1f)

    val armed: Boolean get() = distance >= thresholdPx

    /** Adds a downward overscroll delta; returns the distance actually consumed by the pull. */
    fun drag(delta: Float): Float {
        if (delta <= 0f) return 0f
        val before = distance
        distance = (distance + delta).coerceAtMost(maxPullPx)
        return distance - before
    }

    /** Ends the gesture: `true` means the pull reached the threshold and should refresh. */
    fun release(): Boolean {
        val fire = armed
        distance = 0f
        return fire
    }

    fun reset() {
        distance = 0f
    }

    init {
        require(thresholdPx > 0f) { "thresholdPx must be positive" }
    }
}

const val FEED_PULL_REFRESH_TAG: String = "thread-feed-pull-refresh"
const val FEED_PULL_INDICATOR_TAG: String = "thread-feed-pull-indicator"

/**
 * Pull-to-refresh around a feed stream.
 *
 * The gesture lives *outside* the list and never consumes a change: the list scrolls normally,
 * and only the downward overscroll it could not use moves the indicator. That keeps a pull from
 * stealing a click, a fling or a row long-press, and it means the same wrapper works for the
 * single-column list and the multi-column grid.
 *
 * [atTop] is the caller's read of its own list state; a pull anywhere else is ignored.
 */
@Composable
fun ThreadFeedPullRefresh(
    atTop: Boolean,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val thresholdPx = with(density) { PULL_THRESHOLD.roundToPx().toFloat() }
    val controller = remember(thresholdPx) { FeedPullRefreshController(thresholdPx) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(FEED_PULL_REFRESH_TAG)
            .pointerInput(atTop, refreshing) {
                if (!atTop || refreshing) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial,
                    )
                    var consumed = false
                    while (true) {
                        // The initial pass sees the raw delta before the list has a chance to
                        // consume it; `atTop` already proves the list has nothing to scroll up.
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (controller.release()) onRefresh()
                            break
                        }
                        // `positionChange()` is consumed-aware: once the list scrolls, the
                        // remaining delta is zero and the pull stops growing.
                        val dy = change.positionChange().y
                        if (dy > 0f) consumed = controller.drag(dy) > 0f || consumed
                    }
                    if (!consumed) controller.reset()
                }
            },
    ) {
        content()
        if (controller.distance > 0f || refreshing) {
            val colors = ThreadTheme.colors
            val typography = ThreadTheme.typography
            val spacing = ThreadTheme.spacing
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = spacing.s2)
                    .background(colors.surface, RoundedCornerShape(ThreadTheme.radii.full))
                    .padding(horizontal = spacing.s4, vertical = spacing.s2)
                    .testTag(FEED_PULL_INDICATOR_TAG),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = when {
                        refreshing -> "刷新中…"
                        controller.armed -> "松开刷新"
                        else -> "下拉刷新"
                    },
                    style = typography.meta,
                    color = colors.inkSecondary,
                )
            }
        }
    }
}

/** The reference's arm distance (`PullToRefresh.kt:36-123`: 72 dp). */
private val PULL_THRESHOLD = 72.dp
