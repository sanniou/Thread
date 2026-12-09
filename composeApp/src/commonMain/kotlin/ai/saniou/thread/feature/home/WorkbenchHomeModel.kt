package ai.saniou.thread.feature.home

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.activity.ActivityDeepLink
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One "continue reading" entry: a thread/article the reader left unfinished. */
@Immutable
data class WorkbenchContinueItem(
    val id: String,
    val title: String,
    val sourceId: String,
    val sourceName: String,
    val source: ThreadSourceV2,
    /** 0f..1f reading progress; rendered as the 2dp progress rule. */
    val progress: Float,
    val meta: String,
) {
    init {
        require(id.isNotBlank()) { "Continue item needs an id" }
    }
}

/** One source row in the unread section. */
@Immutable
data class WorkbenchUnreadSourceItem(
    val sourceId: String,
    val name: String,
    val source: ThreadSourceV2,
    val unread: Int,
) {
    init {
        require(unread >= 0) { "Unread count must not be negative" }
    }
}

/** One recent activity row (feed post, reply, notification) with its real actions. */
@Immutable
data class WorkbenchActivityItem(
    val id: String,
    val title: String,
    val meta: String,
    val source: ThreadSourceV2,
    val unread: Boolean = false,
    /** Repository state; RUNNING disables the primary action and shows its spinner. */
    val state: ActivityState = ActivityState.READY,
    /** Real retry/enable request built by the activity repository, null when none exists. */
    val primaryAction: ProductActionRequest? = null,
    /** Where a click really goes; null means the row has no addressable destination. */
    val deepLink: ActivityDeepLink? = null,
) {
    /**
     * A topic draft has no restore route (the composer restores channel drafts
     * only), so the row is shown read-only instead of pretending to continue it.
     */
    val canOpen: Boolean
        get() = deepLink != null &&
            deepLink.draftKey?.targetKind != PostDraftTargetKind.TOPIC
}

/** One discoverable source or channel in the "发现" section. */
@Immutable
data class WorkbenchDiscoveryItem(
    val id: String,
    val name: String,
    val detail: String,
    val source: ThreadSourceV2,
    val count: Int = 0,
)

/** The four content groups of Home (T1). */
@Immutable
data class WorkbenchHomeContent(
    val continueReading: List<WorkbenchContinueItem> = emptyList(),
    val unreadSources: List<WorkbenchUnreadSourceItem> = emptyList(),
    val activity: List<WorkbenchActivityItem> = emptyList(),
    val discoveries: List<WorkbenchDiscoveryItem> = emptyList(),
) {
    val isEmpty: Boolean
        get() = continueReading.isEmpty() &&
            unreadSources.isEmpty() &&
            activity.isEmpty() &&
            discoveries.isEmpty()
}

/** Screen state for [WorkbenchHomePage]; `loading` is only true before the first emission. */
@Immutable
data class WorkbenchHomeUiState(
    val content: WorkbenchHomeContent = WorkbenchHomeContent(),
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
) {
    val showEmpty: Boolean
        get() = !loading && error == null && content.isEmpty

    val showContent: Boolean
        get() = !content.isEmpty
}

/**
 * The narrow data contract Home needs. Deliberately four independent flows:
 * continue-reading (history/read state), unread per source, recent activity
 * (feed/notifications) and discoveries (source/channel catalog).
 *
 * The production adapter is intentionally not bundled here: the current
 * `HistoryRepository`/`InboxRepository` expose `PagingData`, not plain flows, so
 * mapping them requires a paging-to-list bridge in a later slice. This interface
 * is what that adapter must implement; the preview host supplies a fake.
 */
interface WorkbenchHomeFeed {
    fun observeContinueReading(): Flow<List<WorkbenchContinueItem>>
    fun observeUnreadSources(): Flow<List<WorkbenchUnreadSourceItem>>
    fun observeActivity(): Flow<List<WorkbenchActivityItem>>
    fun observeDiscoveries(): Flow<List<WorkbenchDiscoveryItem>>

    /** Refresh every backing source in parallel. Individual flows report results. */
    suspend fun refresh()
}

/**
 * Owns Home's passive state. No Compose or navigation dependency, so it runs in
 * tests with a `MutableStateFlow` fake and survives configuration changes.
 */
class WorkbenchHomeStateHolder(
    private val feed: WorkbenchHomeFeed,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(WorkbenchHomeUiState())
    val state: StateFlow<WorkbenchHomeUiState> = _state.asStateFlow()

    private var job: Job? = null

    /** Starts the four collectors. Idempotent. */
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            launch {
                feed.observeContinueReading().collect { items ->
                    _state.update {
                        it.copy(
                            content = it.content.copy(continueReading = items),
                            loading = false,
                        )
                    }
                }
            }
            launch {
                feed.observeUnreadSources().collect { items ->
                    _state.update {
                        it.copy(
                            content = it.content.copy(unreadSources = items),
                            loading = false,
                        )
                    }
                }
            }
            launch {
                feed.observeActivity().collect { items ->
                    _state.update {
                        it.copy(
                            content = it.content.copy(activity = items),
                            loading = false,
                        )
                    }
                }
            }
            launch {
                feed.observeDiscoveries().collect { items ->
                    _state.update {
                        it.copy(
                            content = it.content.copy(discoveries = items),
                            loading = false,
                        )
                    }
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** Effect: refresh all sources, keeping the last good content on failure. */
    fun refresh() {
        scope.launch {
            _state.update { it.copy(refreshing = true, error = null) }
            runCatching { feed.refresh() }
                .onSuccess {
                    _state.update { it.copy(refreshing = false) }
                }
                .onFailure { failure ->
                    _state.update { current ->
                        current.copy(refreshing = false, error = failure.message ?: failure::class.simpleName)
                    }
                }
        }
    }
}
