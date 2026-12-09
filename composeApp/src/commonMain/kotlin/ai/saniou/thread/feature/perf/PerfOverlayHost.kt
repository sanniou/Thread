package ai.saniou.thread.feature.perf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Mounts the frame monitor and its overlay, or nothing at all.
 *
 * This is the switch that makes the overlay honest: while [enabled] is false the
 * composable returns before `rememberFrameStats` is ever called, so the
 * `withFrameNanos` loop does not exist and a normal session pays nothing for a
 * diagnostic it is not showing.
 */
@Composable
fun PerfOverlayHost(
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!enabled) return
    val stats = rememberFrameStats(enabled = true)
    Box(modifier = modifier) {
        FrameStatsOverlay(
            stats = stats,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
        )
    }
}
