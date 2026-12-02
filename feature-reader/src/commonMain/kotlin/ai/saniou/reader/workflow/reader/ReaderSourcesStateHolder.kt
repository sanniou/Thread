package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.usecase.reader.GetArticleCountsUseCase
import ai.saniou.thread.domain.usecase.reader.GetFeedSourcesUseCase
import ai.saniou.thread.domain.usecase.reader.ObserveReaderSchedulerUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The narrow dependency set of the source list slice.
 *
 * `observeWorkspaceSession` restores the last selection and `sessionPersister` writes it back
 * on every selection change, so restore and persist stay next to the selection they own.
 */
data class ReaderSourcesDependencies(
    val getFeedSources: GetFeedSourcesUseCase,
    val getArticleCounts: GetArticleCountsUseCase,
    val observeScheduler: ObserveReaderSchedulerUseCase,
    val observeRefreshDiagnostics: ObserveRefreshDiagnosticsUseCase,
    val observeWorkspaceSession: ObserveWorkspaceSessionUseCase,
    val sessionPersister: ReaderSessionPersister,
)

/**
 * Owns the reader's source list: restored selection, source rows, per-source counts, the
 * refresh scheduler label and the shared refresh-failure banner.
 *
 * The holder is a plain class: no Android/Compose/Voyager/Kodein dependency, and all work
 * runs on the [scope] supplied by the caller.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderSourcesStateHolder(
    private val dependencies: ReaderSourcesDependencies,
    private val scope: CoroutineScope,
    private val store: ReaderStateStore,
) {

    init {
        scope.launch {
            val restored = dependencies.observeWorkspaceSession().first()
            store.dispatch(ReaderAction.SessionRestored(restored.reader))
        }
        scope.launch {
            dependencies.getFeedSources()
                .flatMapLatest { sources ->
                    if (sources.isEmpty()) {
                        flowOf(sources to emptyMap<String, Pair<Int, Int>>())
                    } else {
                        combine(
                            sources.map { source ->
                                dependencies.getArticleCounts(source.id)
                                    .map { counts -> source.id to counts }
                            },
                        ) { counts -> sources to counts.toMap() }
                    }
                }
                .collect { (sources, counts) ->
                    store.dispatch(ReaderAction.SourcesLoaded(sources, counts))
                }
        }
        scope.launch {
            dependencies.observeScheduler().collect { scheduler ->
                store.dispatch(ReaderAction.SchedulerChanged(scheduler))
            }
        }
        scope.launch {
            dependencies.observeRefreshDiagnostics().collect { tasks ->
                store.dispatch(ReaderAction.RefreshDiagnosticsChanged(tasks))
            }
        }
    }

    /** Selects one source (or "all articles" for `null`) and persists the new selection. */
    fun select(sourceId: String?) {
        store.dispatch(ReaderAction.FeedSourceSelected(sourceId))
        persistSelection()
    }

    private fun persistSelection() {
        val current = store.state.value
        dependencies.sessionPersister.persist(
            feedSourceId = current.selectedFeedSourceId,
            articleFilter = current.articleFilter,
            searchQuery = current.searchQuery,
            listAnchor = current.listAnchor,
        )
    }
}
