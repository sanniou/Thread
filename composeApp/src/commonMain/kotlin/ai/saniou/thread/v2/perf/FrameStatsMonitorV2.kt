package ai.saniou.thread.v2.perf

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

/**
 * The real frame monitor.
 *
 * While [enabled] the effect awaits `withFrameNanos` in a loop and records the
 * actual elapsed nanoseconds between ticks. Nothing is synthesized: if the
 * overlay is off the loop is not running at all (the effect key is [enabled]), so
 * the monitor cannot cost anything in a normal session.
 *
 * [budgetNanos] comes from the display's refresh rate; see
 * [FrameStatsAccumulatorV2.budgetNanosFor].
 */
@Composable
fun rememberFrameStatsV2(
    enabled: Boolean,
    budgetNanos: Long = FrameStatsAccumulatorV2.budgetNanosFor(DefaultRefreshRateHz),
): FrameStatsV2 {
    var stats by remember { mutableStateOf(FrameStatsV2()) }
    LaunchedEffect(enabled, budgetNanos) {
        if (!enabled) {
            stats = FrameStatsV2()
            return@LaunchedEffect
        }
        stats = FrameStatsV2(budgetNanos = budgetNanos, running = true)
        var index = 0L
        var previous = 0L
        while (true) {
            withFrameNanos { frameTime ->
                if (previous != 0L) {
                    val total = frameTime - previous
                    // The work a frame does happens between the previous tick and this
                    // one; without a separate CPU timer the honest split is "all of it".
                    stats = FrameStatsAccumulatorV2.record(
                        stats = stats,
                        totalNanos = total,
                        workNanos = total,
                        budgetNanos = budgetNanos,
                        index = index,
                    )
                    index += 1
                }
                previous = frameTime
            }
        }
    }
    return stats
}

/**
 * Fallback budget basis when the platform reports no refresh rate.
 *
 * 60 Hz is the conservative choice: it produces the tightest budget, so a frame
 * that would pass at 120 Hz is still reported as jank rather than hidden.
 */
const val DefaultRefreshRateHz: Int = 60
