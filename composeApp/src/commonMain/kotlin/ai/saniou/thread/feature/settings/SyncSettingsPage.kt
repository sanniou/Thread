package ai.saniou.thread.feature.settings

import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.patterns.ThreadScreenScaffold
import ai.saniou.coreui.platform.LocalUserDataFileService
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.export_cancelled
import thread.composeapp.generated.resources.export_failed
import thread.composeapp.generated.resources.import_cancelled
import thread.composeapp.generated.resources.import_failed
import thread.composeapp.generated.resources.label_data_sync
import thread.composeapp.generated.resources.s_11f4ce0c4c
import thread.composeapp.generated.resources.s_3930ecdc05
import thread.composeapp.generated.resources.s_56fdd69721
import thread.composeapp.generated.resources.s_774fb84fcf

class SyncSettingsPage(
    private val showImportOnOpen: Boolean = false,
    private val initialImportPayload: String? = null,
) : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel: SyncSettingsViewModel = rememberScreenModel()
        val state by viewModel.state.collectAsState()
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val clipboard = rememberThreadClipboard()
        val userDataFileService = LocalUserDataFileService.current
        val spacing = MaterialTheme.spacing

        LaunchedEffect(showImportOnOpen, initialImportPayload) {
            when {
                !initialImportPayload.isNullOrBlank() ->
                    viewModel.onEvent(SyncSettingsContract.Event.ImportLocal(initialImportPayload))

                showImportOnOpen -> viewModel.onEvent(SyncSettingsContract.Event.ShowImportLocal)
            }
        }

        LaunchedEffect(state.message) {
            state.message?.let {
                snackbar.showSnackbar(it)
                viewModel.onEvent(SyncSettingsContract.Event.MessageShown)
            }
        }
        state.dialog?.let { dialog ->
            UserDataTransferDialog(
                dialog = dialog,
                isWorking = state.isWorking,
                onDismiss = { viewModel.onEvent(SyncSettingsContract.Event.DismissDialog) },
                onImport = { viewModel.onEvent(SyncSettingsContract.Event.ImportLocal(it)) },
                onExportToFile = userDataFileService?.let { service ->
                    {
                        scope.launch {
                            service.exportText("thread-user-data.json", dialog.payload).fold(
                                onSuccess = { path ->
                                    snackbar.showSnackbar(getString(Res.string.s_11f4ce0c4c, path))
                                    viewModel.onEvent(SyncSettingsContract.Event.DismissDialog)
                                },
                                onFailure = { error ->
                                    if (error.message != getString(Res.string.export_cancelled)) {
                                        snackbar.showSnackbar(
                                            error.message ?: getString(Res.string.export_failed),
                                        )
                                    }
                                },
                            )
                        }
                    }
                },
                onCopy = {
                    clipboard.copyText(dialog.payload)
                    scope.launch { snackbar.showSnackbar(getString(Res.string.s_56fdd69721)) }
                },
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            ThreadScreenScaffold(
                title = stringResource(Res.string.label_data_sync),
                eyebrow = stringResource(Res.string.s_774fb84fcf),
                subtitle = stringResource(Res.string.s_3930ecdc05),
                onBack = navigator::pop,
            ) { pagePadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(pagePadding),
                    verticalArrangement = Arrangement.spacedBy(spacing.section),
                ) {
                    AppearanceSection(
                        appearance = state.appearance,
                        onEvent = viewModel::onEvent,
                    )
                    SmartCollectionsSection(
                        collections = state.smartCollections,
                        onEvent = viewModel::onEvent,
                    )
                    SocialSourcesSection(
                        sources = state.socialSources,
                        onEvent = viewModel::onEvent,
                    )
                    ContentBlocksSection(
                        blocks = state.contentBlocks,
                        onEvent = viewModel::onEvent,
                    )
                    LocalTransferSection(
                        isWorking = state.isWorking,
                        hasFileService = userDataFileService != null,
                        onExport = { viewModel.onEvent(SyncSettingsContract.Event.ExportLocal) },
                        onShowImport = { viewModel.onEvent(SyncSettingsContract.Event.ShowImportLocal) },
                        onImportFile = {
                            userDataFileService?.let { service ->
                                scope.launch {
                                    service.importText().fold(
                                        onSuccess = { payload ->
                                            viewModel.onEvent(
                                                SyncSettingsContract.Event.ImportLocal(payload),
                                            )
                                        },
                                        onFailure = { error ->
                                            if (error.message != getString(Res.string.import_cancelled)) {
                                                snackbar.showSnackbar(
                                                    error.message ?: getString(Res.string.import_failed),
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        },
                    )
                    WebDavSection(
                        endpoint = state.endpoint,
                        username = state.username,
                        password = state.password,
                        isWorking = state.isWorking,
                        onEvent = viewModel::onEvent,
                    )
                    ReaderSchedulerSection(
                        scheduler = state.scheduler,
                        activeRefreshCount = state.activeRefreshCount,
                        failedRefreshCount = state.failedRefreshCount,
                    )
                    if (state.isWorking) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        )
                    }
                }
            }
            SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}
