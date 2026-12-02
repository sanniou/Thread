package ai.saniou.forum.ui.components

import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.coreui.atoms.ThreadAvatar
import ai.saniou.coreui.atoms.ThreadAvatarSize
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadChipVariant
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import ai.saniou.coreui.foundation.ThreadBorderStrength
import ai.saniou.coreui.foundation.spacing
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.empty_title
import thread.feature_forum.generated.resources.label_anonymous
import thread.feature_forum.generated.resources.s_3363bd3488
import thread.feature_forum.generated.resources.s_b6543d7470

/**
 * Forum topic list card.
 *
 * Built from [ThreadCard] with a real onClick (no nested `clickable` on the
 * outer surface), and from [ThreadTag]/[ThreadChip] instead of hand-built pills.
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
    val spacing = MaterialTheme.spacing
    val anonymous = stringResource(Res.string.label_anonymous)
    ThreadCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(
            horizontal = spacing.lg,
            vertical = spacing.md,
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            MetricPill(
                icon = Icons.Outlined.ChatBubbleOutline,
                label = stringResource(Res.string.s_b6543d7470, topic.commentCount),
                onClick = onClick,
            )

            if (topic.images.isNotEmpty()) {
                MetricPill(
                    icon = Icons.Outlined.Image,
                    label = topic.images.size.toString(),
                )
            }

            topic.agreeCount?.takeIf { it > 0 }?.let { agrees ->
                MetricPill(
                    icon = Icons.Outlined.ThumbUp,
                    label = agrees.toString(),
                    tone = ThreadTone.Brand,
                )
            }

            Spacer(modifier = Modifier.weight(1f))
        }

        // Inline recent replies (when API/list provides partial comments)
        if (topic.comments.isNotEmpty()) {
            ThreadCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(
                    horizontal = spacing.md,
                    vertical = spacing.sm,
                ),
                borderStrength = ThreadBorderStrength.Subtle,
            ) {
                RecentReplies(topic.comments.take(2))
                if (topic.commentCount > 0) {
                    Text(
                        text = stringResource(Res.string.s_3363bd3488, topic.commentCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable(role = Role.Button, onClick = onClick)
                            .padding(vertical = spacing.xs),
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tone: ThreadTone = ThreadTone.Neutral,
    onClick: (() -> Unit)? = null,
) {
    val iconSlot: @Composable () -> Unit = {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(MaterialTheme.spacing.md),
        )
    }
    if (onClick != null) {
        ThreadChip(
            label = label,
            onClick = onClick,
            modifier = modifier,
            variant = ThreadChipVariant.Status,
            tone = tone,
            leadingIcon = iconSlot,
        )
    } else {
        ThreadTag(
            text = label,
            modifier = modifier,
            tone = tone,
            leadingIcon = iconSlot,
        )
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
    val spacing = MaterialTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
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
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            val authorLabel = topic.author.name.takeIf {
                it.isNotBlank() && it != anonymous
            } ?: topic.author.id

            ThreadAvatar(
                contentDescription = authorLabel,
                name = authorLabel,
                size = ThreadAvatarSize.Sm,
            )

            Text(
                text = authorLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clickable(enabled = onUserClick != null, role = Role.Button) {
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
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                topic.tags.forEach { tag ->
                    ThreadTag(
                        text = tag.name,
                        tone = ThreadTone.Brand,
                    )
                }
            }
        }
    }
}
