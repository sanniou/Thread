package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserDetailContract.Event
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.usecase.user.FollowUserUseCase
import ai.saniou.thread.domain.usecase.user.GetUserRelationProfileUseCase
import ai.saniou.thread.domain.usecase.user.UnfollowUserUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Capability lookup, relation profile and follow/unfollow collaborators. */
data class UserDetailRelationDependencies(
    val sourceId: String,
    val userHash: String,
    val sourceRepository: SourceRepository,
    val accountRepository: AccountRepository,
    val getProfile: GetUserRelationProfileUseCase,
    val follow: FollowUserUseCase,
    val unfollow: UnfollowUserUseCase,
)

/**
 * Owns relation orchestration: source capabilities, whether this is the signed-in account,
 * the relation profile load and follow/unfollow mutations.
 *
 * Loading only starts when the source supports follow or profile editing, matching the
 * pre-refactor behavior.
 */
class UserDetailRelationStateHolder(
    private val dependencies: UserDetailRelationDependencies,
    private val store: UserDetailStore,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<UserDetailUiState> = store.state

    init {
        loadRelation()
    }

    fun onEvent(event: Event) {
        when (event) {
            Event.ToggleFollow -> toggleFollow()
            else -> Unit
        }
    }

    /** Quiet profile refresh after a successful mutation (edit or portrait upload). */
    fun refreshProfile() {
        scope.launch { refreshProfileNow() }
    }

    private suspend fun refreshProfileNow() {
        dependencies.getProfile(dependencies.sourceId, dependencies.userHash)
            .onSuccess { store.dispatch(UserDetailAction.ProfileRefreshed(it)) }
    }

    private fun loadRelation() {
        scope.launch {
            val capabilities = dependencies.sourceRepository
                .getSource(dependencies.sourceId)
                ?.capabilities
            val supportsFollow = capabilities?.supportsUserFollow == true
            val supportsEdit = capabilities?.supportsProfileEdit == true
            val currentUid = dependencies.accountRepository
                .getCurrentAccount(dependencies.sourceId)
                .first()
                ?.uid
                .orEmpty()
            val userHash = dependencies.userHash
            val isSelf = currentUid.isNotBlank() && (
                currentUid == userHash || userHash.equals(currentUid, ignoreCase = true)
                )
            store.dispatch(
                UserDetailAction.CapabilitiesLoaded(
                    supportsUserFollow = supportsFollow,
                    supportsProfileEdit = supportsEdit,
                    isSelf = isSelf,
                ),
            )
            if (!supportsFollow && !supportsEdit) return@launch

            store.dispatch(UserDetailAction.ProfileLoading)
            dependencies.getProfile(dependencies.sourceId, userHash)
                .onSuccess { profile ->
                    store.dispatch(
                        UserDetailAction.ProfileLoaded(
                            profile = profile,
                            isSelfByProfile = currentUid.isNotBlank() && profile.userId == currentUid,
                        ),
                    )
                }
                .onFailure { error ->
                    store.dispatch(
                        UserDetailAction.ProfileLoadFailed(error.message?.let(UserDetailMessage::Text)),
                    )
                }
        }
    }

    private fun toggleFollow() {
        val current = state.value
        if (!current.supportsUserFollow || current.isFollowBusy || current.isSelf) return

        scope.launch {
            store.dispatch(UserDetailAction.FollowBusy(true))
            val following = current.profile?.isFollowing == true
            val result = if (following) {
                dependencies.unfollow(dependencies.sourceId, dependencies.userHash)
            } else {
                dependencies.follow(dependencies.sourceId, dependencies.userHash)
            }
            result
                .onSuccess { message ->
                    store.dispatch(
                        UserDetailAction.FollowSucceeded(
                            isFollowing = !following,
                            message = message?.let(UserDetailMessage::Text),
                        ),
                    )
                    refreshProfileNow()
                }
                .onFailure { error ->
                    store.dispatch(
                        UserDetailAction.FollowFailed(error.message?.let(UserDetailMessage::Text)),
                    )
                }
        }
    }
}
