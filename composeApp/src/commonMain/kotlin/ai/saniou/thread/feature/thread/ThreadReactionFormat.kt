package ai.saniou.thread.feature.thread

/**
 * Compact count label for the post bar: `9999`, `1.2万`, `3亿`.
 *
 * The rows use the existing `compactCountLabel` (`1.2k`) for feed metadata; this one is the
 * Chinese short form the post bar asks for. It is pure integer arithmetic, so it is identical
 * on every platform and needs no locale/formatting dependency.
 */
internal fun compactPostCount(count: Long): String {
    val value = count.coerceAtLeast(0L)
    return when {
        value < 10_000L -> value.toString()
        value < 100_000_000L -> shortUnit(value, 10_000L, "万")
        else -> shortUnit(value, 100_000_000L, "亿")
    }
}

private fun shortUnit(value: Long, unit: Long, suffix: String): String {
    val whole = value / unit
    val tenth = (value % unit) / (unit / 10)
    return if (tenth == 0L) "$whole$suffix" else "$whole.$tenth$suffix"
}
