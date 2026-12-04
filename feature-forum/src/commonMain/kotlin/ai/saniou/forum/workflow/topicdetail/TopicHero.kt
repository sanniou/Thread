package ai.saniou.forum.workflow.topicdetail

import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadSkeleton
import ai.saniou.coreui.atoms.ThreadSkeletonShape
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import ai.saniou.coreui.foundation.spacing
import ai.saniou.forum.ui.components.CollapsibleThreadBody
import ai.saniou.forum.ui.components.DislikeButton
import ai.saniou.forum.ui.components.LikeButton
import ai.saniou.forum.ui.components.ThreadAuthor
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.TopicMetadata
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.bookmark
import thread.feature_forum.generated.resources.bookmark_thread
import thread.feature_forum.generated.resources.copy_content
import thread.feature_forum.generated.resources.empty_title
import thread.feature_forum.generated.resources.open_original_link
import thread.feature_forum.generated.resources.report_action
import thread.feature_forum.generated.resources.share
import thread.feature_forum.generated.resources.s_b239bbd1d5

/**
 * Main-post card: metadata, author, body, vote/reply/bookmark actions.
 *
 * Keeps the hero independent from the reply pager: the caller keeps this card
 * mounted while replies load, fail or refresh.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TopicHero(
    metadata: TopicMetadata,
    comment: Comment?,
    showContentPlaceholder: Boolean,
    refClick: (Long) -> Unit,
    onImageClick: (Image) -> Unit,
    onCopy: () -> Unit,
    onBookmark: () -> Unit,
    onBookmarkImage: (Image) -> Unit,
    onUpvote: () -> Unit,
    onDownvote: () -> Unit,
    onUserClick: (String) -> Unit,
    onReport: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val uriHandler = LocalUriHandler.current
    var showMenu by remember { mutableStateOf(false) }
    val emptyTitle = stringResource(Res.string.empty_title)

    ThreadCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
    ) {
        Column(modifier = Modifier.padding(bottom = spacing.md)) {
            metadata.title
                ?.takeIf { it.isNotBlank() && it != emptyTitle }
                ?.let { title ->
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .padding(
                                start = spacing.lg,
                                end = spacing.lg,
                                top = spacing.lg,
                                bottom = spacing.sm,
                            )
                            .semantics { heading() },
                    )
                }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadAuthor(
                    author = metadata.author,
                    threadTime = metadata.createdAt.toRelativeTimeString(),
                    isPo = true,
                    onClick = onUserClick,
                    badges = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (metadata.sourceName.isNotBlank()) {
                                ThreadTag(
                                    text = metadata.sourceName,
                                    tone = ThreadTone.Neutral,
                                )
                            }
                            metadata.tags.forEach { tag ->
                                ThreadTag(
                                    text = tag.name,
                                    tone = ThreadTone.Brand,
                                )
                            }
                            ThreadTag(
                                text = stringResource(Res.string.s_b239bbd1d5),
                                tone = ThreadTone.Brand,
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.size(spacing.md))

            if (comment != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(onClick = {}, onLongClick = { showMenu = true })
                        .padding(horizontal = spacing.md),
                ) {
                    CollapsibleThreadBody(
                        content = comment.content,
                        images = comment.images,
                        onReferenceClick = refClick,
                        onImageClick = onImageClick,
                        onImageLongClick = onBookmarkImage,
                    )
                }
            } else if (showContentPlaceholder) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.md),
                ) {
                    ThreadSkeleton(
                        shape = ThreadSkeletonShape.Block,
                        modifier = Modifier.fillMaxWidth(),
                        height = MaterialTheme.spacing.huge * 2,
                    )
                }
            }

            val poll = metadata.poll
            if (metadata.capabilities.hasPoll && poll != null) {
                Spacer(modifier = Modifier.size(spacing.md))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.md),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = poll.title ?: "投票",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = buildString {
                                append("${poll.totalVotes} 票")
                                if (poll.isMultiSelect) append(" · 多选")
                                if (poll.isExpired) append(" · 已结束")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    // 只读结果：旧版界面没有投票控件，这里只展示来源给出的票数。
                    poll.options.forEach { option ->
                        Text(
                            text = "${option.text} · ${option.votes} 票 · ${option.percent.toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.size(spacing.md))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    if (metadata.capabilities.hasUpvote) {
                        LikeButton(
                            isLiked = false,
                            count = metadata.agreeCount,
                            onClick = onUpvote,
                        )
                    }
                    if (metadata.capabilities.hasDownvote) {
                        DislikeButton(
                            count = metadata.disagreeCount,
                            onClick = onDownvote,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xxs),
                ) {
                    ThreadIconButton(
                        icon = if (metadata.isCollected == true) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = stringResource(Res.string.bookmark),
                        onClick = onBookmark,
                        variant = ThreadIconButtonVariant.Ghost,
                    )
                    ThreadIconButton(
                        icon = Icons.Outlined.Share,
                        contentDescription = stringResource(Res.string.share),
                        onClick = { showMenu = true },
                        variant = ThreadIconButtonVariant.Ghost,
                    )
                }
            }
        }

        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.copy_content)) },
                leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                onClick = {
                    onCopy()
                    showMenu = false
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.bookmark_thread)) },
                leadingIcon = { Icon(Icons.Filled.BookmarkBorder, contentDescription = null) },
                onClick = {
                    onBookmark()
                    showMenu = false
                },
            )
            if (metadata.sourceUrl.isNotBlank()) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.open_original_link)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                    onClick = {
                        uriHandler.openUri(metadata.sourceUrl)
                        showMenu = false
                    },
                )
            }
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
}

/** Hero-shaped skeleton used while topic metadata is loading. */
@Composable
fun TopicHeroSkeleton(modifier: Modifier = Modifier) {
    val spacing = MaterialTheme.spacing
    ThreadCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(spacing.lg),
    ) {
        ThreadSkeleton(
            shape = ThreadSkeletonShape.Line,
            modifier = Modifier.fillMaxWidth(0.65f),
            height = spacing.lg,
        )
        Spacer(modifier = Modifier.size(spacing.sm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ThreadSkeleton(shape = ThreadSkeletonShape.Circle, height = spacing.xxl)
            Spacer(modifier = Modifier.size(spacing.sm))
            Column {
                ThreadSkeleton(
                    shape = ThreadSkeletonShape.Line,
                    width = spacing.huge * 5,
                )
                Spacer(modifier = Modifier.size(spacing.xs))
                ThreadSkeleton(
                    shape = ThreadSkeletonShape.Line,
                    width = spacing.huge * 3,
                    height = spacing.md,
                )
            }
        }
        Spacer(modifier = Modifier.size(spacing.lg))
        ThreadSkeleton(shape = ThreadSkeletonShape.Line, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.size(spacing.sm))
        ThreadSkeleton(shape = ThreadSkeletonShape.Line, modifier = Modifier.fillMaxWidth(0.8f))
        Spacer(modifier = Modifier.size(spacing.sm))
        ThreadSkeleton(shape = ThreadSkeletonShape.Line, modifier = Modifier.fillMaxWidth(0.55f))
        Spacer(modifier = Modifier.size(spacing.lg))
        ThreadSkeleton(
            shape = ThreadSkeletonShape.Block,
            modifier = Modifier.fillMaxWidth(),
            height = spacing.huge * 4,
        )
    }
}
