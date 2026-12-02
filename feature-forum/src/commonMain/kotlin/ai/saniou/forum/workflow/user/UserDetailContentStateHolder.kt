package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserDetailContract.Event
import ai.saniou.thread.domain.repository.UserContentRepository
import kotlinx.coroutines.flow.StateFlow

/** The member content tabs only need the author-content repository. */
data class UserDetailContentDependencies(
    val sourceId: String,
    val userHash: String,
    val userContentRepository: UserContentRepository,
)

/**
 * Owns the two author-content pagers and the selected tab. Pagers are created once in
 * [init] and replaced only through the reducer.
 */
class UserDetailContentStateHolder(
    private val dependencies: UserDetailContentDependencies,
    private val store: UserDetailStore,
) {
    val state: StateFlow<UserDetailUiState> = store.state

    init {
        store.dispatch(
            UserDetailAction.ContentLoaded(
                topics = dependencies.userContentRepository.getUserTopics(
                    dependencies.sourceId,
                    dependencies.userHash,
                ),
                comments = dependencies.userContentRepository.getUserComments(
                    dependencies.sourceId,
                    dependencies.userHash,
                ),
            ),
        )
    }

    fun onEvent(event: Event) {
        when (event) {
            is Event.SwitchTab -> store.dispatch(UserDetailAction.TabChanged(event.tab))
            else -> Unit
        }
    }
}
