package ai.saniou.forum.workflow.topicdetail

import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.coreui.atoms.ThreadBadge
import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadSkeleton
import ai.saniou.coreui.atoms.ThreadSkeletonShape
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.patterns.ThreadInlineError
import ai.saniou.coreui.patterns.ThreadStateLoading
import ai.saniou.coreui.state.PagingAppendState
import ai.saniou.coreui.state.localizedMessage
import ai.saniou.coreui.state.toAppError
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.coreui.widgets.RelatedContentSection
import ai.saniou.forum.ui.components.CollapsibleThreadBody
import ai.saniou.forum.ui.components.SubCommentPreview
import ai.saniou.forum.ui.components.ThreadAuthor
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.State
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.TopicMetadata
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.be_first_reply
import thread.feature_forum.generated.resources.bookmark
import thread.feature_forum.generated.resources.bookmark_reply
import thread.feature_forum.generated.resources.copy_content
import thread.feature_forum.generated.resources.empty_title
import thread.feature_forum.generated.resources.flag_admin
import thread.feature_forum.generated.resources.no_replies
import thread.feature_forum.generated.resources.refresh
import thread.feature_forum.generated.resources.report_action
import thread.feature_forum.generated.resources.reply
import thread.feature_forum.generated.resources.s_18e3bb9915

/**
 * Reply pager + sticky filter bar under the hero.
 *
 * The hero item is always emitted before the paged replies, so a reply refresh
 * failure can only replace the reply section with [ThreadInlineError]; it never
 * removes the main post.
 */
@OptIn(FlowPreview::class)
@Composable
fun TopicReplyList(
    state: State,
    metadata: TopicMetadata,
    lazyListState: LazyListState,
    onRefresh: () -> Unit,
    onReplyClicked: (String) -> Unit,
    onComposeReply: (Comment) -> Unit,
    onTogglePoOnly: () -> Unit,
    onToggleReverse: () -> Unit,
    onJumpPage: () -> Unit,
    onReport: ((Comment) -> Unit)? = null,
    onRefClick: (Long) -> Unit,
    onImageClick: (Int, List<Image>) -> Unit,
    onUpdateLastReadId: (String) -> Unit,
    onCopy: (String) -> Unit,
    onBookmark: (Comment) -> Unit,
    onBookmarkImage: (Image) -> Unit,
    onUpvote: () -> Unit,
    onDownvote: () -> Unit,
    onUserClick: (String) -> Unit,
    highlightedReplyId: String?,
    related: LazyPagingItems<RelatedContent>,
    onOpenRelated: (RelatedContent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val windowInfo = LocalThreadWindowInfo.current
    val replies = state.replies.collectAsLazyPagingItems()
    val allImages by remember(replies.itemSnapshotList) {
        derivedStateOf {
            replies.itemSnapshotList.items.flatMap(Comment::images)
        }
    }

    // Auto-scroll to the last read position once the page has data.
    var hasScrolledToLastRead by remember { mutableStateOf(false) }
    LaunchedEffect(replies.itemCount, state.lastReadCommentId) {
        if (!hasScrolledToLastRead && !state.lastReadCommentId.isNullOrBlank()) {
            val lastReadItemIndex =
                replies.itemSnapshotList.indexOfFirst { it?.id == state.lastReadCommentId }
            if (lastReadItemIndex != -1) {
                lazyListState.scrollToItem(lastReadItemIndex)
                hasScrolledToLastRead = true
            }
        }
    }

    // Persist the first visible reply as the reading anchor (debounced).
    LaunchedEffect(lazyListState, replies.itemCount) {
        snapshotFlow { lazyListState.firstVisibleItemIndex }
            .debounce(500L)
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

    LazyColumn(
        state = lazyListState,
        modifier = modifier,
        contentPadding = PaddingValues(
            start = windowInfo.pageHorizontalPadding,
            top = spacing.md,
            end = windowInfo.pageHorizontalPadding,
            bottom = spacing.huge * 2,
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.listGap),
    ) {
        item(key = "topic-hero") {
            // Page one in ascending order embeds the main post in the hero; after a
            // page jump or in reverse order the hero keeps metadata only.
            val isPageOne = state.currentPage == 1 && !state.isReverseOrder
            val firstItem = if (replies.itemCount > 0) replies[0] else null
            val isMainPost = if (firstItem != null) {
                firstItem.floor == 1L || firstItem.id == metadata.id
            } else {
                isPageOne
            }
            val heroComment = if (isPageOne && isMainPost) firstItem else null
            val showPlaceholder = isPageOne && firstItem == null

            TopicHero(
                metadata = metadata,
                comment = heroComment,
                showContentPlaceholder = showPlaceholder,
                refClick = onRefClick,
                onImageClick = { image ->
                    val initialIndex = allImages.indexOfFirst { it == image }.coerceAtLeast(0)
                    onImageClick(initialIndex, allImages)
                },
                onCopy = { heroComment?.content?.let(onCopy) },
                onBookmark = { heroComment?.let(onBookmark) },
                onBookmarkImage = onBookmarkImage,
                onUpvote = onUpvote,
                onDownvote = onDownvote,
                onUserClick = onUserClick,
                onReport = heroComment?.let { comment ->
                    onReport?.let { report -> { report(comment) } }
                },
            )
        }

        stickyHeader(key = "topic-filter-bar") {
            TopicFilterBar(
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

        val replyRefresh = replies.loadState.refresh
        if (replyRefresh is LoadState.Loading && replies.itemCount == 0) {
            item(key = "replies-loading") {
                ThreadStateLoading(modifier = Modifier.padding(horizontal = spacing.xs))
            }
        }
        if (replyRefresh is LoadState.Error) {
            item(key = "replies-error") {
                ThreadInlineError(
                    message = replyRefresh.error.toAppError().localizedMessage(),
                    onRetry = { replies.retry() },
                )
            }
        }
        if (replies.itemCount == 0 && replyRefresh is LoadState.NotLoading) {
            item(key = "replies-empty") {
                TopicEmptyReplies(onRefresh = { replies.refresh() })
            }
        }

        items(
            count = replies.itemCount,
            key = { index -> replies.peek(index)?.id ?: "reply-placeholder-$index" },
        ) { index ->
            val reply = replies[index]

            // Skip the main post that the hero already renders.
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
                    onImageClick = { image ->
                        val initialIndex = allImages.indexOfFirst { it == image }.coerceAtLeast(0)
                        onImageClick(initialIndex, allImages)
                    },
                    onCopy = { onCopy(reply.content) },
                    onBookmark = { onBookmark(reply) },
                    onBookmarkImage = onBookmarkImage,
                    onUserClick = onUserClick,
                    onReport = onReport?.let { report -> { report(reply) } },
                    isHighlighted = highlightedReplyId == reply.id,
                    modifier = threadAnimateItem(),
                )
            } else {
                TopicReplySkeleton(modifier = threadAnimateItem())
            }
        }

        item(key = "replies-append-state") {
            PagingAppendState(replies, endLabel = stringResource(Res.string.s_18e3bb9915))
        }
        if (related.itemCount > 0) {
            item(key = "related-content") {
                RelatedContentSection(items = related, onOpen = onOpenRelated)
            }
        }
    }
}

/** One reply card; click opens the sub-comment sheet, long press opens actions. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThreadReply(
    reply: Comment,
    poUserHash: String,
    onReplyClicked: (String) -> Unit,
    refClick: (Long) -> Unit,
    onImageClick: (Image) -> Unit,
    onCopy: () -> Unit,
    onBookmark: () -> Unit,
    onBookmarkImage: (Image) -> Unit,
    onUserClick: (String) -> Unit,
    onComposeReply: ((Comment) -> Unit)? = null,
    onReport: (() -> Unit)? = null,
    isHighlighted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val composeReply = onComposeReply ?: { onReplyClicked(it.id) }
    val isPo = remember(reply.author.id, poUserHash) { reply.author.id == poUserHash }
    val emptyTitle = stringResource(Res.string.empty_title)
    var showMenu by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    ThreadCard(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                role = Role.Button,
                onClick = { onReplyClicked(reply.id) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    showMenu = true
                },
            ),
        selected = isHighlighted,
        contentPadding = PaddingValues(
            horizontal = spacing.md,
            vertical = spacing.md,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThreadAuthor(
                author = reply.author,
                threadTime = reply.createdAt.toRelativeTimeString(),
                isPo = isPo,
                onClick = onUserClick,
                badges = {
                    if (reply.isAdmin) {
                        ThreadTag(
                            text = stringResource(Res.string.flag_admin),
                            tone = ThreadTone.Danger,
                        )
                    }
                },
                modifier = Modifier.weight(1f),
            )

            ThreadBadge(
                text = "#${reply.floor}",
                tone = ThreadTone.Brand,
            )
        }

        if (!reply.title.isNullOrBlank() && reply.title != emptyTitle) {
            Spacer(modifier = Modifier.size(spacing.xs))
            Text(
                text = reply.title!!,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.size(spacing.sm))

        CollapsibleThreadBody(
            content = reply.content,
            images = reply.images,
            onReferenceClick = refClick,
            onImageClick = onImageClick,
            onImageLongClick = onBookmarkImage,
        )

        if (reply.subCommentsPreview.isNotEmpty() || reply.subCommentCount > 0) {
            Spacer(modifier = Modifier.size(spacing.sm))
            SubCommentPreview(
                subComments = reply.subCommentsPreview,
                totalCount = reply.subCommentCount,
                onViewMoreClick = { onReplyClicked(reply.id) },
                onCommentClick = { onReplyClicked(reply.id) },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ThreadIconButton(
                icon = Icons.AutoMirrored.Filled.Reply,
                contentDescription = stringResource(Res.string.reply),
                onClick = { composeReply(reply) },
                variant = ThreadIconButtonVariant.Ghost,
            )
            ThreadIconButton(
                icon = Icons.Outlined.BookmarkBorder,
                contentDescription = stringResource(Res.string.bookmark),
                onClick = onBookmark,
                variant = ThreadIconButtonVariant.Ghost,
            )
        }
    }

    DropdownMenu(
        expanded = showMenu,
        onDismissRequest = { showMenu = false },
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.reply)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null) },
            onClick = {
                composeReply(reply)
                showMenu = false
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.copy_content)) },
            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
            onClick = {
                onCopy()
                showMenu = false
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.bookmark_reply)) },
            leadingIcon = { Icon(Icons.Outlined.BookmarkBorder, contentDescription = null) },
            onClick = {
                onBookmark()
                showMenu = false
            },
        )
        if (onReport != null) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.report_action)) },
                leadingIcon = { Icon(Icons.Default.Report, contentDescription = null) },
                onClick = {
                    onReport()
                    showMenu = false
                },
            )
        }
    }
}

@Composable
private fun TopicReplySkeleton(modifier: Modifier = Modifier) {
    val spacing = MaterialTheme.spacing
    ThreadCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ThreadSkeleton(shape = ThreadSkeletonShape.Circle, height = spacing.xxl)
            Spacer(modifier = Modifier.size(spacing.sm))
            Column {
                ThreadSkeleton(shape = ThreadSkeletonShape.Line, width = spacing.huge * 3)
                Spacer(modifier = Modifier.size(spacing.xs))
                ThreadSkeleton(
                    shape = ThreadSkeletonShape.Line,
                    width = spacing.huge * 2,
                    height = spacing.md,
                )
            }
        }
        Spacer(modifier = Modifier.size(spacing.md))
        ThreadSkeleton(shape = ThreadSkeletonShape.Line, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.size(spacing.xs))
        ThreadSkeleton(shape = ThreadSkeletonShape.Line, modifier = Modifier.fillMaxWidth(0.7f))
    }
}

/** Reply-surface empty state; the hero above stays visible. */
@Composable
fun TopicEmptyReplies(
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = spacing.huge * 2),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                modifier = Modifier.size(spacing.xxl),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(Res.string.no_replies),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(Res.string.be_first_reply),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ThreadButton(
                onClick = onRefresh,
                text = stringResource(Res.string.refresh),
                variant = ThreadButtonVariant.Secondary,
            )
        }
    }
}
