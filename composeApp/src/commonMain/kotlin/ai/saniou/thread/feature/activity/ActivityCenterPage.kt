package ai.saniou.thread.feature.activity

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonSize
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadSearchField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.patterns.ThreadConfirmDialog
import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadFilterBar
import ai.saniou.coreui.patterns.ThreadFilterItem
import ai.saniou.coreui.patterns.ThreadScreenScaffold
import ai.saniou.coreui.patterns.ThreadStateHost
import ai.saniou.coreui.patterns.ThreadUiState
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.coreui.widgets.ContextHero
import ai.saniou.forum.workflow.post.PostPage
import ai.saniou.thread.ForumUserRoute
import ai.saniou.thread.domain.model.activity.ActivityItem
import ai.saniou.thread.domain.model.activity.ActivityKind
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.activity.ProductActionDanger
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.feature.activity.ActivityCenterContract.Event
import ai.saniou.thread.feature.operations.OperationsPage
import ai.saniou.thread.feature.settings.SyncSettingsPage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import thread.composeapp.generated.resources.action_continue
import thread.composeapp.generated.resources.confirm_data_change
import thread.composeapp.generated.resources.confirm_permanent
import thread.composeapp.generated.resources.label_activity_center
import thread.composeapp.generated.resources.label_activity_short
import thread.composeapp.generated.resources.s_0b46d8806e
import thread.composeapp.generated.resources.s_149b3c638f
import thread.composeapp.generated.resources.s_39f95e3775
import thread.composeapp.generated.resources.s_8a6e4f192f
import thread.composeapp.generated.resources.s_ab0a804137
import thread.composeapp.generated.resources.s_c840cbecba
import thread.composeapp.generated.resources.s_d2ade1f772

object ActivityCenterPage : Screen {
    /** Test seam: marks the primary list/state surface for page-level UI smoke tests. */
    internal const val STATE_SLOT_TAG = "activity-center-state-slot"

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel: ActivityCenterViewModel = rememberScreenModel()
        val state by viewModel.state.collectAsState()
        val snackbar = remember { SnackbarHostState() }
        val clipboard = rememberThreadClipboard()
        val spacing = MaterialTheme.spacing

        LaunchedEffect(state.message) {
            state.message?.let {
                snackbar.showSnackbar(it)
                viewModel.onEvent(Event.MessageShown)
            }
        }

        fun open(item: ActivityItem) {
            val deepLink = item.deepLink ?: return
            val draftKey = deepLink.draftKey
            when {
                draftKey != null -> navigator.push(
                    PostPage(
                        sourceId = draftKey.sourceId,
                        channelId = draftKey.targetId.takeIf { draftKey.targetKind == PostDraftTargetKind.CHANNEL },
                        topicId = draftKey.targetId.takeIf { draftKey.targetKind == PostDraftTargetKind.TOPIC },
                    ),
                )

                item.kind == ActivityKind.AUTHENTICATION ->
                    deepLink.sourceId?.let { navigator.push(ForumUserRoute(it)) }

                deepLink.destination == WorkspaceDestination.OPERATIONS -> navigator.push(OperationsPage)
                deepLink.destination == WorkspaceDestination.SETTINGS -> navigator.push(SyncSettingsPage())
            }
        }

        val hasActiveFilter = state.query.isNotBlank() || state.filter != ActivityCenterContract.Filter.ALL
        val listState: ThreadUiState<Unit> = if (state.visibleItems.isNotEmpty()) {
            ThreadUiState.Content(Unit)
        } else {
            ThreadUiState.Empty(
                if (hasActiveFilter) ThreadEmptyReason.Filtered else ThreadEmptyReason.NoData,
            )
        }
        val filterItems = ActivityCenterContract.Filter.entries.map { filter ->
            ThreadFilterItem(
                id = filter.name,
                label = filter.label(),
                selected = state.filter == filter,
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            ThreadScreenScaffold(
                title = stringResource(Res.string.label_activity_center),
                eyebrow = stringResource(Res.string.label_activity_short),
                subtitle = stringResource(Res.string.s_39f95e3775),
                actions = {
                    ThreadButton(
                        onClick = { viewModel.onEvent(Event.ClearCompleted) },
                        text = stringResource(Res.string.s_149b3c638f),
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Sm,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                },
            ) { pagePadding ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = pagePadding,
                    verticalArrangement = Arrangement.spacedBy(spacing.listGap),
                ) {
                    item(key = "activity-hero") {
                        ContextHero(
                            title = if (state.snapshot.actionRequiredCount + state.snapshot.failedCount == 0) {
                                stringResource(Res.string.s_0b46d8806e)
                            } else {
                                stringResource(
                                    Res.string.s_ab0a804137,
                                    state.snapshot.actionRequiredCount + state.snapshot.failedCount,
                                )
                            },
                            subtitle = stringResource(Res.string.s_c840cbecba),
                            icon = Icons.Default.NotificationsActive,
                        )
                    }
                    item(key = "activity-metrics") {
                        ActivityMetrics(
                            running = state.snapshot.runningCount,
                            attention = state.snapshot.actionRequiredCount + state.snapshot.failedCount,
                            drafts = state.snapshot.draftCount,
                            completed = state.snapshot.items.count { it.state == ActivityState.COMPLETED },
                        )
                    }
                    item(key = "activity-search") {
                        ThreadSearchField(
                            value = state.query,
                            onValueChange = { viewModel.onEvent(Event.QueryChanged(it)) },
                            placeholder = stringResource(Res.string.s_8a6e4f192f),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item(key = "activity-filters") {
                        ThreadFilterBar(
                            items = filterItems,
                            onSelect = { item ->
                                val filter = ActivityCenterContract.Filter.entries
                                    .first { it.name == item.id }
                                viewModel.onEvent(Event.FilterChanged(filter))
                            },
                        )
                    }
                    when (listState) {
                        is ThreadUiState.Content -> items(
                            items = state.visibleItems,
                            key = ActivityItem::id,
                        ) { item ->
                            ActivityCard(
                                item = item,
                                working = item.primaryAction?.conflictKey in state.runningConflictKeys,
                                onOpen = { open(item) },
                                onExecute = { viewModel.onEvent(Event.Execute(it)) },
                                modifier = threadAnimateItem(),
                            )
                        }

                        else -> item(key = "activity-list-state") {
                            ThreadStateHost(
                                state = listState,
                                modifier = Modifier.testTag(STATE_SLOT_TAG),
                                content = { _, _ -> },
                            )
                        }
                    }
                    item(key = "activity-identities") {
                        IdentityStrip(state.snapshot.identities)
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }

        state.pendingDangerAction?.let { request ->
            val destructive = request.danger == ProductActionDanger.DESTRUCTIVE
            ThreadConfirmDialog(
                title = if (destructive) {
                    stringResource(Res.string.confirm_permanent)
                } else {
                    stringResource(Res.string.confirm_data_change)
                },
                message = request.confirmationText(),
                confirmLabel = stringResource(Res.string.action_continue),
                onConfirm = { viewModel.onEvent(Event.ConfirmDangerAction) },
                onDismiss = { viewModel.onEvent(Event.DismissDangerAction) },
                danger = destructive,
            )
        }

        state.outputPayload?.let { payload ->
            ActivityOutputDialog(
                title = state.outputTitle ?: stringResource(Res.string.s_d2ade1f772),
                payload = payload,
                onDismiss = { viewModel.onEvent(Event.DismissOutput) },
                onCopy = {
                    clipboard.copyText(payload)
                    viewModel.onEvent(Event.DismissOutput)
                },
            )
        }
    }
}
