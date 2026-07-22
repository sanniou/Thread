package ai.saniou.forum.ui.components

import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.widgets.ThreadCard
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.empty_title
import thread.feature_forum.generated.resources.label_anonymous
import thread.feature_forum.generated.resources.s_3363bd3488
import thread.feature_forum.generated.resources.s_b6543d7470

/**
 * 吧内帖子流卡片 — redesign：
 * 安静边框、作者行、标题优先、内容折叠、底部指标 pill。
 */
@Composable
fun TopicCard(
    topic: Topic,
    onClick: () -> Unit,
    onImageClick: ((Image) -> Unit)? = null,
    onUserClick: ((String) -> Unit)? = null,
    showChannelBadge: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val anonymous = stringResource(Res.string.label_anonymous)
    ThreadCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 18.dp,
            vertical = 16.dp,
        ),
    ) {
        TopicMetaSection(
            topic = topic,
            onUserClick = onUserClick,
            showChannelBadge = showChannelBadge,
            anonymous = anonymous,
        )

        topic.title?.takeIf { it.isNotBlank() && it != stringResource(Res.string.empty_title) }?.let { title ->
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        CollapsibleThreadBody(
            content = topic.content,
            images = topic.images,
            collapsedLines = 4,
            onImageClick = { img -> onImageClick?.invoke(img) },
        )

        // Metrics row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricPill(
                icon = Icons.Outlined.ChatBubbleOutline,
                label = stringResource(Res.string.s_b6543d7470, topic.commentCount),
                container = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                content = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onClick,
            )

            if (topic.images.isNotEmpty()) {
                MetricPill(
                    icon = Icons.Outlined.Image,
                    label = topic.images.size.toString(),
                    container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    content = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }

            topic.agreeCount?.takeIf { it > 0 }?.let { agrees ->
                MetricPill(
                    icon = Icons.Outlined.ThumbUp,
                    label = agrees.toString(),
                    container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }

            Spacer(modifier = Modifier.weight(1f))
        }

        // Inline recent replies (when API/list provides partial comments)
        if (topic.comments.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RecentReplies(topic.comments.take(2))
                    if (topic.commentCount > 0) {
                        Text(
                            text = stringResource(Res.string.s_3363bd3488, topic.commentCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { onClick() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        color = container,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = content,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopicMetaSection(
    topic: Topic,
    onUserClick: ((String) -> Unit)?,
    showChannelBadge: Boolean,
    anonymous: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (showChannelBadge) {
            val channelText =
                if (topic.sourceName.isNotBlank()) "${topic.sourceName} · ${topic.channelName}" else topic.channelName
            if (channelText.isNotBlank()) {
                Text(
                    text = channelText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val authorLabel = topic.author.name.takeIf {
                it.isNotBlank() && it != anonymous
            } ?: topic.author.id

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                Text(
                    text = authorLabel.take(1).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            Text(
                text = authorLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clickable(enabled = onUserClick != null) {
                        onUserClick?.invoke(topic.author.id)
                    },
            )

            Text(
                text = topic.createdAt.toRelativeTimeString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (topic.tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Dimens.padding_tiny),
                verticalArrangement = Arrangement.spacedBy(Dimens.padding_tiny),
            ) {
                topic.tags.forEach { tag ->
                    Badge(
                        text = tag.name,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}
