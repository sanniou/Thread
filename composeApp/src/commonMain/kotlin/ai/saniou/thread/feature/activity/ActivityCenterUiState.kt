package ai.saniou.thread.feature.activity

import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.activity.ActivityItem
import ai.saniou.thread.domain.model.activity.ProductActionRequest

/**
 * The single immutable UI state of the Activity Center screen.
 *
 * [visibleItems] is a display-only projection, so the screen does not own filter/search logic.
 */
data class ActivityCenterUiState(
    val snapshot: ActivityCenterSnapshot = ActivityCenterSnapshot(),
    val filter: ActivityCenterContract.Filter = ActivityCenterContract.Filter.ATTENTION,
    val query: String = "",
    val runningConflictKeys: Set<String> = emptySet(),
    val pendingDangerAction: ProductActionRequest? = null,
    val outputTitle: String? = null,
    val outputPayload: String? = null,
    val message: String? = null,
) {
    val visibleItems: List<ActivityItem> get() {
        val needle = query.trim()
        return snapshot.items.filter { item ->
            filter.accepts(item) && (
                needle.isEmpty() || item.title.contains(needle, ignoreCase = true) ||
                    item.summary.contains(needle, ignoreCase = true) ||
                    item.sourceId?.contains(needle, ignoreCase = true) == true
                )
        }
    }
}
