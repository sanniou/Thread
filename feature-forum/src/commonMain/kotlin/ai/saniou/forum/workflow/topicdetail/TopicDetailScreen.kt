package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.composition.LocalContentLinkHandler
import ai.saniou.coreui.composition.LocalForumSourceId
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.interaction.ThreadShortcut
import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.interaction.threadShortcutHost
import ai.saniou.coreui.layout.ReadingCanvas
import ai.saniou.coreui.patterns.ThreadErrorState
import ai.saniou.forum.ui.components.ReportReasonDialog
import ai.saniou.coreui.patterns.ThreadStateLoading
import ai.saniou.coreui.patterns.ThreadUiError
import ai.saniou.coreui.patterns.ThreadUiState
import ai.saniou.coreui.patterns.ThreadStateHost
import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.coreui.state.localizedMessage
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.widgets.ActionItem
import ai.saniou.coreui.widgets.RelatedContentSection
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
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.State
import ai.saniou.forum.workflow.user.UserDetailPage
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.content.toThreadUrl
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.TopicMetadata
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.kodein.di.compose.localDI
import org.kodein.di.direct
import org.kodein.di.factory
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.bookmark_thread
import thread.feature_forum.generated.resources.copy_link
import thread.feature_forum.generated.resources.eyebrow_forum_thread
import thread.feature_forum.generated.resources.forum_detail_title
import thread.feature_forum.generated.resources.jump_page
import thread.feature_forum.generated.resources.more_options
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

        val di = localDI()
        val viewModel: TopicDetailViewModel = rememberScreenModel(tag = "$sourceId:$threadId") {
            di.direct.factory<TopicDetailViewModelParams, TopicDetailViewModel>()(
                TopicDetailViewModelParams(sourceId, threadId),
            )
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
                if (state.topicWrapper is UiStateWrapper.Success) {
                    ThreadIconButton(
                        icon = Icons.Default.Refresh,
                        contentDescription = stringResource(Res.string.refresh),
                        onClick = { viewModel.onEvent(Event.Refresh) },
                        variant = ThreadIconButtonVariant.Ghost,
                    )
                    ThreadIconButton(
                        onClick = { viewModel.onEvent(Event.ToggleSubscription) },
                        contentDescription = stringResource(Res.string.subscribe),
                        variant = ThreadIconButtonVariant.Ghost,
                        enabled = !state.isTogglingSubscription,
                    ) {
                        if (state.isTogglingSubscription) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = if (state.isSubscribed) {
                                    Icons.Filled.Favorite
                                } else {
                                    Icons.Outlined.FavoriteBorder
                                },
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Box {
                        ThreadIconButton(
                            icon = Icons.Default.MoreVert,
                            contentDescription = stringResource(Res.string.more_options),
                            onClick = { showMenu = !showMenu },
                            variant = ThreadIconButtonVariant.Ghost,
                        )
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false },
                        ) {
                            if (state.totalPages > 1) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.jump_page)) },
                                    onClick = {
                                        showJumpDialog = true
                                        showMenu = false
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.copy_link)) },
                                onClick = {
                                    viewModel.onEvent(Event.CopyLink)
                                    showMenu = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.bookmark_thread)) },
                                onClick = {
                                    viewModel.onEvent(Event.BookmarkTopic)
                                    showMenu = false
                                },
                            )
                            val meta =
                                (state.topicWrapper as? UiStateWrapper.Success<TopicMetadata>)?.value
                            if (meta?.capabilities?.supportsForumDetail == true) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.forum_detail_title)) },
                                    onClick = {
                                        navigator.push(
                                            ai.saniou.forum.workflow.forumdetail.ForumDetailPage(
                                                sourceId = sourceId,
                                                channelId = meta.channelId,
                                                forumName = meta.channelName,
                                            ),
                                        )
                                        showMenu = false
                                    },
                                )
                            }
                        }
                    }
                }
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

/**
 * State gate for the topic page.
 *
 * Only the metadata surface owns Loading/Error; the hero and reply pager are
 * rendered together inside [ThreadUiState.Content], which is what keeps the hero
 * mounted while replies load or fail.
 */
@Composable
private fun TopicDetailContent(
    state: State,
    lazyListState: LazyListState,
    onRefresh: () -> Unit,
    onTogglePoOnly: () -> Unit,
    onToggleReverse: () -> Unit,
    onJumpPage: () -> Unit,
    onRefClick: (Long) -> Unit,
    onImageClick: (Int, List<Image>) -> Unit,
    onUpdateLastReadId: (String) -> Unit,
    onCopy: (String) -> Unit,
    onBookmark: (Comment) -> Unit,
    onBookmarkImage: (Image) -> Unit,
    onUpvote: () -> Unit,
    onDownvote: () -> Unit,
    onUserClick: (String) -> Unit,
    onReplyClicked: (String) -> Unit,
    onComposeReply: (Comment) -> Unit,
    onReport: ((Comment) -> Unit)?,
    highlightedReplyId: String?,
    related: LazyPagingItems<RelatedContent>,
    onOpenRelated: (RelatedContent) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val topicState: ThreadUiState<TopicMetadata> = when (val wrapper = state.topicWrapper) {
        is UiStateWrapper.Loading -> ThreadUiState.Loading
        is UiStateWrapper.Error -> ThreadUiState.Error(
            error = ThreadUiError(message = wrapper.error.localizedMessage()),
            onRetry = onRefresh,
        )

        is UiStateWrapper.Success -> ThreadUiState.Content(wrapper.value)
    }

    ThreadStateHost(
        state = topicState,
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = Dimens.readingMaxWidth)
            .background(MaterialTheme.colorScheme.surface),
        loading = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = spacing.md,
                        vertical = spacing.md,
                    ),
                verticalArrangement = Arrangement.spacedBy(spacing.listGap),
            ) {
                TopicHeroSkeleton()
                ThreadStateLoading()
            }
        },
        error = { errorState ->
            ThreadErrorState(state = errorState, modifier = Modifier.fillMaxSize())
        },
    ) { metadata, _ ->
        TopicReplyList(
            state = state,
            metadata = metadata,
            lazyListState = lazyListState,
            onRefresh = onRefresh,
            onReplyClicked = onReplyClicked,
            onComposeReply = onComposeReply,
            onReport = onReport,
            onTogglePoOnly = onTogglePoOnly,
            onToggleReverse = onToggleReverse,
            onJumpPage = onJumpPage,
            onRefClick = onRefClick,
            onImageClick = onImageClick,
            onUpdateLastReadId = onUpdateLastReadId,
            onCopy = onCopy,
            onBookmark = onBookmark,
            onBookmarkImage = onBookmarkImage,
            onUpvote = onUpvote,
            onDownvote = onDownvote,
            onUserClick = onUserClick,
            highlightedReplyId = highlightedReplyId,
            related = related,
            onOpenRelated = onOpenRelated,
        )
    }
}
