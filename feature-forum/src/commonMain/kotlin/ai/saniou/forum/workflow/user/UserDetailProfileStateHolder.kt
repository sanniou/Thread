package ai.saniou.forum.workflow.user

import ai.saniou.forum.workflow.user.UserDetailContract.Event
import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.usecase.user.UpdateUserProfileUseCase
import ai.saniou.thread.domain.usecase.user.UploadUserPortraitUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Collaborators needed by the self-profile edit dialog and the portrait upload. */
data class UserDetailProfileDependencies(
    val sourceId: String,
    val updateProfile: UpdateUserProfileUseCase,
    val uploadPortrait: UploadUserPortraitUseCase,
)

/**
 * Owns self-profile editing: the edit dialog fields, validation, profile update and portrait
 * upload. The pending portrait bytes are holder-local (they are never rendered), while the
 * selected file name is state.
 *
 * @param onProfileChanged called after a successful mutation so the relation holder can
 * refresh the profile payload.
 */
class UserDetailProfileStateHolder(
    private val dependencies: UserDetailProfileDependencies,
    private val store: UserDetailStore,
    private val scope: CoroutineScope,
    private val onProfileChanged: () -> Unit,
) {
    val state: StateFlow<UserDetailUiState> = store.state

    private var pendingPortraitBytes: ByteArray? = null
    private var pendingPortraitContentType: String = DEFAULT_CONTENT_TYPE

    fun onEvent(event: Event) {
        when (event) {
            Event.OpenEditProfile -> openEdit()
            Event.DismissEditProfile -> {
                clearPendingPortrait()
                store.dispatch(UserDetailAction.EditDismissed)
            }

            is Event.EditNickNameChanged ->
                store.dispatch(UserDetailAction.NickNameChanged(event.value))

            is Event.EditIntroChanged ->
                store.dispatch(UserDetailAction.IntroChanged(event.value))

            is Event.EditSexChanged -> store.dispatch(UserDetailAction.SexChanged(event.value))
            Event.SubmitEditProfile -> submitEdit()
            Event.PickPortrait -> pickPortrait()
            is Event.PortraitPicked -> portraitPicked(event)
            Event.UploadPortrait -> uploadPortrait()
            Event.ClearPendingPortrait -> clearPendingPortrait()
            Event.ConsumeActionMessage -> store.dispatch(UserDetailAction.MessageConsumed)
            else -> Unit
        }
    }

    private fun openEdit() {
        val current = state.value
        if (!current.canEditSelf) return
        val profile = current.profile
        clearPendingPortrait()
        store.dispatch(
            UserDetailAction.EditOpened(
                nickName = profile?.name.orEmpty(),
                intro = profile?.intro.orEmpty(),
                sex = profile?.sex ?: 0,
            ),
        )
    }

    private fun submitEdit() {
        val current = state.value
        if (!current.canEditSelf || current.isSavingProfile) return
        val nick = current.editNickName.trim()
        if (nick.isBlank()) {
            store.dispatch(UserDetailAction.MessageSet(UserDetailMessage.NickNameRequired))
            return
        }

        scope.launch {
            store.dispatch(UserDetailAction.SavingProfile(true))
            val request = ProfileEditRequest(
                nickName = nick,
                intro = current.editIntro.trim().take(500),
                sex = current.editSex.coerceIn(0, 2),
                birthdayTimeSec = current.profile?.birthdayTimeSec ?: 0L,
                birthdayShowStatus = current.profile?.birthdayShowStatus ?: false,
            )
            dependencies.updateProfile(dependencies.sourceId, request)
                .onSuccess { message ->
                    store.dispatch(
                        UserDetailAction.EditSubmitted(
                            message = message?.let(UserDetailMessage::Text),
                            nickName = nick,
                            intro = request.intro.ifBlank { null },
                            sex = request.sex,
                        ),
                    )
                    clearPendingPortrait()
                    onProfileChanged()
                }
                .onFailure { error ->
                    store.dispatch(
                        UserDetailAction.EditSubmitFailed(
                            error.message?.let(UserDetailMessage::Text),
                        ),
                    )
                }
        }
    }

    private fun pickPortrait() {
        if (!state.value.canPickPortrait) return
        scope.launch { store.emit(UserDetailContract.Effect.RequestPortraitPicker) }
    }

    private fun portraitPicked(event: Event.PortraitPicked) {
        if (!state.value.canEditSelf) return
        if (event.bytes.isEmpty()) {
            store.dispatch(UserDetailAction.MessageSet(UserDetailMessage.PortraitEmpty))
            return
        }
        if (event.bytes.size > MAX_PORTRAIT_BYTES) {
            store.dispatch(UserDetailAction.MessageSet(UserDetailMessage.PortraitTooLarge))
            return
        }
        pendingPortraitBytes = event.bytes
        pendingPortraitContentType = event.contentType
        store.dispatch(UserDetailAction.PortraitSelected(event.fileName))
    }

    private fun uploadPortrait() {
        val current = state.value
        if (!current.canEditSelf || current.isUploadingPortrait) return
        val bytes = pendingPortraitBytes
        val fileName = current.pendingPortraitFileName
        if (bytes == null || fileName.isNullOrBlank()) {
            store.dispatch(UserDetailAction.MessageSet(UserDetailMessage.PortraitNotSelected))
            return
        }

        scope.launch {
            store.dispatch(UserDetailAction.UploadingPortrait(true))
            dependencies.uploadPortrait(
                sourceId = dependencies.sourceId,
                fileName = fileName,
                bytes = bytes,
                contentType = pendingPortraitContentType,
            ).onSuccess { message ->
                clearPendingPortrait()
                store.dispatch(
                    UserDetailAction.PortraitUploaded(message?.let(UserDetailMessage::Text)),
                )
                onProfileChanged()
            }.onFailure { error ->
                store.dispatch(
                    UserDetailAction.PortraitUploadFailed(
                        error.message?.let(UserDetailMessage::Text),
                    ),
                )
            }
        }
    }

    private fun clearPendingPortrait() {
        pendingPortraitBytes = null
        pendingPortraitContentType = DEFAULT_CONTENT_TYPE
        store.dispatch(UserDetailAction.PendingPortraitCleared)
    }

    internal companion object {
        const val MAX_PORTRAIT_BYTES = 5 * 1024 * 1024
        private const val DEFAULT_CONTENT_TYPE = "application/octet-stream"
    }
}
