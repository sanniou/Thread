package ai.saniou.thread.feature.search

import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.repository.SmartCollectionRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.usecase.search.GetSearchSuggestionsUseCase
import ai.saniou.thread.domain.usecase.search.SearchLocalContentUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import ai.saniou.thread.feature.search.GlobalSearchContract.Event
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlin.time.Clock
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.getString
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.s_210fce4b59

/**
 * Thin Voyager lifecycle/scope adapter. All behavior lives in [GlobalSearchStateHolder] so it
 * can be tested without Compose, Voyager or a Main dispatcher.
 */
class GlobalSearchViewModel(
    private val searchLocalContent: SearchLocalContentUseCase,
    observeWorkspaceSession: ObserveWorkspaceSessionUseCase,
    private val updateWorkspaceSession: UpdateWorkspaceSessionUseCase,
    private val smartCollectionRepository: SmartCollectionRepository,
    private val getSearchSuggestions: GetSearchSuggestionsUseCase? = null,
    private val sourceRepository: SourceRepository? = null,
) : ScreenModel {

    private val suggestionSourceIds = sourceRepository?.getAvailableSources()
        .orEmpty()
        .filter { it.capabilities.supportsSearchSuggestions }
        .map { it.id }

    private val holder = GlobalSearchStateHolder(
        dependencies = GlobalSearchDependencies(
            searchLocalContent = { query, types -> searchLocalContent(query, types) },
            observeWorkspaceSession = { observeWorkspaceSession() },
            updateWorkspaceSession = { transform -> updateWorkspaceSession(transform) },
            smartCollectionRepository = smartCollectionRepository,
            suggestionSourceIds = suggestionSourceIds,
            loadSuggestions = getSearchSuggestions?.let { useCase ->
                { sourceId: String, keyword: String ->
                    useCase(sourceId, keyword, isForum = false)
                }
            },
            now = { Clock.System.now().toEpochMilliseconds() },
            texts = GlobalSearchTextResolver { getString(Res.string.s_210fce4b59) },
        ),
        scope = screenModelScope,
    )

    val state: StateFlow<GlobalSearchUiState> = holder.state

    val effects = holder.effects

    fun onEvent(event: Event) = holder.onEvent(event)

    fun open(result: GlobalSearchResult) = holder.open(result)
}
