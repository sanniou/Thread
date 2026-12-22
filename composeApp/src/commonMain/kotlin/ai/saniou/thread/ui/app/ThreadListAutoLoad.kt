package ai.saniou.thread.ui.app

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * End-of-list prefetch shared by every paged list.
 *
 * The next page loads when the last few rows are visible; there is no forward "load more"
 * button. [enabled] is the caller's guard (has-next, not already loading, no recorded
 * error), and [loadKey] resets the trigger when the list's identity changes (topic,
 * channel, tab). Layout changes after an append re-emit the snapshot so a viewport that
 * still sits at the bottom immediately asks for the following page.
 */
@Composable
internal fun ThreadListAutoLoad(
    listState: LazyListState,
    enabled: Boolean,
    loadKey: Any? = null,
    threshold: Int = 3,
    onLoad: () -> Unit,
) {
    val currentOnLoad by rememberUpdatedState(onLoad)
    val currentEnabled by rememberUpdatedState(enabled)
    LaunchedEffect(listState, loadKey) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            AutoLoadSnapshot(lastVisible, info.totalItemsCount, currentEnabled)
        }
            .distinctUntilChanged()
            .collect { snapshot ->
                if (!snapshot.enabled || snapshot.total <= 0) return@collect
                if (snapshot.lastVisible < snapshot.total - threshold) return@collect
                // Let the scroll settle before prefetching so a fling does not fire per frame.
                delay(200)
                if (currentEnabled) currentOnLoad()
            }
    }
}

private data class AutoLoadSnapshot(
    val lastVisible: Int,
    val total: Int,
    val enabled: Boolean,
)
