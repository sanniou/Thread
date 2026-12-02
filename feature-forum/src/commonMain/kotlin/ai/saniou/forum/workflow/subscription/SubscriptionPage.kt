package ai.saniou.forum.workflow.subscription

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadTextField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.state.DefaultError
import ai.saniou.coreui.state.PagingStateLayout
import ai.saniou.coreui.state.PagingAppendState
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.widgets.PullToRefreshWrapper
import ai.saniou.coreui.widgets.AdaptiveModal
import ai.saniou.coreui.widgets.SaniouButton
import ai.saniou.coreui.widgets.SaniouTextButton
import ai.saniou.coreui.widgets.ThreadDetailScaffold
import ai.saniou.coreui.widgets.ThreadLoadingState
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.forum.ui.components.TopicCard
import ai.saniou.forum.ui.components.ThreadListSkeleton
import ai.saniou.forum.workflow.image.ImagePreviewPage
import ai.saniou.forum.workflow.image.ImagePreviewViewModelParams
import ai.saniou.forum.workflow.subscription.SubscriptionContract.Event
import ai.saniou.thread.domain.model.forum.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.subscription_cancel
import thread.feature_forum.generated.resources.subscription_confirm
import thread.feature_forum.generated.resources.subscription_empty
import thread.feature_forum.generated.resources.subscription_empty_hint
import thread.feature_forum.generated.resources.subscription_empty_no_id
import thread.feature_forum.generated.resources.subscription_empty_no_id_hint
import thread.feature_forum.generated.resources.subscription_generate_random
import thread.feature_forum.generated.resources.subscription_id_dialog_message
import thread.feature_forum.generated.resources.subscription_id_dialog_title
import thread.feature_forum.generated.resources.subscription_id_empty_error
import thread.feature_forum.generated.resources.subscription_id_label
import thread.feature_forum.generated.resources.subscription_local_label
import thread.feature_forum.generated.resources.subscription_pull_cloud
import thread.feature_forum.generated.resources.subscription_push_local
import thread.feature_forum.generated.resources.subscription_set_id
import thread.feature_forum.generated.resources.subscription_title
import thread.feature_forum.generated.resources.subscription_unknown_error
import thread.feature_forum.generated.resources.subscription_unsubscribe
import thread.feature_forum.generated.resources.eyebrow_following
import thread.feature_forum.generated.resources.s_66f2ea3cde
import thread.feature_forum.generated.resources.s_e7081deccc

data class SubscriptionPage(
    val onUpdateTitle: ((String) -> Unit)? = null,
    val onThreadClicked: (String) -> Unit,
) : Screen {

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val snackbarHostState = remember { SnackbarHostState() }
        val viewModel: SubscriptionViewModel = rememberScreenModel()
        val state by viewModel.state.collectAsStateWithLifecycle()

        val subscriptionTitle = stringResource(Res.string.subscription_title)
        LaunchedEffect(subscriptionTitle) {
            onUpdateTitle?.invoke(subscriptionTitle)
        }

        LaunchedEffect(viewModel.effect) {
            viewModel.effect.collectLatest { effect ->
                when (effect) {
                    is SubscriptionContract.Effect.OnUnsubscribeResult -> {
                        snackbarHostState.showSnackbar(effect.message ?: getString(Res.string.subscription_unknown_error))
                    }

                    is SubscriptionContract.Effect.OnPushResult -> {
                        snackbarHostState.showSnackbar(effect.message ?: getString(Res.string.subscription_unknown_error))
                    }
                }
            }
        }

        ThreadDetailScaffold(
                title = stringResource(Res.string.subscription_title),
                eyebrow = stringResource(Res.string.eyebrow_following),
                subtitle = if (state.subscriptionId.isNullOrBlank()) {
                    stringResource(Res.string.s_66f2ea3cde)
                } else {
                    stringResource(Res.string.s_e7081deccc)
                },
                onBack = navigator::pop,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                actions = {
                            ThreadIconButton(
                                icon = Icons.Default.CloudDownload,
                                contentDescription = stringResource(Res.string.subscription_pull_cloud),
                                onClick = { viewModel.onEvent(Event.OnPull) },
                                variant = ThreadIconButtonVariant.Ghost,
                            )
                            ThreadIconButton(
                                icon = Icons.Default.CloudUpload,
                                contentDescription = stringResource(Res.string.subscription_push_local),
                                onClick = { viewModel.onEvent(Event.OnPush) },
                                variant = ThreadIconButtonVariant.Ghost,
                                enabled = state.isPushEnabled,
                            )
                            ThreadIconButton(
                                icon = Icons.Default.Settings,
                                contentDescription = stringResource(Res.string.subscription_set_id),
                                onClick = { viewModel.onEvent(Event.OnShowSubscriptionIdDialog) },
                                variant = ThreadIconButtonVariant.Ghost,
                            )
                },
            ) { innerPadding ->
                when {
                    state.isLoading -> Box(modifier = Modifier.padding(innerPadding)) {
                        ThreadListSkeleton()
                    }

                    state.error != null -> ErrorContent(
                        error = state.error!!,
                        onRetry = {
                            if (state.subscriptionId == null) {
                                viewModel.onEvent(Event.OnShowSubscriptionIdDialog)
                            } else {
                                viewModel.onEvent(Event.OnPull)
                            }
                        },
                        modifier = Modifier.padding(innerPadding)
                    )

                    else -> SubscriptionContent(
                        state = state,
                        onEvent = viewModel::onEvent,
                        onThreadClicked = onThreadClicked,
                        onImageClick = { _, img ->
                            navigator.push(
                                ImagePreviewPage(
                                    ImagePreviewViewModelParams(
                                        initialImages = listOf(img),
                                    ),
                                )
                            )
                        },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
        }

        if (state.isShowSubscriptionIdDialog) {
            SubscriptionIdDialog(
                currentId = state.subscriptionId ?: "",
                onDismiss = { viewModel.onEvent(Event.OnHideSubscriptionIdDialog) },
                onConfirm = { id -> viewModel.onEvent(Event.OnSetSubscriptionId(id)) },
                onGenerateRandom = { viewModel.onEvent(Event.OnGenerateRandomSubscriptionId) }
            )
        }
    }
}

@Composable
private fun SubscriptionContent(
    state: SubscriptionContract.State,
    onEvent: (Event) -> Unit,
    onThreadClicked: (String) -> Unit,
    onImageClick: (String, Image) -> Unit,
    modifier: Modifier = Modifier,
) {
    val feeds = state.feeds.collectAsLazyPagingItems()
    PullToRefreshWrapper(
        onRefreshTrigger = { feeds.refresh() },
        modifier = modifier
    ) {
        PagingStateLayout(
            items = feeds,
            loading = {
                ThreadLoadingState(modifier = Modifier.fillMaxSize())
            },
            empty = { EmptyContent(hasId = state.subscriptionId != null) }
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = Dimens.contentMaxWidth),
                contentPadding = PaddingValues(
                    horizontal = LocalThreadWindowInfo.current.pageHorizontalPadding,
                    vertical = 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(
                    count = feeds.itemCount,
                    key = feeds.itemKey { "${it.sourceId}:${it.id}" },
                ) { index ->
                    val feed = feeds[index] ?: return@items
                    var showMenu by remember { mutableStateOf(false) }
                    var pressOffset by remember { mutableStateOf(DpOffset.Zero) }

                    Box(
                        modifier = threadAnimateItem().pointerInput(feed.id) {
                            detectTapGestures(
                                onLongPress = { offset ->
                                    showMenu = true
                                    pressOffset = DpOffset(offset.x.toDp(), offset.y.toDp())
                                },
                                onTap = {
                                    onThreadClicked(feed.id)
                                }
                            )
                        }
                    ) {
                        TopicCard(
                            topic = feed,
                            onClick = { onThreadClicked(feed.id) },
                            onImageClick = { img -> onImageClick(feed.id, img) },
                        )
                        if (feed.isLocal) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = stringResource(Res.string.subscription_local_label),
                                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                            offset = pressOffset
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.subscription_unsubscribe)) },
                                onClick = {
                                    onEvent(Event.OnUnsubscribe(feed.id))
                                    showMenu = false
                                }
                            )
                        }
                    }
                }

                item(key = "paging-append") { PagingAppendState(feeds) }
            }
        }
    }
}

@Composable
private fun ErrorContent(
    error: AppError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        DefaultError(error = error, onRetry = onRetry)
    }
}

@Composable
private fun EmptyContent(
    hasId: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(if (hasId) Res.string.subscription_empty else Res.string.subscription_empty_no_id),
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(if (hasId) Res.string.subscription_empty_hint else Res.string.subscription_empty_no_id_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SubscriptionIdDialog(
    currentId: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onGenerateRandom: () -> Unit,
) {
    var subscriptionId by remember { mutableStateOf(currentId) }
    var isError by remember { mutableStateOf(false) }

    AdaptiveModal(
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(Res.string.subscription_id_dialog_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(Res.string.subscription_id_dialog_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ThreadTextField(
                value = subscriptionId,
                onValueChange = {
                    subscriptionId = it
                    isError = false
                },
                label = stringResource(Res.string.subscription_id_label),
                modifier = Modifier.fillMaxWidth(),
                isError = isError,
                supportingText = if (isError) stringResource(Res.string.subscription_id_empty_error) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    if (subscriptionId.isBlank()) isError = true else onConfirm(subscriptionId)
                }),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ThreadButton(
                    onClick = onGenerateRandom,
                    text = stringResource(Res.string.subscription_generate_random),
                    variant = ThreadButtonVariant.Ghost,
                )
                ThreadButton(
                    onClick = onDismiss,
                    text = stringResource(Res.string.subscription_cancel),
                    variant = ThreadButtonVariant.Ghost,
                )
                ThreadButton(
                    onClick = {
                        if (subscriptionId.isBlank()) {
                            isError = true
                        } else {
                            onConfirm(subscriptionId)
                        }
                    },
                    text = stringResource(Res.string.subscription_confirm),
                )
            }
        }
    }
}
