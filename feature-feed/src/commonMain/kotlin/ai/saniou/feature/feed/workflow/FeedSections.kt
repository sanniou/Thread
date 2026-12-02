package ai.saniou.feature.feed.workflow

import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonSize
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadDivider
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadTextStyles
import ai.saniou.coreui.widgets.AppDrawerItem
import ai.saniou.coreui.widgets.ModernEmptyState
import ai.saniou.coreui.widgets.NetworkImage
import ai.saniou.coreui.widgets.RichText
import ai.saniou.coreui.widgets.SidebarHeader
import ai.saniou.feature.feed.ui.components.FeedRichText
import ai.saniou.thread.domain.model.feed.SocialItem
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.stringResource
import thread.feature_feed.generated.resources.Res
import thread.feature_feed.generated.resources.feed_interact_bookmark
import thread.feature_feed.generated.resources.feed_interact_like
import thread.feature_feed.generated.resources.feed_interact_reply
import thread.feature_feed.generated.resources.feed_interact_repost
import thread.feature_feed.generated.resources.feed_interact_share
import thread.feature_feed.generated.resources.s_16dbcf21a4
import thread.feature_feed.generated.resources.s_246b5aebf6
import thread.feature_feed.generated.resources.s_3e14c19001
import thread.feature_feed.generated.resources.s_53a0111222
import thread.feature_feed.generated.resources.s_5b60fee8a5
import thread.feature_feed.generated.resources.s_65ee1f4b65
import thread.feature_feed.generated.resources.s_6aecb04c5c
import thread.feature_feed.generated.resources.s_6fd70bcc6e
import thread.feature_feed.generated.resources.s_82fe3557c1
import thread.feature_feed.generated.resources.s_8d5c61c2aa
import thread.feature_feed.generated.resources.s_b372dd3411
import thread.feature_feed.generated.resources.s_d1be8ec160
import thread.feature_feed.generated.resources.s_db3bdb19bb
import thread.feature_feed.generated.resources.s_f675ecc2a1
import thread.feature_feed.generated.resources.s_ffa27be6da

// Source selection drawer: forum sources, social sources and the reader toggle.
@Composable
internal fun FeedFilterDrawer(
    state: FeedUiState,
    onEvent: (FeedContract.Event) -> Unit,
) {
    val selectionCount = state.selectedSourceIds.size +
        (if (state.includeReader) 1 else 0) +
        (if (state.includeSocial) state.selectedSocialSourceIds.size else 0)
    Column(modifier = Modifier.fillMaxSize()) {
        SidebarHeader(
            icon = Icons.Default.DynamicFeed,
            title = stringResource(Res.string.s_16dbcf21a4),
            subtitle = stringResource(Res.string.s_ffa27be6da, selectionCount),
        )

        AppDrawerItem(
            label = stringResource(Res.string.s_53a0111222),
            icon = Icons.Default.Checklist,
            selected = state.sources.isNotEmpty() && state.selectedSourceIds.size == state.sources.size,
            onClick = { onEvent(FeedContract.Event.SelectAllSources) },
        )

        if (state.socialSources.isNotEmpty()) {
            ThreadDividerSpacer()
            AppDrawerItem(
                label = stringResource(Res.string.s_5b60fee8a5),
                icon = Icons.Default.Public,
                selected = state.includeSocial,
                onClick = { onEvent(FeedContract.Event.ToggleSocial) },
                trailingContent = {
                    Checkbox(checked = state.includeSocial, onCheckedChange = null)
                },
            )
            state.socialSources.forEach { source ->
                val selected = source.id in state.selectedSocialSourceIds
                AppDrawerItem(
                    label = "${source.name} · ${source.host}",
                    icon = Icons.Default.Public,
                    selected = selected,
                    onClick = { onEvent(FeedContract.Event.ToggleSocialSource(source.id)) },
                    trailingContent = {
                        Checkbox(checked = selected, onCheckedChange = null)
                    },
                )
            }
        }
        AppDrawerItem(
            label = stringResource(Res.string.s_65ee1f4b65),
            icon = Icons.Default.ClearAll,
            selected = state.selectedSourceIds.isEmpty(),
            onClick = { onEvent(FeedContract.Event.ClearForumSources) },
        )
        ThreadDividerSpacer()

        state.sources.forEach { source ->
            val selected = source.id in state.selectedSourceIds
            AppDrawerItem(
                label = source.name,
                icon = Icons.Default.Forum,
                selected = selected,
                onClick = { onEvent(FeedContract.Event.ToggleSource(source.id)) },
                trailingContent = {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = null,
                    )
                },
            )
        }
        AppDrawerItem(
            label = stringResource(Res.string.s_246b5aebf6),
            icon = Icons.Default.RssFeed,
            selected = state.includeReader,
            onClick = { onEvent(FeedContract.Event.ToggleReader) },
            trailingContent = {
                Checkbox(
                    checked = state.includeReader,
                    onCheckedChange = null,
                )
            },
        )

        Spacer(Modifier.weight(1f))
        ThreadDividerSpacer()
    }
}

@Composable
private fun ThreadDividerSpacer() {
    ThreadDivider(
        modifier = Modifier.padding(vertical = MaterialTheme.spacing.sm),
    )
}

@Composable
internal fun TimelinePostCard(
    topic: Topic,
    onClick: (Topic) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val textStyles = MaterialTheme.threadTextStyles
    ThreadCard(
        modifier = modifier.fillMaxWidth(),
        onClick = { onClick(topic) },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            ThreadTag(text = topic.sourceName)
            Text(
                text = topic.channelName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = topic.createdAt.toRelativeTimeString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        topic.title?.takeIf { it.isNotBlank() }?.let { title ->
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = title,
                style = textStyles.cardTitle,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(spacing.sm))
        FeedRichText(
            text = topic.summary?.takeIf { it.isNotBlank() } ?: topic.content,
            sourceId = topic.sourceId,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(Res.string.s_82fe3557c1, topic.author.name, topic.commentCount),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun TimelineSocialCard(
    item: SocialItem,
    onOpen: () -> Unit,
    onInteract: (SocialInteraction, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val post = item.post
    ThreadCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onOpen,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            post.author.avatarUrl?.let { avatar ->
                NetworkImage(
                    imageUrl = avatar,
                    contentDescription = post.author.displayName,
                    modifier = Modifier.size(spacing.huge).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.width(spacing.sm))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = post.author.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = listOfNotNull(post.author.handle, item.sourceName).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = kotlin.time.Instant.fromEpochMilliseconds(post.createdAtEpochMillis).toRelativeTimeString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        post.contentWarning?.let { warning ->
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = warning,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        Spacer(Modifier.height(spacing.sm))
        RichText(text = post.body, maxLines = 8, overflow = TextOverflow.Ellipsis)
        post.media.firstOrNull()?.let { media ->
            Spacer(Modifier.height(spacing.md))
            NetworkImage(
                imageUrl = media.previewUrl ?: media.url,
                contentDescription = media.altText,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    .clip(MaterialTheme.shapes.extraLarge),
                contentScale = ContentScale.Crop,
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SocialInteractionButton(post, SocialInteraction.REPLY, Icons.Outlined.ChatBubbleOutline, onInteract)
            SocialInteractionButton(post, SocialInteraction.REPOST, Icons.Outlined.Repeat, onInteract)
            SocialInteractionButton(post, SocialInteraction.LIKE, Icons.Outlined.FavoriteBorder, onInteract)
            SocialInteractionButton(post, SocialInteraction.BOOKMARK, Icons.Outlined.BookmarkBorder, onInteract)
        }
    }
}

@Composable
private fun SocialInteractionButton(
    post: SocialPost,
    interaction: SocialInteraction,
    icon: ImageVector,
    onInteract: (SocialInteraction, Boolean) -> Unit,
) {
    if (interaction !in post.permittedInteractions) return
    val active = interaction in post.activeInteractions
    val spacing = MaterialTheme.spacing
    val label = interactionLabel(interaction)
    ThreadButton(
        onClick = { onInteract(interaction, !active) },
        variant = ThreadButtonVariant.Ghost,
        size = ThreadButtonSize.Sm,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        post.interactionCounts[interaction]?.takeIf { it > 0 }?.let { count ->
            Spacer(Modifier.width(spacing.xs))
            Text(text = count.toString())
        }
    }
}

@Composable
private fun interactionLabel(interaction: SocialInteraction): String = when (interaction) {
    SocialInteraction.REPLY -> stringResource(Res.string.feed_interact_reply)
    SocialInteraction.REPOST -> stringResource(Res.string.feed_interact_repost)
    SocialInteraction.LIKE -> stringResource(Res.string.feed_interact_like)
    SocialInteraction.BOOKMARK -> stringResource(Res.string.feed_interact_bookmark)
    SocialInteraction.SHARE -> stringResource(Res.string.feed_interact_share)
}

@Composable
internal fun FeedEmptyState(
    hasSelection: Boolean,
    hasAnySource: Boolean,
    onRefresh: () -> Unit,
    onOpenFilters: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    ModernEmptyState(
        icon = Icons.Default.DynamicFeed,
        title = when {
            !hasAnySource -> stringResource(Res.string.s_b372dd3411)
            hasSelection -> stringResource(Res.string.s_6aecb04c5c)
            else -> stringResource(Res.string.s_db3bdb19bb)
        },
        description = when {
            !hasAnySource -> stringResource(Res.string.s_8d5c61c2aa)
            hasSelection -> stringResource(Res.string.s_6fd70bcc6e)
            else -> stringResource(Res.string.s_d1be8ec160)
        },
        modifier = modifier,
        action = when {
            hasSelection -> {
                {
                    ThreadButton(
                        onClick = onRefresh,
                        text = stringResource(Res.string.s_f675ecc2a1),
                    )
                }
            }

            onOpenFilters != null -> {
                {
                    ThreadButton(
                        onClick = onOpenFilters,
                        text = stringResource(Res.string.s_3e14c19001),
                    )
                }
            }

            else -> null
        },
    )
}
