package ai.saniou.forum.ui.components

import ai.saniou.coreui.state.StateLayout
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.widgets.AdaptiveModal
import ai.saniou.coreui.widgets.BlankLinePolicy
import ai.saniou.coreui.widgets.SaniouTextButton
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.thread.domain.model.forum.Comment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.label_anonymous
import thread.feature_forum.generated.resources.load_more
import thread.feature_forum.generated.resources.no_replies
import thread.feature_forum.generated.resources.reply
import thread.feature_forum.generated.resources.reply_count
import thread.feature_forum.generated.resources.s_18e3bb9915
import thread.feature_forum.generated.resources.sub_comments_title

/**
 * 楼中楼详情：从草稿态 redesign 为完整侧栏/弹层体验。
 * - 标题区 + 关闭
 * - 紧凑回复卡（作者 / 时间 / 内容 / 回复动作）
 * - 分页加载更多
 */
@Composable
fun SubCommentsSheet(
    wrapper: UiStateWrapper<List<Comment>>,
    hasMore: Boolean = false,
    isLoadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onComposeReply: ((Comment) -> Unit)? = null,
    onUserClick: ((String) -> Unit)? = null,
    totalCountHint: Int? = null,
) {
    val countLabel = when {
        wrapper is UiStateWrapper.Success && wrapper.value.isNotEmpty() -> wrapper.value.size
        totalCountHint != null && totalCountHint > 0 -> totalCountHint
        else -> null
    }

    AdaptiveModal(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 420.dp, max = 760.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Dimens.padding_standard, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Forum,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp).size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.sub_comments_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (countLabel != null) {
                        Text(
                            text = stringResource(Res.string.reply_count, countLabel.toString()),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            StateLayout(
                state = wrapper,
                onRetry = onRetry,
                modifier = Modifier.weight(1f)
            ) { comments ->
                if (comments.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(Res.string.no_replies),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            horizontal = Dimens.padding_standard,
                            vertical = Dimens.padding_medium,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(comments, key = { it.id }) { comment ->
                            SubCommentDetailCard(
                                comment = comment,
                                onComposeReply = onComposeReply,
                                onUserClick = onUserClick,
                                modifier = threadAnimateItem(),
                            )
                        }
                        if (hasMore || isLoadingMore) {
                            item(key = "sub-load-more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = Dimens.padding_medium),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isLoadingMore) {
                                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    } else {
                                        SaniouTextButton(
                                            onClick = onLoadMore,
                                            text = stringResource(Res.string.load_more),
                                        )
                                    }
                                }
                            }
                        } else {
                            item(key = "sub-end") {
                                Text(
                                    text = stringResource(Res.string.s_18e3bb9915),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubCommentDetailCard(
    comment: Comment,
    onComposeReply: ((Comment) -> Unit)?,
    onUserClick: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val anonymous = stringResource(Res.string.label_anonymous)
    val name = comment.author.name.takeIf { it.isNotBlank() && it != anonymous }
        ?: comment.author.id.ifBlank { anonymous }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Avatar placeholder (initial)
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = name.take(1).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .then(
                                    if (onUserClick != null) {
                                        Modifier
                                    } else {
                                        Modifier
                                    }
                                ),
                        )
                        if (comment.isPo) {
                            PoTag(isPo = true)
                        }
                    }
                    Text(
                        text = comment.createdAt.toRelativeTimeString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onComposeReply != null) {
                    IconButton(
                        onClick = { onComposeReply(comment) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Reply,
                            contentDescription = stringResource(Res.string.reply),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            ForumRichText(
                text = comment.content,
                style = MaterialTheme.typography.bodyMedium,
                blankLinePolicy = BlankLinePolicy.COLLAPSE,
            )

            if (comment.images.isNotEmpty()) {
                ForumImageGrid(
                    images = comment.images,
                    onImageClick = { /* preview only in sheet */ },
                )
            }
        }
    }
}
