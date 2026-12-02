@file:OptIn(ExperimentalUuidApi::class)

package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.FeedType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** User-facing strings the wizard needs; resolved by the composition root. */
sealed interface AddFeedSourceText {
    data object UrlRequired : AddFeedSourceText
}

fun interface AddFeedSourceTextResolver {
    suspend fun resolve(text: AddFeedSourceText): String
}

/**
 * The narrow dependency set of the add/edit feed source wizard. Nothing here is a service
 * locator: the analyzer, id factory and text resolver are passed by the composition root.
 */
data class AddFeedSourceDependencies(
    val sourceToEdit: FeedSource? = null,
    val analyzeUrl: (url: String) -> FeedType,
    val newSourceId: () -> String = { Uuid.random().toString() },
    val texts: AddFeedSourceTextResolver,
)

/**
 * Owns wizard orchestration: blank-URL validation, URL type analysis and source construction.
 *
 * The holder is a plain class: it has no Android/Compose/Voyager dependency and runs on the
 * [scope] supplied by the caller. State changes flow exclusively through
 * [AddFeedSourceReducer].
 */
class AddFeedSourceStateHolder(
    private val dependencies: AddFeedSourceDependencies,
    private val scope: CoroutineScope,
) {
    private val _uiState = MutableStateFlow(
        AddFeedSourceUiState.initial(dependencies.sourceToEdit),
    )
    val uiState: StateFlow<AddFeedSourceUiState> = _uiState.asStateFlow()

    /** Analyze the URL, then jump to the confirmation step (there is no discovery step yet). */
    fun onUrlEntered(url: String) {
        if (url.isBlank()) {
            scope.launch {
                dispatch(
                    AddFeedSourceAction.AnalysisFailed(
                        url = url,
                        error = dependencies.texts.resolve(AddFeedSourceText.UrlRequired),
                    ),
                )
            }
            return
        }

        dispatch(AddFeedSourceAction.AnalysisStarted(url))

        val feedType = dependencies.analyzeUrl(url)
        val newSource = FeedSource(
            id = dependencies.newSourceId(),
            name = url.substringAfterLast('/').substringBefore('.'),
            url = url,
            type = feedType,
            description = null,
            iconUrl = null,
            selectorConfig = emptyMap(),
            autoRefresh = true,
            refreshInterval = 3600000,
        )
        dispatch(AddFeedSourceAction.SourceConfirmed(newSource))
    }

    fun onSourceSelected(source: FeedSource) {
        dispatch(AddFeedSourceAction.SourceSelected(source))
    }

    fun onBack() {
        dispatch(AddFeedSourceAction.BackToInput)
    }

    /** The wizard itself has nothing left to persist; saving is delegated to the caller. */
    fun onConfirm(source: FeedSource) {
        dispatch(AddFeedSourceAction.SourceConfirmed(source))
    }

    private fun dispatch(action: AddFeedSourceAction) {
        _uiState.update { AddFeedSourceReducer.reduce(it, action) }
    }
}
