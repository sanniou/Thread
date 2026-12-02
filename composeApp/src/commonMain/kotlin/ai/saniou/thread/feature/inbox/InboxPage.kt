package ai.saniou.thread.feature.inbox

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadSearchField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadEmptyReason
import ai.saniou.coreui.patterns.ThreadInlineError
import ai.saniou.coreui.patterns.ThreadScreenScaffold
import ai.saniou.coreui.patterns.ThreadStateHost
import ai.saniou.coreui.patterns.ThreadUiState
import ai.saniou.coreui.state.PagingAppendState
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.reader.workflow.articledetail.ArticleDetailPage
import ai.saniou.thread.FeedTopicRoute
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.feature.common.toThreadUiState
import ai.saniou.thread.feature.inbox.InboxContract.Event
import ai.saniou.thread.feature.social.SocialDetailPage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.label_inbox
import thread.composeapp.generated.resources.label_notification_inbox
import thread.composeapp.generated.resources.s_557ee228de
import thread.composeapp.generated.resources.s_862ebc4065
import thread.composeapp.generated.resources.s_ac210d6e7d
import thread.composeapp.generated.resources.s_d01a73e67b

object InboxPage : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel: InboxViewModel = rememberScreenModel()
        val state by viewModel.state.collectAsState()
        val inbox = state.inboxPagingData.collectAsLazyPagingItems()
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val uriHandler = LocalUriHandler.current
        val spacing = MaterialTheme.spacing

        LaunchedEffect(state.message) {
            state.message?.let {
                snackbar.showSnackbar(it)
                viewModel.onEvent(Event.MessageShown)
            }
        }

        fun open(reference: ContentReference?) {
            if (reference == null) return
            viewModel.onEvent(Event.OpenReference(reference))
        }

        LaunchedEffect(Unit) {
            viewModel.effects.collect { effect ->
                when (effect) {
                    is InboxEffect.OpenExternal -> uriHandler.openUri(effect.url)
                    is InboxEffect.Unsupported -> scope.launch { snackbar.showSnackbar(effect.reason) }
                    is InboxEffect.OpenInternal -> {
                        val resolution = effect.reference
                        when (resolution.kind) {
                            ContentReferenceKind.TOPIC -> navigator.push(
                                FeedTopicRoute(checkNotNull(resolution.sourceId), resolution.id),
                            )
                            ContentReferenceKind.COMMENT -> navigator.push(
                                FeedTopicRoute(
                                    checkNotNull(resolution.sourceId),
                                    checkNotNull(resolution.parentId),
                                ),
                            )
                            ContentReferenceKind.ARTICLE -> navigator.push(ArticleDetailPage(resolution.id))
                            ContentReferenceKind.SOCIAL_POST -> navigator.push(
                                SocialDetailPage(
                                    sourceId = checkNotNull(resolution.sourceId),
                                    postId = resolution.id,
                                ),
                            )
                            ContentReferenceKind.EXTERNAL_URL -> Unit
                        }
                    }
                }
            }
        }

        val hasActiveFilter = state.filter.query.isNotBlank() ||
            state.filter.unreadOnly ||
            state.filter.includeMuted ||
            state.filter.kind != null ||
            state.filter.sourceId != null
        val pagingState = inbox.toThreadUiState(
            emptyReason = if (hasActiveFilter) ThreadEmptyReason.Filtered else ThreadEmptyReason.NoData,
            fallbackErrorMessage = stringResource(Res.string.s_d01a73e67b),
        )

        Box(modifier = Modifier.fillMaxSize()) {
            ThreadScreenScaffold(
                title = stringResource(Res.string.label_notification_inbox),
                eyebrow = stringResource(Res.string.label_inbox),
                subtitle = stringResource(Res.string.s_862ebc4065),
                actions = {
                    ThreadButton(
                        onClick = { viewModel.onEvent(Event.MarkAllRead) },
                        text = stringResource(Res.string.s_ac210d6e7d),
                        variant = ThreadButtonVariant.Ghost,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.DoneAll,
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
                    item(key = "inbox-hero") {
                        InboxHero(state.summary)
                    }
                    item(key = "inbox-metrics") {
                        InboxMetrics(
                            total = state.summary.total,
                            unread = state.summary.unread,
                            sources = state.summary.sourceCounts.size,
                            muted = state.summary.muted,
                        )
                    }
                    item(key = "inbox-search") {
                        ThreadSearchField(
                            value = state.filter.query,
                            onValueChange = { viewModel.onEvent(Event.QueryChanged(it)) },
                            placeholder = stringResource(Res.string.s_557ee228de),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item(key = "inbox-filters") {
                        InboxKindFilterBar(
                            filter = state.filter,
                            onEvent = viewModel::onEvent,
                        )
                    }
                    if (state.summary.sourceCounts.isNotEmpty()) {
                        item(key = "inbox-source-filters") {
                            InboxSourceFilterBar(
                                filter = state.filter,
                                sourceCounts = state.summary.sourceCounts,
                                onEvent = viewModel::onEvent,
                            )
                        }
                    }
                    when (val current = pagingState) {
                        is ThreadUiState.Content -> {
                            (inbox.loadState.refresh as? LoadState.Error)?.let { refresh ->
                                item(key = "inbox-refresh-error") {
                                    ThreadInlineError(
                                        message = refresh.error.message
                                            ?: stringResource(Res.string.s_d01a73e67b),
                                        onRetry = inbox::retry,
                                    )
                                }
                            }
                            items(
                                count = inbox.itemCount,
                                key = { index -> inbox.peek(index)?.id ?: "inbox-$index" },
                            ) { index ->
                                inbox[index]?.let { event ->
                                    InboxEventCard(
                                        modifier = threadAnimateItem(),
                                        event = event,
                                        onOpen = {
                                            viewModel.onEvent(Event.MarkRead(event.id))
                                            open(event.reference)
                                        },
                                        onToggleRead = {
                                            viewModel.onEvent(Event.MarkRead(event.id, !event.isRead))
                                        },
                                        onToggleMute = {
                                            viewModel.onEvent(
                                                Event.SetSourceMuted(event.sourceId, !event.muted),
                                            )
                                        },
                                        onDelete = { viewModel.onEvent(Event.Delete(event.id)) },
                                    )
                                }
                            }
                            item(key = "inbox-paging-append") { PagingAppendState(inbox) }
                        }

                        else -> item(key = "inbox-state") {
                            ThreadStateHost(state = current, content = { _, _ -> })
                        }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}
