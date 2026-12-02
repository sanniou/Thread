package ai.saniou.forum.workflow.trend

import ai.saniou.forum.workflow.trend.TrendContract.Effect
import ai.saniou.forum.workflow.trend.TrendContract.Event
import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendPayload
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockMatcher
import ai.saniou.thread.domain.repository.TrendRepository
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal const val NOT_INTERESTED_UNSUPPORTED_MESSAGE = "当前页签不支持「不感兴趣」"
internal const val NOT_INTERESTED_DEFAULT_MESSAGE = "已标记不感兴趣"
internal const val NOT_INTERESTED_FAILED_MESSAGE = "标记不感兴趣失败"

/**
 * The narrow dependency set of the Trend screen. The use case and content-block observer are
 * adapted to the two calls this screen actually makes.
 */
data class TrendDependencies(
    val initialSourceId: String,
    val repository: TrendRepository,
    val submitNotInterested: suspend (
        sourceId: String,
        topicId: String,
        channelId: String?,
    ) -> Result<String>,
    val observeContentBlocks: () -> Flow<List<ContentBlock>>,
    /** Epoch-millis clock for the refresh token; injected by the composition root. */
    val now: () -> Long,
)

/**
 * Owns Trend orchestration: source/tab selection, the filtered pager and the
 *「不感兴趣」request lifecycle. Plain Kotlin: no DI, Compose, Voyager or dispatcher.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TrendStateHolder(
    private val dependencies: TrendDependencies,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(TrendUiState())
    val state: StateFlow<TrendUiState> = _state.asStateFlow()

    private val effectChannel = Channel<Effect>(Channel.BUFFERED)
    val effect: Flow<Effect> = effectChannel.receiveAsFlow()

    private val contentBlocks = MutableStateFlow<List<ContentBlock>>(emptyList())

    private val trendPagingFlow: Flow<PagingData<TrendItem>> = state
        .map { Triple(it.selectedSource, it.selectedTab, it.trendParams) }
        .distinctUntilChanged()
        .flatMapLatest { (source, tab, params) ->
            if (source == null || tab == null) {
                emptyFlow()
            } else {
                dependencies.repository.getTrendPagingData(source.id, tab, params)
            }
        }
        .combine(state.map { it.dismissedTopicIds }.distinctUntilChanged()) { paging, dismissed ->
            if (dismissed.isEmpty()) paging
            else paging.filter { it.topicId !in dismissed }
        }
        .combine(contentBlocks) { paging, blocks ->
            if (blocks.isEmpty()) paging
            else paging.filter { item ->
                !ContentBlockMatcher.shouldBlockContent(
                    text = listOfNotNull(item.title, item.contentPreview, item.channel)
                        .joinToString("\n"),
                    userId = item.payload["authorId"] as? String,
                    userName = item.payload["authorName"] as? String ?: item.author,
                    rules = blocks,
                )
            }
        }
        .cachedIn(scope)

    init {
        // One stable flow installed into the single state object; source/tab/date/refresh edits
        // swap the pager inside it, so the list keeps one LazyPagingItems instance.
        dispatch(TrendAction.PagingFlowChanged(trendPagingFlow))
        scope.launch {
            val sources = dependencies.repository.getAvailableTrendSources()
            dispatch(TrendAction.SourcesLoaded(sources))
            selectSource(dependencies.initialSourceId)
        }
        scope.launch {
            dependencies.observeContentBlocks().collect { contentBlocks.value = it }
        }
    }

    fun onEvent(event: Event) {
        when (event) {
            is Event.SelectSource -> selectSource(event.sourceId)

            is Event.SelectTab -> {
                val tab = state.value.availableTabs.find { it.id == event.tabId }
                if (tab != null) {
                    dispatch(TrendAction.TabSelected(tab))
                }
            }

            is Event.SelectDate -> dispatch(TrendAction.DateSelected(event.dayOffset))

            is Event.OnTrendItemClick -> scope.launch {
                effectChannel.send(event.item.toNavigationEffect())
            }

            Event.Refresh -> dispatch(
                TrendAction.Refreshed(dependencies.now()),
            )

            is Event.NotInterested -> handleNotInterested(event.item)
        }
    }

    private fun selectSource(sourceId: String) {
        val source = dependencies.repository.getTrendSource(sourceId)
            ?: dependencies.repository.getAvailableTrendSources().firstOrNull()
        if (source != null) {
            dispatch(TrendAction.SourceSelected(source, source.getTrendTabs()))
        }
    }

    private fun handleNotInterested(item: TrendItem) {
        val tab = state.value.selectedTab
        if (tab?.supportsNotInterested != true) {
            scope.launch {
                effectChannel.send(Effect.ShowSnackbar(NOT_INTERESTED_UNSUPPORTED_MESSAGE))
            }
            return
        }
        val current = state.value
        if (item.topicId in current.notInterestedInFlight ||
            item.topicId in current.dismissedTopicIds
        ) {
            return
        }
        dispatch(TrendAction.NotInterestedStarted(item.topicId))
        scope.launch {
            val result = dependencies.submitNotInterested(
                item.sourceId,
                item.topicId,
                item.payload[TrendPayload.CHANNEL_ID] as? String,
            )
            dispatch(TrendAction.NotInterestedFinished(item.topicId))
            result.fold(
                onSuccess = { message ->
                    dispatch(TrendAction.NotInterestedSucceeded(item.topicId))
                    effectChannel.send(
                        Effect.ShowSnackbar(message.ifBlank { NOT_INTERESTED_DEFAULT_MESSAGE }),
                    )
                },
                onFailure = { error ->
                    effectChannel.send(
                        Effect.ShowSnackbar(
                            error.message?.takeIf(String::isNotBlank)
                                ?: NOT_INTERESTED_FAILED_MESSAGE,
                        ),
                    )
                },
            )
        }
    }

    private fun TrendItem.toNavigationEffect(): Effect =
        when (val destination = destination()) {
            is TrendDestination.TopicHub -> Effect.NavigateToTopicHub(
                topicId = destination.topicId,
                topicName = destination.topicName,
                sourceId = sourceId,
            )

            is TrendDestination.Thread -> Effect.NavigateToThread(
                topicId = destination.topicId,
                sourceId = sourceId,
            )
        }

    private fun dispatch(action: TrendAction) {
        _state.update { TrendReducer.reduce(it, action) }
    }
}
