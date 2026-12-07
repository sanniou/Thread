package ai.saniou.thread.v2.perf

import androidx.compose.runtime.Immutable

/** One frame that missed its budget, kept so the overlay can show a real history. */
@Immutable
data class FrameJankSampleV2(
    /** Frame index since the monitor started; monotonic, never re-ordered. */
    val index: Long,
    /** Total frame duration in nanoseconds, measured between two `withFrameNanos` ticks. */
    val totalNanos: Long,
    /** Nanoseconds spent in the frame's own work (build+layout+draw before the next tick). */
    val workNanos: Long,
    /** The budget this frame was compared against. */
    val budgetNanos: Long,
)

/**
 * What the frame monitor measured, in the exact numbers it measured.
 *
 * Nothing here is estimated: [frameCount] and [jankCount] are incremented per
 * observed frame, and [worstFrameNanos] is a real maximum. The overlay renders
 * these values and nothing else.
 */
@Immutable
data class FrameStatsV2(
    val frameCount: Long = 0,
    val jankCount: Long = 0,
    val worstFrameNanos: Long = 0,
    val budgetNanos: Long = 0,
    val recent: List<FrameJankSampleV2> = emptyList(),
    val running: Boolean = false,
) {
    /** Share of observed frames that missed the budget, 0..1. Zero before the first frame. */
    val jankRatio: Float
        get() = if (frameCount == 0L) 0f else jankCount.toFloat() / frameCount.toFloat()

    val worstFrameMillis: Float
        get() = worstFrameNanos / 1_000_000f

    val budgetMillis: Float
        get() = budgetNanos / 1_000_000f

    companion object {
        /** How many jank samples are kept for the overlay's history list. */
        const val MaxSamples: Int = 40
    }
}

/**
 * Accumulates frame measurements. Pure and testable: no Compose, no clocks.
 *
 * A frame is "janky" when its total duration exceeds the budget. Build and work
 * time are recorded separately (the reference client compares build and raster
 * independently) so a slow layout is distinguishable from a slow draw.
 */
object FrameStatsAccumulatorV2 {
    fun record(
        stats: FrameStatsV2,
        totalNanos: Long,
        workNanos: Long,
        budgetNanos: Long,
        index: Long,
    ): FrameStatsV2 {
        val janky = totalNanos > budgetNanos
        val nextRecent = if (!janky) {
            stats.recent
        } else {
            (stats.recent + FrameJankSampleV2(
                index = index,
                totalNanos = totalNanos,
                workNanos = workNanos,
                budgetNanos = budgetNanos,
            )).takeLast(FrameStatsV2.MaxSamples)
        }
        return stats.copy(
            frameCount = stats.frameCount + 1,
            jankCount = stats.jankCount + if (janky) 1 else 0,
            worstFrameNanos = maxOf(stats.worstFrameNanos, totalNanos),
            budgetNanos = budgetNanos,
            recent = nextRecent,
        )
    }

    /**
     * Budget for a display refresh rate.
     *
     * The reference client adds a fixed slack (`_budgetSlackUs = 1700`) because a
     * frame that lands one microsecond over 16.667 ms is not a visible hitch. The
     * same slack applies here, in nanoseconds, so the two implementations classify
     * the same frame the same way.
     */
    fun budgetNanosFor(refreshRateHz: Int): Long {
        val rate = refreshRateHz.coerceAtLeast(1)
        return 1_000_000_000L / rate + BudgetSlackNanos
    }

    const val BudgetSlackNanos: Long = 1_700_000L
}
