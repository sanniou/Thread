package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.model.workspace.FeedWorkspaceState
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.usecase.source.GetAvailableSourcesUseCase
import ai.saniou.thread.domain.usecase.social.ObserveSocialSourcesUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The narrow dependency set of the feed's source-selection slice.
 *
 * `observeWorkspaceSession` restores the last selection and `sessionPersister` writes it back,
 * so restore and persist stay next to the selection they own.
 */
data class FeedSourcesDependencies(
    val getAvailableSources: GetAvailableSourcesUseCase,
    val observeSocialSources: ObserveSocialSourcesUseCase,
    val observeWorkspaceSession: ObserveWorkspaceSessionUseCase,
    val observeRefreshDiagnostics: ObserveRefreshDiagnosticsUseCase,
    val sessionPersister: FeedSessionPersister,
)

/**
 * Owns the feed's source/filter drawer: available forum and social sources, restored
 * selection, selection edits and the shared refresh-failure banner.
 *
 * Projection rules are preserved from the previous ViewModel: only sources that support feed
 * aggregation, sorted by name; only enabled social sources, sorted by display name.
 */
class FeedSourcesStateHolder(
    private val dependencies: FeedSourcesDependencies,
    private val scope: CoroutineScope,
    private val store: FeedStateStore,
) {

    private data class SourcesSnapshot(
        val sources: List<FeedContract.SourceOption>,
        val socialSources: List<FeedContract.SocialSourceOption>,
        val restored: FeedWorkspaceState,
    )

    init {
        scope.launch {
            combine(
                dependencies.getAvailableSources(),
                dependencies.observeSocialSources(),
                dependencies.observeWorkspaceSession(),
            ) { allSources, allSocialSources, session ->
                SourcesSnapshot(
                    sources = projectSources(allSources),
                    socialSources = projectSocialSources(allSocialSources),
                    restored = session.feed,
                )
            }.collect { snapshot ->
                store.dispatch(
                    FeedAction.SourcesLoaded(
                        sources = snapshot.sources,
                        socialSources = snapshot.socialSources,
                        restored = snapshot.restored,
                    ),
                )
            }
        }
        scope.launch {
            dependencies.observeRefreshDiagnostics().collect { tasks ->
                store.dispatch(FeedAction.RefreshDiagnosticsChanged(tasks))
            }
        }
    }

    fun onEvent(event: FeedContract.Event) {
        when (event) {
            is FeedContract.Event.ToggleSource -> {
                store.dispatch(FeedAction.SourceToggled(event.sourceId))
                persistSelection()
            }

            FeedContract.Event.ToggleReader -> {
                store.dispatch(FeedAction.ReaderInclusionToggled)
                persistSelection()
            }

            is FeedContract.Event.ToggleSocialSource -> {
                store.dispatch(FeedAction.SocialSourceToggled(event.sourceId))
                persistSelection()
            }

            FeedContract.Event.ToggleSocial -> {
                store.dispatch(FeedAction.SocialInclusionToggled)
                persistSelection()
            }

            FeedContract.Event.SelectAllSocialSources -> {
                store.dispatch(FeedAction.AllSocialSourcesSelected)
                persistSelection()
            }

            FeedContract.Event.ClearSocialSources -> {
                store.dispatch(FeedAction.SocialSourcesCleared)
                persistSelection()
            }

            FeedContract.Event.SelectAllSources -> {
                store.dispatch(FeedAction.AllSourcesSelected)
                persistSelection()
            }

            FeedContract.Event.ClearForumSources -> {
                store.dispatch(FeedAction.ForumSourcesCleared)
                persistSelection()
            }

            // Owned by FeedTimelineStateHolder.
            else -> Unit
        }
    }

    private fun projectSources(sources: List<Source>): List<FeedContract.SourceOption> = sources
        .filter { it.capabilities.supportsFeedAggregation }
        .sortedBy { it.name }
        .map { FeedContract.SourceOption(it.id, it.name) }

    private fun projectSocialSources(
        sources: List<SocialSourceDescriptor>,
    ): List<FeedContract.SocialSourceOption> = sources
        .filter { it.enabled }
        .sortedBy { it.displayName }
        .map {
            FeedContract.SocialSourceOption(
                id = it.id,
                name = it.displayName,
                host = it.baseUrl.substringAfter("://").substringBefore('/'),
            )
        }

    private fun persistSelection() {
        val current = store.state.value
        dependencies.sessionPersister.persist(
            selectedSourceIds = current.selectedSourceIds,
            includeReader = current.includeReader,
            selectedSocialSourceIds = current.selectedSocialSourceIds,
            includeSocial = current.includeSocial,
            listAnchor = current.listAnchor,
        )
    }
}
