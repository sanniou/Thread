package ai.saniou.thread.v2.social

import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSkeletonRow
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.v2.format.compactCountLabelV2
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
internal fun SocialListV2(
    state: SocialStateV2,
    onEvent: (SocialEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        items(state.items, key = { "social:${it.sourceId}:${it.id}" }) { item ->
            SocialRowV2(item = item, state = state, onEvent = onEvent)
            ThreadDivider()
        }
        item(key = "social-footer") {
            SocialLoadMoreFooterV2(state, onEvent)
        }
    }
}

/**
 * One flat social row: avatar, author/handle/source, time, body excerpt, media
 * thumbnail and the interactions the post really supports. No card, no shadow.
 */
@Composable
internal fun SocialRowV2(
    item: SocialPostV2,
    state: SocialStateV2,
    onEvent: (SocialEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window
    val interaction = remember(item.id) { MutableInteractionSource() }
    var menuOpen by remember(item.id) { mutableStateOf(false) }
    var revealed by remember(item.id) { mutableStateOf(false) }
    val warning = item.contentWarning

    ThreadPopoverMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false },
        items = buildList {
            add(
                ThreadPopoverEntryV2.Item(
                    label = "打开动态",
                    onClick = {
                        menuOpen = false
                        onEvent(SocialEventV2.OpenItem(item.id))
                    },
                    shortcut = "Enter",
                ),
            )
            if (item.canOpenOriginal) {
                add(
                    ThreadPopoverEntryV2.Item(
                        label = "打开原帖",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialEventV2.OpenOriginal(item.id))
                        },
                    ),
                )
            }
            if (item.canonicalUrl != null) {
                add(ThreadPopoverEntryV2.Divider)
                add(
                    ThreadPopoverEntryV2.Item(
                        label = "复制链接",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialEventV2.CopyLink(item.id))
                        },
                    ),
                )
                add(
                    ThreadPopoverEntryV2.Item(
                        label = "分享",
                        onClick = {
                            menuOpen = false
                            onEvent(SocialEventV2.ShareItem(item.id))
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
                        onClick = { onEvent(SocialEventV2.OpenItem(item.id)) },
                    )
                    .padding(horizontal = spacing.s5, vertical = spacing.s3),
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadAvatar(
                    name = item.authorName,
                    size = ThreadAvatarSizeV2.Sm,
                    source = ThreadSourceV2.Social,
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
                            SocialInteractionControlV2(
                                item = item,
                                interaction = action,
                                pending = state.isPending(item.id, action),
                                onToggle = {
                                    onEvent(SocialEventV2.ToggleInteraction(item.id, action))
                                },
                            )
                        }
                        if (item.replyCount > 0) {
                            Text(
                                text = "回复 ${compactCountLabelV2(item.replyCount)}",
                                style = typography.micro,
                                color = colors.inkMuted,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        ThreadIconButton(
                            contentDescription = "动态操作",
                            onClick = { menuOpen = true },
                            size = ThreadIconButtonSizeV2.Compact,
                        ) { Text("⋯", style = typography.label) }
                    }
                }
                if (item.thumbnailUrl != null && (warning == null || revealed)) {
                    ThreadImageV2(
                        url = item.thumbnailUrl,
                        contentDescription = "动态图片",
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(ThreadThemeV2.radii.sm)),
                    )
                }
            }
        },
    )
}

@Composable
private fun SocialInteractionControlV2(
    item: SocialPostV2,
    interaction: SocialInteraction,
    pending: Boolean,
    onToggle: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val active = item.active(interaction)
    val count = item.count(interaction)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ThreadIconButton(
            contentDescription = interactionContentDescriptionV2(interaction, active, count),
            onClick = onToggle,
            size = ThreadIconButtonSizeV2.Compact,
            selected = active,
            loading = pending,
        ) { Text(interactionGlyphV2(interaction, active), style = typography.label) }
        if (count > 0) {
            Text(
                text = compactCountLabelV2(count),
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
    }
}

internal fun interactionLabelV2(interaction: SocialInteraction): String = when (interaction) {
    SocialInteraction.LIKE -> "赞"
    SocialInteraction.REPOST -> "转发"
    SocialInteraction.BOOKMARK -> "收藏"
    SocialInteraction.REPLY -> "回复"
    SocialInteraction.SHARE -> "分享"
}

internal fun interactionGlyphV2(interaction: SocialInteraction, active: Boolean): String =
    when (interaction) {
        SocialInteraction.LIKE -> if (active) "♥" else "♡"
        SocialInteraction.REPOST -> "⇄"
        SocialInteraction.BOOKMARK -> if (active) "★" else "☆"
        SocialInteraction.REPLY -> "↩"
        SocialInteraction.SHARE -> "↗"
    }

private fun interactionContentDescriptionV2(
    interaction: SocialInteraction,
    active: Boolean,
    count: Long,
): String {
    val label = interactionLabelV2(interaction)
    val prefix = if (active) "取消" else ""
    return if (count > 0) "$prefix$label，$count 次" else "$prefix$label"
}

@Composable
private fun SocialLoadMoreFooterV2(
    state: SocialStateV2,
    onEvent: (SocialEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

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
                    onClick = { onEvent(SocialEventV2.LoadMore) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }

            state.phase == SocialLoadPhaseV2.LoadingMore -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载中…", style = typography.meta, color = colors.inkMuted)
            }

            state.hasMore -> ThreadButton(
                onClick = { onEvent(SocialEventV2.LoadMore) },
                text = "加载更早",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )

            else -> Text("没有更早的动态了", style = typography.meta, color = colors.inkMuted)
        }
    }
}

