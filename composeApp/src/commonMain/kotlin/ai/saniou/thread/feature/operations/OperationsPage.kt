package ai.saniou.thread.feature.operations

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonSize
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.layout.ThreadWindowWidthClass
import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadFilterBar
import ai.saniou.coreui.patterns.ThreadFilterItem
import ai.saniou.coreui.patterns.ThreadScreenScaffold
import ai.saniou.coreui.patterns.ThreadStateHost
import ai.saniou.coreui.patterns.ThreadUiState
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.coreui.widgets.AdaptiveModal
import ai.saniou.coreui.widgets.ContextHero
import ai.saniou.forum.workflow.source.SourceManagerPage
import ai.saniou.thread.feature.operations.OperationsContract.Event
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_close
import thread.composeapp.generated.resources.label_source_ops
import thread.composeapp.generated.resources.s_06b65ae162
import thread.composeapp.generated.resources.s_2426432239
import thread.composeapp.generated.resources.s_35050c33c1
import thread.composeapp.generated.resources.s_67a0fbb9dc
import thread.composeapp.generated.resources.s_6cff6c6817
import thread.composeapp.generated.resources.s_6d1fac16bc
import thread.composeapp.generated.resources.s_6dfb2feb93
import thread.composeapp.generated.resources.s_8dc0d03081
import thread.composeapp.generated.resources.s_be19319228
import thread.composeapp.generated.resources.s_d4289269a4
import thread.composeapp.generated.resources.s_d439a278bc
import thread.composeapp.generated.resources.s_e93afc81dc

object OperationsPage : Screen {
    /** Test seam: marks the primary list/state surface for page-level UI smoke tests. */
    internal const val STATE_SLOT_TAG = "operations-state-slot"

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel: OperationsViewModel = rememberScreenModel()
        val state by viewModel.state.collectAsState()
        val snackbar = remember { SnackbarHostState() }
        val clipboard = rememberThreadClipboard()
        val spacing = MaterialTheme.spacing
        val compactHeader = LocalThreadWindowInfo.current.widthClass == ThreadWindowWidthClass.Compact

        LaunchedEffect(state.message) {
            state.message?.let {
                snackbar.showSnackbar(it)
                viewModel.onEvent(Event.MessageShown)
            }
        }

        val sourcesState: ThreadUiState<Unit> = when {
            state.visibleSources.isNotEmpty() -> ThreadUiState.Content(Unit)
            state.snapshot.sources.isEmpty() -> ThreadUiState.Empty(ThreadEmptyReason.NoSource)
            state.filter != OperationsContract.Filter.ALL -> ThreadUiState.Empty(ThreadEmptyReason.Filtered)
            else -> ThreadUiState.Empty(ThreadEmptyReason.NoData)
        }
        val filterItems = OperationsContract.Filter.entries.map { filter ->
            ThreadFilterItem(
                id = filter.name,
                label = filter.label(),
                selected = state.filter == filter,
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            ThreadScreenScaffold(
                title = stringResource(Res.string.label_source_ops),
                eyebrow = stringResource(Res.string.s_d4289269a4),
                subtitle = stringResource(Res.string.s_d439a278bc),
                actions = {
                    if (compactHeader) {
                        ThreadIconButton(
                            icon = Icons.Default.BugReport,
                            contentDescription = stringResource(Res.string.s_be19319228),
                            onClick = { viewModel.onEvent(Event.ExportDiagnostic) },
                            variant = ThreadIconButtonVariant.Ghost,
                            enabled = !state.isExportingDiagnostic,
                        )
                        ThreadIconButton(
                            icon = Icons.Default.Hub,
                            contentDescription = stringResource(Res.string.s_67a0fbb9dc),
                            onClick = { navigator.push(SourceManagerPage()) },
                            variant = ThreadIconButtonVariant.Ghost,
                        )
                    } else {
                        ThreadButton(
                            onClick = { viewModel.onEvent(Event.ExportDiagnostic) },
                            text = stringResource(Res.string.s_be19319228),
                            variant = ThreadButtonVariant.Ghost,
                            size = ThreadButtonSize.Sm,
                            enabled = !state.isExportingDiagnostic,
                            loading = state.isExportingDiagnostic,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.BugReport,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )
                        ThreadButton(
                            onClick = { navigator.push(SourceManagerPage()) },
                            text = stringResource(Res.string.s_67a0fbb9dc),
                            variant = ThreadButtonVariant.Ghost,
                            size = ThreadButtonSize.Sm,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Hub,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )
                    }
                },
            ) { pagePadding ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = pagePadding,
                    verticalArrangement = Arrangement.spacedBy(spacing.listGap),
                ) {
                    item(key = "operations-hero") {
                        ContextHero(
                            icon = Icons.Default.MonitorHeart,
                            title = if (state.snapshot.failedRefreshCount == 0) {
                                stringResource(Res.string.s_2426432239)
                            } else {
                                stringResource(Res.string.s_6cff6c6817)
                            },
                            subtitle = stringResource(Res.string.s_8dc0d03081),
                            metric = stringResource(
                                Res.string.s_6d1fac16bc,
                                state.snapshot.sources.size,
                                state.snapshot.cachedItemCount,
                            ),
                        )
                    }
                    item(key = "operations-metrics") {
                        OperationsMetrics(
                            sourceCount = state.snapshot.sources.size,
                            activeCount = state.snapshot.activeRefreshCount,
                            failedCount = state.snapshot.failedRefreshCount,
                            cachedCount = state.snapshot.cachedItemCount,
                        )
                    }
                    item(key = "operations-filters") {
                        ThreadFilterBar(
                            items = filterItems,
                            onSelect = { item ->
                                val filter = OperationsContract.Filter.entries
                                    .first { it.name == item.id }
                                viewModel.onEvent(Event.FilterChanged(filter))
                            },
                        )
                    }
                    when (val current = sourcesState) {
                        is ThreadUiState.Content -> items(
                            items = state.visibleSources,
                            key = { "${it.kind}:${it.id}" },
                        ) { source ->
                            SourceHealthCard(
                                source = source,
                                isWorking = source.id in state.workingSourceIds,
                                onRetry = { viewModel.onEvent(Event.Retry(source)) },
                                onClearDiagnostic = { viewModel.onEvent(Event.ClearDiagnostic(source.id)) },
                                modifier = threadAnimateItem(),
                            )
                        }

                        else -> item(key = "operations-sources-state") {
                            ThreadStateHost(
                                state = current,
                                modifier = Modifier.testTag(STATE_SLOT_TAG),
                                content = { _, _ -> },
                            )
                        }
                    }
                    item(key = "operations-storage") {
                        StorageLocationCard(
                            storageDirectory = state.snapshot.storageDirectory,
                            onCopy = { clipboard.copyText(state.snapshot.storageDirectory) },
                        )
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }

        state.diagnosticPayload?.let { payload ->
            DiagnosticPayloadDialog(
                payload = payload,
                onDismiss = { viewModel.onEvent(Event.DiagnosticDismissed) },
                onCopy = {
                    clipboard.copyText(payload)
                    viewModel.onEvent(Event.DiagnosticDismissed)
                },
            )
        }
    }
}

@Composable
private fun DiagnosticPayloadDialog(
    payload: String,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    AdaptiveModal(
        onDismissRequest = onDismiss,
        paneTitle = stringResource(Res.string.s_e93afc81dc),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Text(
                stringResource(Res.string.s_35050c33c1),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                stringResource(Res.string.s_06b65ae162),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ThreadCard(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(spacing.lg),
            ) {
                SelectionContainer {
                    Text(
                        text = payload,
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(
                    space = spacing.sm,
                    alignment = Alignment.End,
                ),
            ) {
                ThreadButton(
                    onClick = onDismiss,
                    text = stringResource(Res.string.action_close),
                    variant = ThreadButtonVariant.Ghost,
                )
                ThreadButton(
                    onClick = onCopy,
                    text = stringResource(Res.string.s_6dfb2feb93),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
        }
    }
}
