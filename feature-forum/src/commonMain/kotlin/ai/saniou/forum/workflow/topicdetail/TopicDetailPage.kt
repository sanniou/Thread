package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.composition.LocalForumSourceId
import ai.saniou.coreui.interaction.ThreadShortcut
import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.interaction.threadShortcutHost
import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.layout.ReadingCanvas
import ai.saniou.coreui.state.*
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.widgets.ThreadDetailScaffold
import ai.saniou.coreui.widgets.SaniouButton
import ai.saniou.coreui.widgets.ShimmerContainer
import ai.saniou.coreui.widgets.VerticalSpacerSmall
import ai.saniou.coreui.widgets.RelatedContentSection
import ai.saniou.coreui.composition.LocalContentLinkHandler
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.forum.ui.components.*
import ai.saniou.forum.workflow.image.ImagePreviewPage
import ai.saniou.forum.workflow.image.ImagePreviewViewModelParams
import ai.saniou.forum.workflow.image.ThreadImageProvider
import ai.saniou.forum.workflow.post.PostPage
import ai.saniou.forum.workflow.reference.ReferenceContract
import ai.saniou.forum.workflow.reference.ReferenceViewModel
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.*
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.State
import ai.saniou.forum.workflow.user.UserDetailPage
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.content.toThreadUrl
import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.model.workspace.RestorableContentKind
import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.LazyPagingItems
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.kodein.di.direct
import org.kodein.di.instance
import org.kodein.di.compose.localDI
import thread.feature_forum.generated.resources.*
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.s_119feabb02
import thread.feature_forum.generated.resources.s_18e3bb9915
import thread.feature_forum.generated.resources.s_623b8e1c31

data class TopicDetailPage(
    val threadId: String,
) : Screen {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val di = localDI()
        val navigator = LocalNavigator.currentOrThrow
        val snackbarHostState = remember { SnackbarHostState() }
        val lazyListState = rememberLazyListState()
        val coroutineScope = rememberCoroutineScope()
        val clipboard = rememberThreadClipboard()
        val sourceId = LocalForumSourceId.current
        val updateWorkspaceSession = di.direct.instance<UpdateWorkspaceSessionUseCase>()
        val contentGraphRepository = di.direct.instance<ContentGraphRepository>()
        val rootLinkHandler = LocalContentLinkHandler.current

        val viewModel: TopicDetailViewModel = rememberScreenModel(tag = "$sourceId:$threadId") {
            di.direct.instance(arg = TopicDetailViewModelParams(sourceId, threadId))
        }
        val state by viewModel.state.collectAsState()
        val graphReference = remember(sourceId, threadId) {
            ContentReference(ContentReferenceKind.TOPIC, threadId, sourceId)
        }
        val relatedFlow = remember(graphReference) { contentGraphRepository.getRelated(graphReference) }
        val related = relatedFlow.collectAsLazyPagingItems()
        val contentReference = remember(sourceId, threadId) {
            RestorableContentReference(
                kind = RestorableContentKind.TOPIC,
                id = threadId,
                sourceId = sourceId,
                workspace = ai.saniou.thread.domain.model.workspace.WorkspaceDestination.FORUM,
            )
        }
        LaunchedEffect(contentReference) {
            updateWorkspaceSession { current ->
                current.copy(
                    lastContent = contentReference.copy(workspace = current.destination),
                    updatedAtEpochMillis = kotlin.time.Clock.System.now().toEpochMilliseconds(),
                )
            }
        }
        LaunchedEffect(state.topicWrapper) {
            if (state.topicWrapper is UiStateWrapper.Success) contentGraphRepository.rebuild(graphReference)
        }
        fun closeDetail() {
            coroutineScope.launch {
                updateWorkspaceSession { current ->
                    val lastContent = current.lastContent
                    if (lastContent?.kind == contentReference.kind &&
                        lastContent.id == contentReference.id &&
                        lastContent.sourceId == contentReference.sourceId
                    ) {
                        current.copy(
                            lastContent = null,
                            updatedAtEpochMillis = kotlin.time.Clock.System.now().toEpochMilliseconds(),
                        )
                    } else {
                        current
                    }
                }
                navigator.pop()
            }
        }

        var showJumpDialog by rememberSaveable { mutableStateOf(false) }
        var showMenu by rememberSaveable { mutableStateOf(false) }

        // 引用弹窗状态
        val referenceViewModel: ReferenceViewModel = rememberScreenModel()
        var showReferencePopup by remember { mutableStateOf(false) }
        var currentReferenceId by remember { mutableStateOf(0L) }
        val referenceState by referenceViewModel.uiState.collectAsState()
        var highlightedReplyId by remember { mutableStateOf<String?>(null) }

        // 处理副作用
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
            onBack = ::closeDetail,
            actions = {
                if (state.topicWrapper is UiStateWrapper.Success) {
                            IconButton(onClick = { viewModel.onEvent(Event.Refresh) }) {
                                Icon(Icons.Default.Refresh, contentDescription = stringResource(Res.string.refresh))
                            }
                            IconButton(
                                onClick = { viewModel.onEvent(Event.ToggleSubscription) },
                                enabled = !state.isTogglingSubscription
                            ) {
                                if (state.isTogglingSubscription) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                } else {
                                    Icon(
                                        imageVector = if (state.isSubscribed) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        contentDescription = stringResource(Res.string.subscribe)
                                    )
                                }
                            }
                            IconButton(onClick = { showMenu = !showMenu }) {
                                Icon(Icons.Default.MoreVert, contentDescription = stringResource(Res.string.more_options))
                            }
                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false }
                            ) {
                                if (state.totalPages > 1) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(Res.string.jump_page)) },
                                        onClick = {
                                            showJumpDialog = true
                                            showMenu = false
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.copy_link)) },
                                    onClick = {
                                        viewModel.onEvent(Event.CopyLink)
                                        showMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.bookmark_thread)) },
                                    onClick = {
                                        viewModel.onEvent(Event.BookmarkTopic)
                                        showMenu = false
                                    }
                                )
                            }
                }
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (state.topicWrapper is UiStateWrapper.Success) {
                    ai.saniou.coreui.widgets.UnifiedActionBar(
                        visible = true,
                        actions = buildList {
                            val metadata = (state.topicWrapper as? UiStateWrapper.Success<TopicMetadata>)?.value
                            if (metadata?.capabilities?.supportsReplies == true) {
                                add(
                                    ai.saniou.coreui.widgets.ActionItem(
                                        label = stringResource(Res.string.reply),
                                        icon = Icons.Default.Edit,
                                        emphasized = true,
                                        onClick = {
                                            navigator.push(PostPage(sourceId = sourceId, topicId = metadata.id))
                                        }
                                    )
                                )
                            }
                            add(
                                ai.saniou.coreui.widgets.ActionItem(
                                    label = stringResource(Res.string.refresh),
                                    icon = Icons.Default.Refresh,
                                    onClick = { viewModel.onEvent(Event.Refresh) }
                                )
                            )
                            add(
                                ai.saniou.coreui.widgets.ActionItem(
                                    label = stringResource(Res.string.subscribe),
                                    icon = if (state.isSubscribed) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    onClick = { viewModel.onEvent(Event.ToggleSubscription) }
                                )
                            )
                        }
                    )
                }
            }
        ) { innerPadding ->
            ReadingCanvas(modifier = Modifier.padding(innerPadding)) {
                ThreadContentRouter(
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
                        val meta = (state.topicWrapper as? UiStateWrapper.Success)?.value
                        navigator.push(
                            ImagePreviewPage(
                                ImagePreviewViewModelParams(
                                    imageProvider = ThreadImageProvider(
                                        sourceId = sourceId,
                                        threadId = threadId,
                                        channelId = meta?.channelId.orEmpty(),
                                        channelName = meta?.channelName.orEmpty(),
                                        getTopicImagesUseCase = di.direct.instance(),
                                        fetchTopicImagePageUseCase = di.direct.instance(),
                                    ),
                                    initialImages = images,
                                    initialIndex = initialIndex
                                )
                            )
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
                            )
                        )
                    },
                    highlightedReplyId = highlightedReplyId,
                    related = related,
                    onOpenRelated = { rootLinkHandler?.invoke(it.reference.toThreadUrl()) },
                )
            }
        }

        // 跳页对话框
        if (showJumpDialog) {
            PageJumpDialog(
                currentPage = state.currentPage.coerceIn(1, state.totalPages.coerceAtLeast(1)),
                totalPages = state.totalPages.coerceAtLeast(1),
                onDismissRequest = { showJumpDialog = false },
                onJumpToPage = { page -> viewModel.onEvent(Event.JumpToPage(page)) }
            )
        }

        // 引用弹窗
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
                onJumpToThread = { threadId ->
                    showReferencePopup = false
                    referenceViewModel.onEvent(ReferenceContract.Event.Clear)
                    navigator.push(TopicDetailPage(threadId = threadId))
                }
            )
        }

        // 楼中楼弹窗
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
                        )
                    )
                },
            )
        }
    }
}

// =================================================================================
// region UI Content Routers
// =================================================================================

@Composable
private fun ThreadContentRouter(
    modifier: Modifier = Modifier,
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
    onDownvote: () -> Unit = {},
    onUserClick: (String) -> Unit,
    onReplyClicked: (String) -> Unit,
    onComposeReply: (Comment) -> Unit,
    highlightedReplyId: String?,
    related: LazyPagingItems<RelatedContent>,
    onOpenRelated: (RelatedContent) -> Unit,
) {
    Box(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.TopCenter,
    ) {
        StateLayout(
            state = state.topicWrapper,
            onRetry = onRefresh,
            modifier = Modifier.fillMaxSize().widthIn(max = Dimens.readingMaxWidth),
            loading = { ThreadShimmer() },
            error = { error ->
                ThreadErrorContent(error = error, onRetry = onRefresh)
            }
        ) { metadata ->
            ThreadSuccessContent(
                state = state,
                metadata = metadata,
                lazyListState = lazyListState,
                onRefresh = onRefresh,
                onReplyClicked = onReplyClicked,
                    onComposeReply = onComposeReply,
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
}

@Composable
private fun ThreadErrorContent(error: AppError, onRetry: () -> Unit) {
    DefaultError(error = error, onRetry = onRetry)
}

// endregion

// =================================================================================
// region Shimmer / Loading States
// =================================================================================

@Composable
private fun ThreadShimmer() {
    ShimmerContainer { brush ->
        Column(
            modifier = Modifier.padding(Dimens.padding_standard),
            verticalArrangement = Arrangement.spacedBy(Dimens.padding_small)
        ) {
            // 主帖骨架屏
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(Dimens.corner_radius_large)
                    )
                    .padding(Dimens.padding_standard),
            ) {
                // 标题和作者信息
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(brush)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Box(
                            modifier = Modifier
                                .width(200.dp)
                                .height(20.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(brush)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(150.dp)
                                .height(12.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(brush)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 内容
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(brush)
                    )
                VerticalSpacerSmall()
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.8f)
                        .height(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(brush)
                )
                VerticalSpacerSmall()
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.6f)
                        .height(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(brush)
                )
                Spacer(modifier = Modifier.height(16.dp))

                // 图片占位
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(brush)
                )
            }

            // 回复骨架屏
            repeat(3) {
                SkeletonReplyItem(brush)
            }
        }
    }
}

@Composable
private fun ThreadReplyShimmer() {
    ShimmerContainer { brush ->
        Column(
            modifier = Modifier.padding(Dimens.padding_standard),
            verticalArrangement = Arrangement.spacedBy(Dimens.padding_small)
        ) {
            repeat(5) {
                SkeletonReplyItem(brush)
            }
        }
    }
}

// endregion

// =================================================================================
// region Success State UI Components
// =================================================================================

@OptIn(FlowPreview::class)
@Composable
fun ThreadSuccessContent(
    state: State,
    metadata: TopicMetadata,
    lazyListState: LazyListState,
    onRefresh: () -> Unit,
    onReplyClicked: (String) -> Unit,
    onComposeReply: (Comment) -> Unit,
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
    onDownvote: () -> Unit = {},
    onUserClick: (String) -> Unit,
    highlightedReplyId: String?,
    related: LazyPagingItems<RelatedContent>,
    onOpenRelated: (RelatedContent) -> Unit,
) {
    val replies = state.replies.collectAsLazyPagingItems()
    val allImages by remember(replies.itemSnapshotList) {
        derivedStateOf {
            replies.itemSnapshotList.items.flatMap(Comment::images)
        }
    }

    // Auto-scroll to last read position
    var hasScrolledToLastRead by remember { mutableStateOf(false) }

    LaunchedEffect(replies.itemCount, state.lastReadCommentId) {
        if (!hasScrolledToLastRead && state.lastReadCommentId.isNullOrBlank().not()) {
            val lastReadItemIndex =
                replies.itemSnapshotList.indexOfFirst { it?.id == state.lastReadCommentId }

            if (lastReadItemIndex != -1) {
                lazyListState.scrollToItem(lastReadItemIndex)
                hasScrolledToLastRead = true
            }
        }
    }

    // Update last read position
    LaunchedEffect(lazyListState, replies.itemCount) {
        snapshotFlow { lazyListState.firstVisibleItemIndex }
            .debounce(500L) // 防抖，避免滚动时频繁更新
            .collect { index ->
                if (replies.itemCount > 0 && index > 0) {
                    val replyIndex = index - 1
                    if (replyIndex < replies.itemCount) {
                        replies[replyIndex]?.let { reply ->
                            onUpdateLastReadId(reply.id)
                        }
                    }
                }
            }
    }

    PagingStateLayout(
        items = replies,
        loading = { ThreadReplyShimmer() },
        empty = { EmptyReplyContent(onRefresh = { replies.refresh() }) },
        error = { error ->
            ThreadErrorContent(
                error = error,
                onRetry = { replies.retry() }
            )
        }
    ) {
        ThreadList(
            state = state,
            metadata = metadata,
            lazyListState = lazyListState,
            onReplyClicked = onReplyClicked,
                    onComposeReply = onComposeReply,
            onTogglePoOnly = onTogglePoOnly,
            onToggleReverse = onToggleReverse,
            onJumpPage = onJumpPage,
            onRefClick = onRefClick,
            onImageClick = { image ->
                val initialIndex = allImages.indexOfFirst { it == image }
                    .coerceAtLeast(0)
                onImageClick(initialIndex, allImages)
            },
            onRefresh = onRefresh,
            onCopy = onCopy,
            onBookmarkImage = onBookmarkImage,
            onUpvote = onUpvote,
            onDownvote = onDownvote,
            onUserClick = onUserClick,
            onBookmark = onBookmark,
            highlightedReplyId = highlightedReplyId,
            related = related,
            onOpenRelated = onOpenRelated,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThreadList(
    state: State,
    metadata: TopicMetadata,
    lazyListState: LazyListState,
    onReplyClicked: (String) -> Unit,
    onComposeReply: (Comment) -> Unit,
    onTogglePoOnly: () -> Unit,
    onToggleReverse: () -> Unit,
    onJumpPage: () -> Unit,
    onRefClick: (Long) -> Unit,
    onImageClick: (Image) -> Unit,
    onRefresh: () -> Unit,
    onCopy: (String) -> Unit,
    onBookmark: (Comment) -> Unit,
    onBookmarkImage: (Image) -> Unit,
    onUpvote: () -> Unit,
    onDownvote: () -> Unit = {},
    onUserClick: (String) -> Unit,
    highlightedReplyId: String?,
    related: LazyPagingItems<RelatedContent>,
    onOpenRelated: (RelatedContent) -> Unit,
) {
    val windowInfo = LocalThreadWindowInfo.current
    val replies = state.replies.collectAsLazyPagingItems()

    LazyColumn(
        state = lazyListState,
        modifier = Modifier,
        contentPadding = PaddingValues(
            start = windowInfo.pageHorizontalPadding,
            top = 12.dp,
            end = windowInfo.pageHorizontalPadding,
            bottom = 80.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Hero Card (Metadata + Main Post Content)
        item {
            // Logic to determine if we should show content in Hero Card
            // We only show content if we are on Page 1.
            // If replies[0] is available and matches main post, we show it.
            // If replies[0] is loading (null) but we are on Page 1, we show placeholder.
            // If we are NOT on Page 1, we don't show content or placeholder in Hero Card.

            // 正序第 1 页才在 Hero 内嵌主楼；倒序/跳页后主楼只保留元数据卡
            val isPageOne = state.currentPage == 1 && !state.isReverseOrder
            val firstItem = if (replies.itemCount > 0) replies[0] else null

            val isMainPost = if (firstItem != null) {
                firstItem.floor == 1L || firstItem.id == metadata.id
            } else {
                isPageOne
            }

            val heroComment = if (isPageOne && isMainPost) firstItem else null
            val showPlaceholder = isPageOne && firstItem == null

            HeroTopicCard(
                metadata = metadata,
                comment = heroComment,
                showContentPlaceholder = showPlaceholder,
                refClick = onRefClick,
                onImageClick = onImageClick,
                onCopy = { heroComment?.content?.let(onCopy) },
                onBookmark = { heroComment?.let(onBookmark) },
                onBookmarkImage = onBookmarkImage,
                onUpvote = onUpvote,
                onDownvote = onDownvote,
                onUserClick = onUserClick
            )
        }

        // 2. Sticky Filter Bar
        stickyHeader {
            FilterBar(
                replyCount = metadata.commentCount.toString(),
                isPoOnly = state.isPoOnlyMode,
                isReverse = state.isReverseOrder,
                showJumpPage = metadata.capabilities.hasJumpPage || state.totalPages > 1,
                currentPage = state.currentPage,
                totalPages = state.totalPages,
                onTogglePoOnly = onTogglePoOnly,
                onToggleReverse = onToggleReverse,
                onJumpPage = onJumpPage,
            )
        }

        // 3. Replies List
        items(replies.itemCount) { index ->
            val reply = replies[index]

            // Check if this item was already rendered in the Hero Card
            // We skip index 0 if we are on Page 1 (because it's the main post)
            if (index == 0 && state.currentPage == 1 && !state.isReverseOrder) {
                 return@items
            }

            if (reply != null) {
                ThreadReply(
                    reply = reply,
                    poUserHash = metadata.author.id,
                    onReplyClicked = onReplyClicked,
                    onComposeReply = onComposeReply,
                    refClick = onRefClick,
                    onImageClick = onImageClick,
                    onCopy = { onCopy(reply.content) },
                    onBookmark = { onBookmark(reply) },
                    onBookmarkImage = onBookmarkImage,
                    onUserClick = onUserClick,
                    isHighlighted = highlightedReplyId == reply.id,
                    modifier = threadAnimateItem(),
                )
            } else {
                ShimmerContainer(modifier = threadAnimateItem()) { SkeletonReplyItem(it) }
            }
        }

        // Paging state footer
        item { PagingAppendState(replies, endLabel = stringResource(Res.string.s_18e3bb9915)) }
        if (related.itemCount > 0) {
            item(key = "related-content") {
                RelatedContentSection(items = related, onOpen = onOpenRelated)
            }
        }
    }
}

@Composable
private fun EmptyReplyContent(onRefresh: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 64.dp), // Keep enough space
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Dimens.padding_standard)
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(Res.string.no_replies),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(Res.string.be_first_reply),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SaniouButton(onClick = onRefresh, text = stringResource(Res.string.refresh))
        }
    }
}
