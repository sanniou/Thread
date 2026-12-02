package ai.saniou.reader.workflow.reader

import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Writes the reader slice of the workspace session on behalf of the holders.
 *
 * Persisting is fire-and-forget on the holder scope (the same behavior as the previous
 * ViewModel): the user intent is never blocked on disk, and the whole reader slice is written
 * so a later restore sees one consistent snapshot.
 */
class ReaderSessionPersister(
    private val updateWorkspaceSession: UpdateWorkspaceSessionUseCase,
    private val scope: CoroutineScope,
    /** Epoch-millis clock for `updatedAtEpochMillis`; injected by the composition root. */
    private val now: () -> Long,
) {

    fun persist(
        feedSourceId: String?,
        articleFilter: ArticleFilter,
        searchQuery: String,
        listAnchor: ListAnchor?,
    ) {
        scope.launch {
            updateWorkspaceSession { session ->
                session.copy(
                    reader = session.reader.copy(
                        feedSourceId = feedSourceId,
                        articleFilter = articleFilter.name,
                        searchQuery = searchQuery,
                        listAnchor = listAnchor,
                    ),
                    updatedAtEpochMillis = now(),
                )
            }
        }
    }
}
