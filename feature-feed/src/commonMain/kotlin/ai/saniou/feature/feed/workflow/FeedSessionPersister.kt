package ai.saniou.feature.feed.workflow

import ai.saniou.thread.domain.model.workspace.ListAnchor
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * Writes the feed slice of the workspace session on behalf of the holders.
 *
 * Selection edits mark the choice as explicit so a later restore does not fall back to
 * "everything selected". Writes are fire-and-forget on the holder scope, as before.
 */
class FeedSessionPersister(
    private val updateWorkspaceSession: UpdateWorkspaceSessionUseCase,
    private val scope: CoroutineScope,
) {

    fun persist(
        selectedSourceIds: Set<String>,
        includeReader: Boolean,
        selectedSocialSourceIds: Set<String>,
        includeSocial: Boolean,
        listAnchor: ListAnchor?,
    ) {
        scope.launch {
            updateWorkspaceSession { session ->
                session.copy(
                    feed = session.feed.copy(
                        selectedSourceIds = selectedSourceIds,
                        hasExplicitSourceSelection = true,
                        includeReader = includeReader,
                        selectedSocialSourceIds = selectedSocialSourceIds,
                        hasExplicitSocialSourceSelection = true,
                        includeSocial = includeSocial,
                        listAnchor = listAnchor,
                    ),
                    updatedAtEpochMillis = Clock.System.now().toEpochMilliseconds(),
                )
            }
        }
    }
}
