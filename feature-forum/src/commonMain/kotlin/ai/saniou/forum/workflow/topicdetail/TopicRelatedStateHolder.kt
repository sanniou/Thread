package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.workflow.image.ThreadImageProvider
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.workspace.RestorableContentKind
import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.usecase.thread.FetchTopicImagePageUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicImagesUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** Narrow dependency set of the related-content/workspace/image holder. */
data class TopicRelatedDependencies(
    val sourceId: String,
    val topicId: String,
    val contentGraph: ContentGraphRepository,
    val workspace: UpdateWorkspaceSessionUseCase,
    val getTopicImages: GetTopicImagesUseCase,
    val fetchTopicImagePage: FetchTopicImagePageUseCase,
    /** Injected so workspace timestamps are deterministic in tests. */
    val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
)

/**
 * Owns the topic screen's page-level collaborators:
 *
 * - the related-content pager, exposed through [TopicDetailUiState.related];
 * - the content-graph rebuild whenever metadata becomes available;
 * - workspace last-content bookkeeping on enter/leave (leave also emits the back effect);
 * - the topic image provider handed to the image preview route.
 */
class TopicRelatedStateHolder(
    private val dependencies: TopicRelatedDependencies,
    private val store: TopicDetailStore,
    private val scope: CoroutineScope,
) {
    private val graphReference = ContentReference(
        kind = ContentReferenceKind.TOPIC,
        id = dependencies.topicId,
        sourceId = dependencies.sourceId,
    )
    private val contentReference = RestorableContentReference(
        kind = RestorableContentKind.TOPIC,
        id = dependencies.topicId,
        sourceId = dependencies.sourceId,
        workspace = WorkspaceDestination.FORUM,
    )

    init {
        scope.launch {
            store.dispatch(
                TopicDetailAction.RelatedPagingChanged(
                    dependencies.contentGraph.getRelated(graphReference),
                ),
            )
        }
        scope.launch { markLastContent() }
        scope.launch {
            store.state
                .map { it.topicWrapper }
                .distinctUntilChanged()
                .collect { wrapper ->
                    if (wrapper is UiStateWrapper.Success) {
                        dependencies.contentGraph.rebuild(graphReference)
                    }
                }
        }
    }

    /** Clears the workspace pointer, then signals the page to pop (old ordering preserved). */
    fun leave() {
        scope.launch {
            clearLastContent()
            store.emit(TopicDetailEffect.NavigateBack)
        }
    }

    /** Builds the image provider for the current topic; channel info comes from the metadata. */
    fun imageProvider(): ThreadImageProvider {
        val metadata = (store.state.value.topicWrapper as? UiStateWrapper.Success)?.value
        return ThreadImageProvider(
            sourceId = dependencies.sourceId,
            threadId = dependencies.topicId,
            channelId = metadata?.channelId.orEmpty(),
            channelName = metadata?.channelName.orEmpty(),
            getTopicImagesUseCase = dependencies.getTopicImages,
            fetchTopicImagePageUseCase = dependencies.fetchTopicImagePage,
        )
    }

    private suspend fun markLastContent() {
        dependencies.workspace { current ->
            current.copy(
                lastContent = contentReference.copy(workspace = current.destination),
                updatedAtEpochMillis = dependencies.clock(),
            )
        }
    }

    private suspend fun clearLastContent() {
        dependencies.workspace { current ->
            val lastContent = current.lastContent
            if (lastContent?.kind == contentReference.kind &&
                lastContent.id == contentReference.id &&
                lastContent.sourceId == contentReference.sourceId
            ) {
                current.copy(
                    lastContent = null,
                    updatedAtEpochMillis = dependencies.clock(),
                )
            } else {
                current
            }
        }
    }
}
