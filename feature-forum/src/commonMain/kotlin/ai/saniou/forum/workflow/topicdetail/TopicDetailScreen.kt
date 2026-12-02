package ai.saniou.forum.workflow.topicdetail

import ai.saniou.corecommon.compose.rememberParameterizedScreenModel
import ai.saniou.coreui.composition.LocalContentLinkHandler
import ai.saniou.coreui.composition.LocalForumSourceId
import ai.saniou.coreui.interaction.ThreadShortcut
import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.interaction.threadShortcutHost
import ai.saniou.coreui.layout.ReadingCanvas
import ai.saniou.forum.ui.components.ReportReasonDialog
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.coreui.widgets.ActionItem
import ai.saniou.coreui.widgets.UnifiedActionBar
import ai.saniou.coreui.widgets.ThreadDetailScaffold
import ai.saniou.forum.ui.components.PageJumpDialog
import ai.saniou.forum.ui.components.ReferenceSheet
import ai.saniou.forum.ui.components.SubCommentsSheet
import ai.saniou.forum.workflow.image.ImagePreviewPage
import ai.saniou.forum.workflow.image.ImagePreviewViewModelParams
import ai.saniou.forum.workflow.post.PostPage
import ai.saniou.forum.workflow.reference.ReferenceContract
import ai.saniou.forum.workflow.reference.ReferenceViewModel
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Effect
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.Event
import ai.saniou.forum.workflow.user.UserDetailPage
import ai.saniou.thread.domain.model.content.toThreadUrl
import ai.saniou.thread.domain.model.forum.TopicMetadata
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.paging.compose.collectAsLazyPagingItems
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.eyebrow_forum_thread
import thread.feature_forum.generated.resources.refresh
import thread.feature_forum.generated.resources.reply
import thread.feature_forum.generated.resources.s_119feabb02
import thread.feature_forum.generated.resources.s_623b8e1c31
import thread.feature_forum.generated.resources.subscribe

/**
 * Topic detail screen: route identity, effects and dialogs live here; state, related paging,
 * workspace bookkeeping and the image provider come from [TopicDetailViewModel]. All rendering
 * is delegated to [TopicDetailContent].
 */
data class TopicDetailPage(
    val threadId: String,
) : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val snackbarHostState = remember { SnackbarHostState() }
        val lazyListState = rememberLazyListState()
        val coroutineScope = rememberCoroutineScope()
        val clipboard = rememberThreadClipboard()
        val sourceId = LocalForumSourceId.current
        val rootLinkHandler = LocalContentLinkHandler.current

        val viewModel: TopicDetailViewModel = rememberParameterizedScreenModel(
            tag = "$sourceId:$threadId",
        ) {
            TopicDetailViewModelParams(sourceId, threadId)
        }
        val state by viewModel.state.collectAsState()
        val related = state.related.collectAsLazyPagingItems()

        var showJumpDialog by rememberSaveable { mutableStateOf(false) }
        var showMenu by rememberSaveable { mutableStateOf(false) }

        val referenceViewModel: ReferenceViewModel = rememberScreenModel()
        var showReferencePopup by remember { mutableStateOf(false) }
        var currentReferenceId by remember { mutableStateOf(0L) }
        val referenceState by referenceViewModel.uiState.collectAsState()
        var highlightedReplyId by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(Unit) {
            var snackbarJob: Job? = null
            viewModel.effect.collect { effect ->
                when (effect) {
                    is Effect.ShowSnackbar -> {
                        snackbarJob?.cancel()
                        snackbarJob = coroutineScope.launch {
                            snackbarHostState.showSnackbar(effect.message)
                        }
                    }

                    is Effect.CopyToClipboard -> {
                        clipboard.copyText(effect.text)
                    }

                    is Effect.OpenReportUrl -> {
                        rootLinkHandler?.invoke(effect.url)
                    }

                    Effect.NavigateBack -> navigator.pop()
                }
            }
        }

        ThreadDetailScaffold(
            modifier = Modifier.threadShortcutHost(
                ThreadShortcut(Key.R) { viewModel.onEvent(Event.Refresh) },
                ThreadShortcut(Key.G) {
                    if (state.totalPages > 1) showJumpDialog = true
                },
                ThreadShortcut(Key.MoveHome) {
                    coroutineScope.launch { lazyListState.animateScrollToItem(0) }
                },
            ),
            title = state.forumName.ifBlank { stringResource(Res.string.s_623b8e1c31) },
            eyebrow = stringResource(Res.string.eyebrow_forum_thread),
            subtitle = stringResource(Res.string.s_119feabb02, threadId),
            onBack = { viewModel.onEvent(Event.Back) },
            actions = {
                TopicDetailHeaderActions(
                    state = state,
                    showMenu = showMenu,
                    onShowMenuChange = { showMenu = it },
                    onRefresh = { viewModel.onEvent(Event.Refresh) },
                    onToggleSubscription = { viewModel.onEvent(Event.ToggleSubscription) },
                    onJumpPage = { showJumpDialog = true },
                    onCopyLink = { viewModel.onEvent(Event.CopyLink) },
                    onBookmarkTopic = { viewModel.onEvent(Event.BookmarkTopic) },
                    onOpenForumDetail = { channelId, forumName ->
                        navigator.push(
                            ai.saniou.forum.workflow.forumdetail.ForumDetailPage(
                                sourceId = sourceId,
                                channelId = channelId,
                                forumName = forumName,
                            ),
                        )
                    },
                )
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (state.topicWrapper is UiStateWrapper.Success) {
                    UnifiedActionBar(
                        visible = true,
                        actions = buildList {
                            val metadata = (state.topicWrapper as? UiStateWrapper.Success<TopicMetadata>)?.value
                            if (metadata?.capabilities?.supportsReplies == true) {
                                add(
                                    ActionItem(
                                        label = stringResource(Res.string.reply),
                                        icon = Icons.Default.Edit,
                                        emphasized = true,
                                        onClick = {
                                            navigator.push(PostPage(sourceId = sourceId, topicId = metadata.id))
                                        },
                                    ),
                                )
                            }
                            add(
                                ActionItem(
                                    label = stringResource(Res.string.refresh),
                                    icon = Icons.Default.Refresh,
                                    onClick = { viewModel.onEvent(Event.Refresh) },
                                ),
                            )
                            add(
                                ActionItem(
                                    label = stringResource(Res.string.subscribe),
                                    icon = if (state.isSubscribed) {
                                        Icons.Filled.Favorite
                                    } else {
                                        Icons.Outlined.FavoriteBorder
                                    },
                                    onClick = { viewModel.onEvent(Event.ToggleSubscription) },
                                ),
                            )
                        },
                    )
                }
            },
        ) { innerPadding ->
            ReadingCanvas(modifier = Modifier.padding(innerPadding)) {
                TopicDetailContent(
                    state = state,
                    lazyListState = lazyListState,
                    onRefresh = { viewModel.onEvent(Event.Refresh) },
                    onTogglePoOnly = { viewModel.onEvent(Event.TogglePoOnlyMode) },
                    onToggleReverse = { viewModel.onEvent(Event.ToggleReverseOrder) },
                    onJumpPage = { showJumpDialog = true },
                    onRefClick = { refId ->
                        highlightedReplyId = refId.toString()
                        currentReferenceId = refId
                        referenceViewModel.onEvent(ReferenceContract.Event.GetReference(refId))
                        showReferencePopup = true
                    },
                    onImageClick = { initialIndex, images ->
                        navigator.push(
                            ImagePreviewPage(
                                ImagePreviewViewModelParams(
                                    imageProvider = viewModel.imageProvider(),
                                    initialImages = images,
                                    initialIndex = initialIndex,
                                ),
                            ),
                        )
                    },
                    onUpdateLastReadId = { id -> viewModel.onEvent(Event.UpdateLastReadReplyId(id)) },
                    onCopy = { viewModel.onEvent(Event.CopyContent(it)) },
                    onBookmark = { viewModel.onEvent(Event.BookmarkReply(it)) },
                    onBookmarkImage = { image -> viewModel.onEvent(Event.BookmarkImage(image)) },
                    onUpvote = { viewModel.onEvent(Event.UpvoteTopic) },
                    onDownvote = { viewModel.onEvent(Event.DownvoteTopic) },
                    onUserClick = { userHash -> navigator.push(UserDetailPage(sourceId, userHash)) },
                    onReplyClicked = { commentId -> viewModel.onEvent(Event.ShowSubComments(commentId)) },
                    onComposeReply = { reply ->
                        val metaId = (state.topicWrapper as? UiStateWrapper.Success)?.value?.id
                        navigator.push(
                            PostPage(
                                sourceId = sourceId,
                                topicId = metaId ?: reply.topicId,
                                quotePostId = reply.id,
                                replyUserId = reply.author.id.takeIf { it.isNotBlank() },
                                replyPreview = buildString {
                                    if (reply.floor > 0L) append("#${reply.floor} ")
                                    append(reply.author.name.ifBlank { reply.author.id })
                                },
                            ),
                        )
                    },
                    onReport = if (state.supportsReport) {
                        { comment -> viewModel.onEvent(Event.ReportPost(comment.id)) }
                    } else {
                        null
                    },
                    highlightedReplyId = highlightedReplyId,
                    related = related,
                    onOpenRelated = { rootLinkHandler?.invoke(it.reference.toThreadUrl()) },
                )
            }
        }

        if (state.showReportDialog) {
            ReportReasonDialog(
                isSubmitting = state.isSubmittingReport,
                onDismiss = { viewModel.onEvent(Event.DismissReport) },
                onSubmit = { reason -> viewModel.onEvent(Event.SubmitReport(reason.id)) },
            )
        }

        if (showJumpDialog) {
            PageJumpDialog(
                currentPage = state.currentPage.coerceIn(1, state.totalPages.coerceAtLeast(1)),
                totalPages = state.totalPages.coerceAtLeast(1),
                onDismissRequest = { showJumpDialog = false },
                onJumpToPage = { page -> viewModel.onEvent(Event.JumpToPage(page)) },
            )
        }

        if (showReferencePopup) {
            ReferenceSheet(
                refId = currentReferenceId,
                reply = referenceState.reply,
                isLoading = referenceState.isLoading,
                error = referenceState.error,
                onDismiss = {
                    showReferencePopup = false
                    referenceViewModel.onEvent(ReferenceContract.Event.Clear)
                },
                onJumpToThread = { linkedThreadId ->
                    showReferencePopup = false
                    referenceViewModel.onEvent(ReferenceContract.Event.Clear)
                    navigator.push(TopicDetailPage(threadId = linkedThreadId))
                },
            )
        }

        if (state.showSubCommentsDialog) {
            val parentFloorId = state.activeCommentId
            SubCommentsSheet(
                wrapper = state.subCommentsWrapper,
                hasMore = state.subCommentsHasMore,
                isLoadingMore = state.isLoadingMoreSubComments,
                onLoadMore = { viewModel.onEvent(Event.LoadMoreSubComments) },
                onDismiss = { viewModel.onEvent(Event.HideSubComments) },
                onRetry = { viewModel.onEvent(Event.RetrySubCommentsLoad) },
                onComposeReply = { reply ->
                    val metaId = (state.topicWrapper as? UiStateWrapper.Success)?.value?.id
                    val quoteId = parentFloorId?.takeIf { it.isNotBlank() } ?: reply.id
                    navigator.push(
                        PostPage(
                            sourceId = sourceId,
                            topicId = metaId ?: reply.topicId,
                            quotePostId = quoteId,
                            replyUserId = reply.author.id.takeIf { it.isNotBlank() },
                            replyPreview = buildString {
                                append(reply.author.name.ifBlank { reply.author.id })
                                append(" · 楼中楼")
                            },
                        ),
                    )
                },
            )
        }
    }
}
