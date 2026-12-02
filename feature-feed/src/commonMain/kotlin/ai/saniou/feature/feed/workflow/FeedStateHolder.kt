package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.model.feed.TimelineItem
import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Composition and event routing for the unified feed screen.
 *
 * The screen is split into two concern-sized holders that share one [FeedStateStore]:
 *
 * - [FeedSourcesStateHolder] – source/filter drawer, restored selection, banner;
 * - [FeedTimelineStateHolder] – timeline paging, refresh, older posts, interactions, effects.
 *
 * The facade owns no behavior of its own; it only wires the store and forwards each event to
 * the holder that owns it. `FeedViewModel` is therefore a pure lifecycle adapter.
 */
class FeedStateHolder(
    sources: FeedSourcesDependencies,
    timeline: FeedTimelineDependencies,
    scope: CoroutineScope,
) {

    private val store = FeedStateStore()
    private val sourcesHolder = FeedSourcesStateHolder(sources, scope, store)
    private val timelineHolder = FeedTimelineStateHolder(timeline, scope, store)

    val state: StateFlow<FeedUiState> = store.state

    /** Stable paging flow; see [FeedTimelineStateHolder.timeline]. */
    val timeline: Flow<PagingData<TimelineItem>> = timelineHolder.timeline

    /** One-shot UI effects (paging refresh after a refresh/interaction). */
    val effects: Flow<FeedContract.Effect> = timelineHolder.effects

    fun onEvent(event: FeedContract.Event) {
        when (event) {
            is FeedContract.Event.ToggleSource,
            FeedContract.Event.ToggleReader,
            is FeedContract.Event.ToggleSocialSource,
            FeedContract.Event.ToggleSocial,
            FeedContract.Event.SelectAllSocialSources,
            FeedContract.Event.ClearSocialSources,
            FeedContract.Event.SelectAllSources,
            FeedContract.Event.ClearForumSources,
            -> sourcesHolder.onEvent(event)

            else -> timelineHolder.onEvent(event)
        }
    }
}
