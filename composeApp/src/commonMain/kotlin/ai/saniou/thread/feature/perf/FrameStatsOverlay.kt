package ai.saniou.thread.feature.perf

import ai.saniou.coreui.v2.primitives.ThreadSurface
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val PERF_OVERLAY_TAG = "thread-perf-overlay"

/**
 * The frame-time overlay.
 *
 * Every number comes from [FrameStats], which is filled by a real
 * `withFrameNanos` loop; nothing is formatted from a guess. When the monitor has
 * not observed a frame yet it says so instead of showing 0 fps as if that were a
 * measurement.
 */
@Composable
fun FrameStatsOverlay(
    stats: FrameStats,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    ThreadSurface(
        modifier = modifier
            .widthIn(min = 180.dp, max = 240.dp)
            .testTag(PERF_OVERLAY_TAG),
        color = colors.surfaceOverlay,
        borderColor = colors.controlLine,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = ThreadThemeV2.spacing.s4,
                vertical = ThreadThemeV2.spacing.s3,
            ),
            verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
        ) {
            Text(
                text = "帧耗时",
                style = ThreadThemeV2.typography.label,
                color = colors.ink,
            )
            if (stats.frameCount == 0L) {
                Text(
                    text = "等待第一帧…",
                    style = ThreadThemeV2.typography.meta,
                    color = colors.inkMuted,
                )
            } else {
                StatRow(label = "预算", value = "${formatMillis(stats.budgetMillis)} ms")
                StatRow(label = "最慢", value = "${formatMillis(stats.worstFrameMillis)} ms")
                StatRow(
                    label = "掉帧",
                    value = "${stats.jankCount}/${stats.frameCount} (${formatPercent(stats.jankRatio)})",
                )
            }
            if (stats.recent.isNotEmpty()) {
                Text(
                    text = "最近",
                    style = ThreadThemeV2.typography.micro,
                    color = colors.inkMuted,
                )
                stats.recent.takeLast(3).asReversed().forEach { sample ->
                    Text(
                        text = "#${sample.index} ${formatMillis(sample.totalNanos / 1_000_000f)} ms",
                        style = ThreadThemeV2.typography.code,
                        color = colors.inkSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.widthIn(min = 160.dp),
    ) {
        Text(
            text = label,
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
        )
        Text(
            text = value,
            style = ThreadThemeV2.typography.numeric,
            color = ThreadThemeV2.colors.ink,
        )
    }
}

/** One decimal place: a frame time needs sub-millisecond resolution to be useful. */
private fun formatMillis(millis: Float): String {
    val scaled = (millis * 10f).toInt()
    return "${scaled / 10}.${scaled % 10}"
}

private fun formatPercent(ratio: Float): String {
    val percent = (ratio * 1000f).toInt()
    return "${percent / 10}.${percent % 10}%"
}
