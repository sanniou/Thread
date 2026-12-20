package ai.saniou.thread.feature.profile

/** Kept for the summary card: drops the chips the user hid, keeping the rest in order. */
internal fun <T> filterStats(
    stats: List<T>,
    label: (T) -> String,
    prefs: ProfileStatsPrefs,
): List<T> = stats.filter { stat ->
    val key = ProfileStatKey.entries.firstOrNull { it.label == label(stat) } ?: return@filter true
    prefs.enabled(key)
}
