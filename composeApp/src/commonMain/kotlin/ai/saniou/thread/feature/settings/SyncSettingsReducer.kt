package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.collection.SmartCollection
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor

/** The single immutable UI state of the Sync settings screen. */
typealias SyncSettingsUiState = SyncSettingsContract.State

/**
 * Everything that can happen to the Sync settings screen, including async completions.
 *
 * Events are user intents handled by [SyncSettingsViewModel]; actions are dispatched by the
 * state holders after they finish the orchestration that produced them.
 */
sealed interface SyncSettingsAction {
    data class EndpointChanged(val value: String) : SyncSettingsAction
    data class UsernameChanged(val value: String) : SyncSettingsAction
    data class PasswordChanged(val value: String) : SyncSettingsAction

    data class WebDavLoaded(
        val endpoint: String,
        val username: String,
        val password: String,
    ) : SyncSettingsAction

    data class SchedulerLoaded(val scheduler: ReaderSchedulerState) : SyncSettingsAction
    data class DiagnosticsLoaded(
        val activeRefreshCount: Int,
        val failedRefreshCount: Int,
    ) : SyncSettingsAction

    data class AppearanceLoaded(val appearance: AppearancePreferences) : SyncSettingsAction
    data class SmartCollectionsLoaded(val collections: List<SmartCollection>) : SyncSettingsAction
    data class SocialSourcesLoaded(val sources: List<SocialSourceDescriptor>) : SyncSettingsAction
    data class ContentBlocksLoaded(val blocks: List<ContentBlock>) : SyncSettingsAction

    data object WorkStarted : SyncSettingsAction
    data class WorkSucceeded(val message: String) : SyncSettingsAction
    data class WorkFailed(val message: String) : SyncSettingsAction
    data class ExportFinished(val payload: String) : SyncSettingsAction
    data class ImportFinished(val message: String?) : SyncSettingsAction

    data class DialogChanged(val dialog: UserDataDialog?) : SyncSettingsAction
    data class MessageChanged(val message: String?) : SyncSettingsAction
}

/**
 * Pure, synchronous state transitions for Sync settings.
 *
 * No coroutines, repositories, clocks or Compose here: the same state and action always
 * produce the same result, which is what makes the screen cheap to test.
 */
object SyncSettingsReducer {

    fun reduce(state: SyncSettingsUiState, action: SyncSettingsAction): SyncSettingsUiState =
        when (action) {
            is SyncSettingsAction.EndpointChanged -> state.copy(endpoint = action.value)
            is SyncSettingsAction.UsernameChanged -> state.copy(username = action.value)
            is SyncSettingsAction.PasswordChanged -> state.copy(password = action.value)

            is SyncSettingsAction.WebDavLoaded -> state.copy(
                endpoint = action.endpoint,
                username = action.username,
                password = action.password,
            )

            is SyncSettingsAction.SchedulerLoaded -> state.copy(scheduler = action.scheduler)
            is SyncSettingsAction.DiagnosticsLoaded -> state.copy(
                activeRefreshCount = action.activeRefreshCount,
                failedRefreshCount = action.failedRefreshCount,
            )

            is SyncSettingsAction.AppearanceLoaded -> state.copy(appearance = action.appearance)
            is SyncSettingsAction.SmartCollectionsLoaded -> state.copy(
                smartCollections = action.collections,
            )
            is SyncSettingsAction.SocialSourcesLoaded -> state.copy(socialSources = action.sources)
            is SyncSettingsAction.ContentBlocksLoaded -> state.copy(contentBlocks = action.blocks)

            SyncSettingsAction.WorkStarted -> state.copy(isWorking = true)
            is SyncSettingsAction.WorkSucceeded -> state.copy(
                isWorking = false,
                message = action.message,
            )
            is SyncSettingsAction.WorkFailed -> state.copy(
                isWorking = false,
                message = action.message,
            )
            is SyncSettingsAction.ExportFinished -> state.copy(
                isWorking = false,
                dialog = UserDataDialog(isImport = false, payload = action.payload),
            )
            is SyncSettingsAction.ImportFinished -> state.copy(
                isWorking = false,
                dialog = null,
                message = action.message,
            )

            is SyncSettingsAction.DialogChanged -> state.copy(dialog = action.dialog)
            is SyncSettingsAction.MessageChanged -> state.copy(message = action.message)
        }
}
