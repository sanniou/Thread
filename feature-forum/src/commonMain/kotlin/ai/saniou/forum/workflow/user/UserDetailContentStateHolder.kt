package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserDetailContract.Event
import ai.saniou.thread.domain.repository.UserContentRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The member content tabs only need the author-content repository. */
data class UserDetailContentDependencies(
    val sourceId: String,
    val userHash: String,
    val userContentRepository: UserContentRepository,
)

/**
 * Owns the two author-content pagers, the selected tab and the page-level back effect. Pagers
 * are created once in [init] and replaced only through the reducer.
 */
class UserDetailContentStateHolder(
    private val dependencies: UserDetailContentDependencies,
    private val store: UserDetailStore,
    private val scope: CoroutineScope,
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
            Event.Back -> onBack()
            is Event.SwitchTab -> store.dispatch(UserDetailAction.TabChanged(event.tab))
            else -> Unit
        }
    }

    /** Pure navigation delegation: the screen owns the back stack. */
    private fun onBack() {
        scope.launch { store.emit(UserDetailContract.Effect.NavigateBack) }
    }
}
