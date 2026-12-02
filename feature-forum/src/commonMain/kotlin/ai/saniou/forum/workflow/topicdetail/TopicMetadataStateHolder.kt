package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.coreui.state.toAppError
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Event
import ai.saniou.thread.domain.source.ReportTarget
import ai.saniou.thread.domain.usecase.channel.GetChannelNameUseCase
import ai.saniou.thread.domain.usecase.post.PrepareReportUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicMetadataUseCase
import ai.saniou.thread.domain.usecase.thread.UpdateTopicLastAccessTimeUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Topic-level collaborators: metadata, channel name, reading history and reporting.
 * Reporting lives here because it needs the current metadata for the report target.
 */
data class TopicMetadataDependencies(
    val sourceId: String,
    val topicId: String,
    val getTopicMetadata: GetTopicMetadataUseCase,
    val getChannelName: GetChannelNameUseCase,
    val updateLastAccessTime: UpdateTopicLastAccessTimeUseCase,
    val prepareReport: PrepareReportUseCase,
    val supportsReport: Boolean,
    /** Epoch-millis clock for the reading-history write; injected by the composition root. */
    val now: () -> Long,
)

/**
 * Owns the metadata surface (the only page-level Loading/Error gate), forum name, the
 * once-per-open history write and the non-admin report flow.
 */
class TopicMetadataStateHolder(
    private val dependencies: TopicMetadataDependencies,
    private val store: TopicDetailStore,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<TopicDetailUiState> = store.state

    /** Incremented for each load so a stale collector can never overwrite a newer one. */
    private var loadGeneration = 0
    private var loadJob: Job? = null
    private var channelNameJob: Job? = null

    init {
        load(forceRefresh = false)
        updateLastAccessTime()
    }

    fun onEvent(event: Event) {
        when (event) {
            Event.Refresh, Event.RetryTopicLoad -> load(forceRefresh = true)
            is Event.ReportPost -> openReportDialog(event.postId)
            is Event.SubmitReport -> submitReport(event.reasonId)
            Event.DismissReport -> store.dispatch(TopicDetailAction.ReportDismissed)
            else -> Unit
        }
    }

    /** Re-reads metadata from the source; used by events and by successful votes. */
    fun refresh() {
        load(forceRefresh = true)
    }

    private fun load(forceRefresh: Boolean) {
        val generation = ++loadGeneration
        loadJob?.cancel()
        loadJob = scope.launch {
            store.dispatch(TopicDetailAction.MetadataLoading)
            dependencies.getTopicMetadata(
                sourceId = dependencies.sourceId,
                topicId = dependencies.topicId,
                forceRefresh = forceRefresh,
            )
                .catch { error ->
                    if (generation == loadGeneration) {
                        store.dispatch(
                            TopicDetailAction.MetadataFailed(
                                error.toAppError { load(forceRefresh = true) },
                            ),
                        )
                    }
                }
                .collectLatest { metadata ->
                    if (generation != loadGeneration) return@collectLatest
                    observeChannelName(metadata.channelId)
                    store.dispatch(TopicDetailAction.MetadataLoaded(metadata))
                }
        }
    }

    private fun observeChannelName(channelId: String) {
        channelNameJob?.cancel()
        channelNameJob = scope.launch {
            dependencies.getChannelName(dependencies.sourceId, channelId).collectLatest { name ->
                store.dispatch(TopicDetailAction.ForumNameChanged(name ?: ""))
            }
        }
    }

    private fun updateLastAccessTime() {
        // History only accepts numeric topic ids; other sources stay untouched.
        val topicId = dependencies.topicId.toLongOrNull() ?: return
        scope.launch {
            try {
                dependencies.updateLastAccessTime(
                    dependencies.sourceId,
                    topicId.toString(),
                    dependencies.now(),
                )
            } catch (_: Exception) {
                // Best-effort background update.
            }
        }
    }

    private fun openReportDialog(postId: String) {
        if (!dependencies.supportsReport) {
            scope.launch {
                store.emit(
                    TopicDetailEffect.ShowMessage(TopicDetailMessage.ReportUnsupported),
                )
            }
            return
        }
        if (postId.isBlank()) return
        store.dispatch(TopicDetailAction.ReportOpened(postId))
    }

    private fun submitReport(reasonId: String) {
        val postId = state.value.reportTargetPostId ?: return
        if (state.value.isSubmittingReport) return
        store.dispatch(TopicDetailAction.ReportSubmitting(true))
        scope.launch {
            val metadata = (state.value.topicWrapper as? UiStateWrapper.Success)?.value
            dependencies.prepareReport(
                sourceId = dependencies.sourceId,
                target = ReportTarget(
                    topicId = dependencies.topicId,
                    postId = postId,
                    channelId = metadata?.channelId,
                    channelName = metadata?.channelName,
                    reasonId = reasonId,
                ),
            ).fold(
                onSuccess = { handle ->
                    store.dispatch(TopicDetailAction.ReportHandled)
                    val url = handle.url?.takeIf(String::isNotBlank)
                    if (url != null) {
                        store.emit(TopicDetailEffect.OpenReportUrl(url))
                        store.emit(
                            TopicDetailEffect.ShowMessage(TopicDetailMessage.ReportPageReady),
                        )
                    } else {
                        store.emit(
                            TopicDetailEffect.ShowMessage(
                                TopicDetailMessage.ReportSubmitted(
                                    handle.message?.takeIf(String::isNotBlank),
                                ),
                            ),
                        )
                    }
                },
                onFailure = { error ->
                    store.dispatch(TopicDetailAction.ReportSubmitting(false))
                    store.emit(
                        TopicDetailEffect.ShowMessage(
                            TopicDetailMessage.ReportSubmitFailed(
                                error.message?.takeIf(String::isNotBlank),
                            ),
                        ),
                    )
                },
            )
        }
    }
}