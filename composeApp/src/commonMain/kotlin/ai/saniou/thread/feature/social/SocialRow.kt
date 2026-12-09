package ai.saniou.thread.feature.social

import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeDot
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.feature.format.compactCountLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Test tag of the social timeline surface. */

@Composable
internal fun SocialList(
    state: SocialState,
    onEvent: (SocialEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        items(state.items, key = { "social:${it.sourceId}:${it.id}" }) { item ->
            SocialRow(item = item, state = state, onEvent = onEvent)
            ThreadDivider()
        }
        item(key = "social-footer") {
            SocialLoadMoreFooter(state, onEvent)
        }
    }
}

/**
 * One flat social row: avatar, author/handle/source, time, body excerpt, media
 * thumbnail and the interactions the post really supports. No card, no shadow.
 */
@Composable
internal fun SocialRow(
    item: SocialPost,
    state: SocialState,
    onEvent: (SocialEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val window = ThreadTheme.window
    val interaction = remember(item.id) { MutableInteractionSource() }
    var menuOpen by remember(item.id) { mutableStateOf(false) }
    var revealed by remember(item.id) { mutableStateOf(false) }
    val warning = item.contentWarning

    ThreadPopoverMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false },
        items = buildList {
            add(
                ThreadPopoverEntry.Item(
                    label = "打开动态",
                    onClick = {
                        menuOpen = false
                        onEvent(SocialEvent.OpenItem(item.id))
                    },
                    shortcut = "Enter",
                ),
            )
            if (item.canOpenOriginal) {
                add(
                    ThreadPopoverEntry.Item(
                        label = "打开原帖",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialEvent.OpenOriginal(item.id))
                        },
                    ),
                )
            }
            if (item.canonicalUrl != null) {
                add(ThreadPopoverEntry.Divider)
                add(
                    ThreadPopoverEntry.Item(
                        label = "复制链接",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialEvent.CopyLink(item.id))
                        },
                    ),
                )
                add(
                    ThreadPopoverEntry.Item(
                        label = "分享",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialEvent.ShareItem(item.id))
                        },
                    ),
                )
            }
        },
        anchor = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (window.isPhone) 72.dp else 76.dp)
                    .hoverable(interaction)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                        onClick = { onEvent(SocialEvent.OpenItem(item.id)) },
                    )
                    .padding(horizontal = spacing.s5, vertical = spacing.s3),
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadAvatar(
                    name = item.authorName,
                    size = ThreadAvatarSize.Sm,
                    source = ThreadSource.Social,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    ) {
                        Text(
                            text = item.authorName,
                            style = typography.label,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (item.verified) {
                            ThreadBadge(text = "认证", tone = ThreadBadgeTone.Accent)
                        }
                        Text(
                            text = listOfNotNull(item.authorHandle, item.sourceName)
                                .joinToString(" · "),
                            style = typography.micro,
                            color = colors.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = item.timeLabel,
                            style = typography.meta,
                            color = colors.inkMuted,
                            maxLines = 1,
                        )
                    }
                    if (warning != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                        ) {
                            ThreadBadge(text = "内容警告", tone = ThreadBadgeTone.Warn)
                            Text(
                                text = warning,
                                style = typography.meta,
                                color = colors.warn,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!revealed) {
                                ThreadButton(
                                    onClick = { revealed = true },
                                    text = "显示",
                                    variant = ThreadButtonVariant.Quiet,
                                    size = ThreadButtonSize.Compact,
                                )
                            }
                        }
                    }
                    if (warning == null || revealed) {
                        Text(
                            text = item.bodyText.ifBlank { "（无正文）" },
                            style = typography.uiBody,
                            color = colors.inkSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (item.media.isNotEmpty() && (warning == null || revealed)) {
                        Text(
                            text = "媒体 ${item.media.size} 项",
                            style = typography.micro,
                            color = colors.inkMuted,
                            maxLines = 1,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
                    ) {
                        item.actions.forEach { action ->
                            SocialInteractionControl(
                                item = item,
                                interaction = action,
                                pending = state.isPending(item.id, action),
                                onToggle = {
                                    onEvent(SocialEvent.ToggleInteraction(item.id, action))
                                },
                            )
                        }
                        if (item.replyCount > 0) {
                            Text(
                                text = "回复 ${compactCountLabel(item.replyCount)}",
                                style = typography.micro,
                                color = colors.inkMuted,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        ThreadIconButton(
                            contentDescription = "动态操作",
                            onClick = { menuOpen = true },
                            size = ThreadIconButtonSize.Compact,
                        ) { Text("⋯", style = typography.label) }
                    }
                }
                if (item.thumbnailUrl != null && (warning == null || revealed)) {
                    ThreadImage(
                        url = item.thumbnailUrl,
                        contentDescription = "动态图片",
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(ThreadTheme.radii.sm)),
                    )
                }
            }
        },
    )
}

@Composable
private fun SocialInteractionControl(
    item: SocialPost,
    interaction: SocialInteraction,
    pending: Boolean,
    onToggle: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val active = item.active(interaction)
    val count = item.count(interaction)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ThreadIconButton(
            contentDescription = interactionContentDescription(interaction, active, count),
            onClick = onToggle,
            size = ThreadIconButtonSize.Compact,
            selected = active,
            loading = pending,
        ) { Text(interactionGlyph(interaction, active), style = typography.label) }
        if (count > 0) {
            Text(
                text = compactCountLabel(count),
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
    }
}

internal fun interactionLabel(interaction: SocialInteraction): String = when (interaction) {
    SocialInteraction.LIKE -> "赞"
    SocialInteraction.REPOST -> "转发"
    SocialInteraction.BOOKMARK -> "收藏"
    SocialInteraction.REPLY -> "回复"
    SocialInteraction.SHARE -> "分享"
}

internal fun interactionGlyph(interaction: SocialInteraction, active: Boolean): String =
    when (interaction) {
        SocialInteraction.LIKE -> if (active) "♥" else "♡"
        SocialInteraction.REPOST -> "⇄"
        SocialInteraction.BOOKMARK -> if (active) "★" else "☆"
        SocialInteraction.REPLY -> "↩"
        SocialInteraction.SHARE -> "↗"
    }

private fun interactionContentDescription(
    interaction: SocialInteraction,
    active: Boolean,
    count: Long,
): String {
    val label = interactionLabel(interaction)
    val prefix = if (active) "取消" else ""
    return if (count > 0) "$prefix$label，$count 次" else "$prefix$label"
}

@Composable
private fun SocialLoadMoreFooter(
    state: SocialState,
    onEvent: (SocialEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when {
            state.loadMoreError != null -> {
                Text(
                    text = state.loadMoreError,
                    style = typography.meta,
                    color = colors.danger,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(spacing.s3))
                ThreadButton(
                    onClick = { onEvent(SocialEvent.LoadMore) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }

            state.phase == SocialLoadPhase.LoadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载中…", style = typography.meta, color = colors.inkMuted)
            }

            state.hasMore -> ThreadButton(
                onClick = { onEvent(SocialEvent.LoadMore) },
                text = "加载更早",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )

            else -> Text("没有更早的动态了", style = typography.meta, color = colors.inkMuted)
        }
    }
}

