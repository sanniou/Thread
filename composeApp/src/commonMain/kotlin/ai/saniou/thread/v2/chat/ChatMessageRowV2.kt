package ai.saniou.thread.v2.chat

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonEmphasisV2
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadSearchGlyphV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp


@Composable
internal fun ChatMessageRowV2(
    message: ChatMessageV2,
    replyTarget: ChatMessageV2?,
    onEvent: (ChatConversationEventV2) -> Unit,
    /** Thread detail renders context only; its actions live in the channel window. */
    interactive: Boolean = true,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    var menuOpen by remember(message.id) { mutableStateOf(false) }
    val background = if (message.own) colors.accentSoft else androidx.compose.ui.graphics.Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chat-message-${message.id}")
            .background(background)
            .padding(horizontal = spacing.s5, vertical = spacing.s2),
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        verticalAlignment = Alignment.Top,
    ) {
        ThreadAvatar(
            name = message.authorName.ifBlank { "?" },
            size = ThreadAvatarSizeV2.Sm,
            contentDescription = null,
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = if (message.own) {
                        "${message.authorName.ifBlank { "我" }}（我）"
                    } else {
                        message.authorName.ifBlank { "未知用户" }
                    },
                    style = typography.label,
                    color = if (message.own) colors.onAccentSoft else colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (message.timeLabel.isNotBlank()) {
                    Text(
                        text = message.timeLabel,
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                }
                if (message.pinned) {
                    ThreadBadge(text = "置顶", tone = ThreadBadgeTone.Warn)
                }
                if (message.edited) {
                    ThreadBadge(text = "已编辑", tone = ThreadBadgeTone.Neutral)
                }
                if (message.deleted) {
                    ThreadBadge(text = "已删除", tone = ThreadBadgeTone.Neutral)
                }
                if (message.bookmarked) {
                    ThreadBadge(text = "已收藏", tone = ThreadBadgeTone.Accent)
                }
                Box(Modifier.weight(1f))
                if (interactive) {
                    ThreadPopoverMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        items = chatMessageMenuItems(message, onEvent) { menuOpen = false },
                        anchor = {
                            ThreadIconButton(
                                contentDescription = "消息操作：${message.authorName}",
                                onClick = { menuOpen = true },
                                size = ThreadIconButtonSizeV2.Compact,
                            ) {
                                Text(
                                    text = "⋯",
                                    style = typography.sectionTitle,
                                    color = colors.inkSecondary,
                                )
                            }
                        },
                    )
                }
            }
            replyTarget?.let { target ->
                Text(
                    text = "回复 @${target.authorName}：${target.excerpt}",
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Text(
                text = if (message.deleted) "消息已删除" else message.body,
                style = typography.uiBody,
                color = when {
                    message.deleted -> colors.inkMuted
                    message.deleted.not() && message.own -> colors.onAccentSoft
                    else -> colors.ink
                },
                fontStyle = if (message.deleted) FontStyle.Italic else FontStyle.Normal,
                modifier = Modifier.padding(top = 2.dp),
            )
            message.attachmentLabel?.let { label ->
                Text(
                    text = "📎 $label",
                    style = typography.micro,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (message.threadId != null) {
                Text(
                    text = "线程消息",
                    style = typography.micro,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (message.pending) {
                Text(
                    text = "发送中…",
                    style = typography.micro,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (message.reactions.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(top = spacing.s1),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s1),
                ) {
                    message.reactions.forEach { reaction ->
                        ChatReactionPillV2(
                            reaction = reaction,
                            onClick = {
                                onEvent(
                                    ChatConversationEventV2.ToggleReaction(
                                        messageId = message.id,
                                        emoji = reaction.emoji,
                                    ),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

internal fun chatMessageMenuItems(
    message: ChatMessageV2,
    onEvent: (ChatConversationEventV2) -> Unit,
    dismiss: () -> Unit,
): List<ThreadPopoverEntryV2> = buildList {
    if (!message.pending && !message.deleted) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "👍 赞",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.ToggleReaction(message.id, "👍"))
                },
            ),
        )
        add(
            ThreadPopoverEntryV2.Item(
                label = "❤️ 喜欢",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.ToggleReaction(message.id, "❤️"))
                },
            ),
        )
        add(
            ThreadPopoverEntryV2.Item(
                label = "😂 笑",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.ToggleReaction(message.id, "😂"))
                },
            ),
        )
        add(ThreadPopoverEntryV2.Divider)
    }
    if (message.body.isNotBlank() && !message.deleted) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "复制消息",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.CopyMessage(message.id))
                },
            ),
        )
    }
    if (!message.pending && !message.deleted) {
        add(
            ThreadPopoverEntryV2.Item(
                label = if (message.bookmarked) "取消收藏" else "收藏消息",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.ToggleBookmark(message.id))
                },
            ),
        )
    }
    if (message.canFlag) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "举报消息",
                destructive = true,
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.OpenFlag(message.id))
                },
            ),
        )
    }
    message.threadId?.let { threadId ->
        add(
            ThreadPopoverEntryV2.Item(
                label = "在此线程中回复",
                onClick = {
                    dismiss()
                    onEvent(
                        ChatConversationEventV2.ReplyInThread(
                            threadId = threadId,
                            title = message.excerpt,
                        ),
                    )
                },
            ),
        )
    }
    if (!message.deleted && !message.pending) {
        add(
            ThreadPopoverEntryV2.Item(
                label = if (message.pinned) "取消置顶" else "置顶消息",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.TogglePin(message.id))
                },
            ),
        )
    }
    if (message.canEdit) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "编辑消息",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.StartEdit(message.id))
                },
            ),
        )
    }
    if (message.canDelete) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "删除消息",
                destructive = true,
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.RequestDelete(message.id))
                },
            ),
        )
    }
    if (message.canRestore) {
        add(
            ThreadPopoverEntryV2.Item(
                label = "恢复消息",
                onClick = {
                    dismiss()
                    onEvent(ChatConversationEventV2.RestoreMessage(message.id))
                },
            ),
        )
    }
}

@Composable
internal fun ChatReactionPillV2(
    reaction: ChatReactionV2,
    onClick: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    Box(
        modifier = Modifier
            .heightIn(min = 28.dp)
            .background(
                color = if (reaction.reacted) colors.accentSoft else colors.surfaceSunken,
                shape = RoundedCornerShape(ThreadThemeV2.radii.full),
            )
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "表情回应 ${reaction.emoji} ${reaction.count}"
            }
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "${reaction.emoji} ${reaction.count}",
            style = ThreadThemeV2.typography.micro,
            color = if (reaction.reacted) colors.onAccentSoft else colors.inkSecondary,
        )
    }
}

