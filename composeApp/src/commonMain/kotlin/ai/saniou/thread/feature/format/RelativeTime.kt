package ai.saniou.thread.feature.format

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS
private const val WEEK_MS = 7 * DAY_MS

/**
 * Relative time copy used by feed rows and post headers.
 *
 * Kept pure and dependency-free so list mapping stays deterministic in tests and
 * previews. Beyond a week the label degrades to weeks/months rather than a date,
 * because the app has no cross-platform date formatter in common code yet.
 */
fun relativeTimeLabel(nowEpochMs: Long, thenEpochMs: Long): String {
    val delta = (nowEpochMs - thenEpochMs).coerceAtLeast(0L)
    return when {
        delta < MINUTE_MS -> "刚刚"
        delta < HOUR_MS -> "${delta / MINUTE_MS} 分钟前"
        delta < DAY_MS -> "${delta / HOUR_MS} 小时前"
        delta < WEEK_MS -> "${delta / DAY_MS} 天前"
        delta < 5 * WEEK_MS -> "${delta / WEEK_MS} 周前"
        else -> "${delta / (30 * DAY_MS).coerceAtLeast(1)} 个月前"
    }
}

/** Compact counts used by rows (`12`, `1.2k`). */
fun compactCountLabel(count: Long): String = when {
    count < 1_000 -> count.toString()
    count < 10_000 -> "${(count / 100) / 10.0}".trimEnd('0').trimEnd('.') + "k"
    else -> "${count / 1_000}k"
}
