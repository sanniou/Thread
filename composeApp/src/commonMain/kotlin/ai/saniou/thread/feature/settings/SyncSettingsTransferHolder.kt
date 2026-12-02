package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.sync.WebDavConfig
import ai.saniou.thread.domain.refresh.RefreshStatus
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.reader.ObserveReaderSchedulerUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.sync.ObserveWebDavConfigUseCase
import ai.saniou.thread.domain.usecase.sync.SaveWebDavConfigUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Owns the WebDAV form, local import/export, WebDAV backup/restore and the sync diagnostics
 * shown next to them.
 *
 * The holder is a plain class: it has no Android/Compose/Voyager dependency and runs on the
 * [scope] supplied by the caller. State changes flow exclusively through [SyncSettingsReducer].
 */
class SyncSettingsTransferHolder(
    private val store: SyncSettingsStore,
    private val observeWebDavConfig: ObserveWebDavConfigUseCase,
    private val saveWebDavConfig: SaveWebDavConfigUseCase,
    private val executeProductAction: ExecuteProductActionUseCase,
    private val observeReaderScheduler: ObserveReaderSchedulerUseCase,
    private val observeRefreshDiagnostics: ObserveRefreshDiagnosticsUseCase,
    private val texts: SyncSettingsTextResolver,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<SyncSettingsUiState> = store.state

    init {
        scope.launch {
            observeWebDavConfig().collect { config ->
                dispatch(
                    SyncSettingsAction.WebDavLoaded(
                        endpoint = config?.endpoint.orEmpty(),
                        username = config?.username.orEmpty(),
                        password = config?.password.orEmpty(),
                    ),
                )
            }
        }
        scope.launch {
            observeReaderScheduler().collect { scheduler ->
                dispatch(SyncSettingsAction.SchedulerLoaded(scheduler))
            }
        }
        scope.launch {
            observeRefreshDiagnostics().collect { tasks ->
                dispatch(
                    SyncSettingsAction.DiagnosticsLoaded(
                        activeRefreshCount = tasks.values.count { it.status == RefreshStatus.RUNNING },
                        failedRefreshCount = tasks.values.count { it.status == RefreshStatus.FAILED },
                    ),
                )
            }
        }
    }

    fun onEndpointChanged(value: String) = dispatch(SyncSettingsAction.EndpointChanged(value))

    fun onUsernameChanged(value: String) = dispatch(SyncSettingsAction.UsernameChanged(value))

    fun onPasswordChanged(value: String) = dispatch(SyncSettingsAction.PasswordChanged(value))

    fun saveWebDav() = launchWork {
        val current = state.value
        saveWebDavConfig(WebDavConfig(current.endpoint.trim(), current.username, current.password))
        dispatch(SyncSettingsAction.WorkSucceeded(texts.resolve(SyncSettingsText.WebDavSaved)))
    }

    fun clearWebDav() = launchWork {
        saveWebDavConfig(null)
        dispatch(SyncSettingsAction.WorkSucceeded(texts.resolve(SyncSettingsText.WebDavCleared)))
    }

    fun exportLocal() {
        scope.launch {
            dispatch(SyncSettingsAction.WorkStarted)
            executeProductAction(ProductActionRequest(ProductActionType.EXPORT_USER_DATA)).fold(
                onSuccess = { result ->
                    dispatch(SyncSettingsAction.ExportFinished(result.output.orEmpty()))
                },
                onFailure = { error -> showFailure(error) },
            )
        }
    }

    fun showImportLocal() = dispatch(
        SyncSettingsAction.DialogChanged(UserDataDialog(isImport = true)),
    )

    fun importLocal(payload: String) {
        scope.launch {
            dispatch(SyncSettingsAction.WorkStarted)
            executeProductAction(
                ProductActionRequest(ProductActionType.IMPORT_USER_DATA, payload = payload),
            ).fold(
                onSuccess = { result ->
                    dispatch(SyncSettingsAction.ImportFinished(result.message))
                },
                onFailure = { error -> showFailure(error) },
            )
        }
    }

    fun backupWebDav() = launchProductAction(ProductActionType.BACKUP_TO_WEBDAV)

    fun restoreWebDav() = launchProductAction(ProductActionType.RESTORE_FROM_WEBDAV)

    fun dismissDialog() = dispatch(SyncSettingsAction.DialogChanged(null))

    fun messageShown() = dispatch(SyncSettingsAction.MessageChanged(null))

    private fun launchProductAction(type: ProductActionType) {
        scope.launch {
            dispatch(SyncSettingsAction.WorkStarted)
            executeProductAction(ProductActionRequest(type)).fold(
                onSuccess = { result ->
                    dispatch(SyncSettingsAction.WorkSucceeded(result.message))
                },
                onFailure = { error -> showFailure(error) },
            )
        }
    }

    private fun launchWork(block: suspend () -> Unit) {
        scope.launch {
            dispatch(SyncSettingsAction.WorkStarted)
            runCatching { block() }.onFailure { error -> showFailure(error) }
        }
    }

    private suspend fun showFailure(error: Throwable) {
        dispatch(
            SyncSettingsAction.WorkFailed(
                error.message ?: texts.resolve(SyncSettingsText.ActionFailed),
            ),
        )
    }

    private fun dispatch(action: SyncSettingsAction) = store.dispatch(action)
}
