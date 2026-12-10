package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.threadReadingMeasure
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadNestedReply
import ai.saniou.thread.feature.thread.ThreadPost
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * One floor of contract §7.2.
 *
 * The header keeps `#N` in a fixed 32dp gutter left of the avatar, then the author in
 * `bodyStrong`, the server's own badges and time, and the actions right-aligned: the like
 * control paints the real `liked` flag as a filled or outline thumb and prints the real count.
 * A per-floor 回复 glyph targets that floor; the dock shows the chosen target. The body stops
 * at the 68-character measure and starts on the same 16dp gutter as the title.
 */
@Composable
internal fun PostFloor(
    post: ThreadPost,
    supportsLike: Boolean,
    likeLabel: String,
    /** True when the dialect has a reply endpoint; hides the per-floor 回复 glyph otherwise. */
    canReply: Boolean = false,
    /** The dialect's poll-vote capability; false renders the poll read-only. */
    supportsPollVoting: Boolean = true,
    nested: List<ThreadNestedReply> = emptyList(),
    nestedTotal: Int = 0,
    canLoadNested: Boolean = false,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val measure = threadReadingMeasure()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s16, vertical = spacing.s20),
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        // Fixed 32dp gutter so avatars line up whether the floor number is 1 or 4 digits.
        Box(modifier = Modifier.width(ThreadFloorGutter)) {
            if (post.floor != null) {
                BasicText(
                    text = "#${post.floor}",
                    style = typography.meta.copy(
                        color = colors.inkMuted,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        }
        // The board gives every floor its author avatar; the OP's is the same size as a
        // reply's, because the title block already carries the larger byline.
        ThreadAvatar(
            name = post.authorName,
            size = ThreadLayout.avatarSmall,
            url = post.authorAvatarUrl,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                BasicText(
                    text = post.authorName.ifBlank { "匿名" },
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                post.identityBadges.forEach { badge ->
                    BasicText(
                        text = badge.label,
                        style = typography.label.copy(color = colors.accent),
                    )
                }
                if (post.timeLabel.isNotBlank()) {
                    BasicText(
                        text = post.timeLabel,
                        style = typography.meta.copy(color = colors.inkMuted),
                        maxLines = 1,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (canReply) {
                    FloorAction(
                        icon = ThreadIconName.Reply,
                        label = null,
                        tint = colors.inkMuted,
                        contentDescription = post.floor?.let { "回复第 $it 楼" } ?: "回复本楼",
                        onClick = { onEvent(ThreadEvent.ReplyTo(post.id)) },
                    )
                }
                if (supportsLike) {
                    FloorAction(
                        icon = if (post.liked) {
                            ThreadIconName.ThumbUpFilled
                        } else {
                            ThreadIconName.ThumbUp
                        },
                        label = if (post.likeCount > 0) post.likeCount.toString() else null,
                        tint = if (post.liked) colors.accent else colors.inkMuted,
                        contentDescription = buildString {
                            append(if (post.liked) "取消$likeLabel" else likeLabel)
                            post.floor?.let { append("第 $it 楼") }
                        },
                        onClick = { onEvent(ThreadEvent.ToggleLike(post.id)) },
                    )
                }
                FloorMenu(post = post, onEvent = onEvent)
            }
            when {
                post.isDeleted -> BasicText(
                    text = "该楼层已被删除。",
                    style = typography.body.copy(color = colors.inkMuted),
                    modifier = Modifier.widthIn(max = measure),
                )

                post.body.isBlank() -> BasicText(
                    text = "（空内容）",
                    style = typography.body.copy(color = colors.inkMuted),
                    modifier = Modifier.widthIn(max = measure),
                )

                // HTML/Markdown stays inline-formatted instead of leaking tags and `**`.
                else -> ThreadRichBody(source = post.body)
            }
            // Real payload blocks (quote / images / poll / attachments). A floor without any
            // draws nothing, which is why this is not gated on a "has media" flag.
            PostContent(
                post = post,
                onEvent = onEvent,
                canVotePoll = supportsPollVoting,
            )
            // 楼中楼: the board indents the replies under the parent with an accent rule.
            // The preview is the first page's head; loading the rest is an explicit action so
            // the reader never sees a preview silently presented as the whole thread.
            if (nested.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = ThreadLayout.avatarSmall + spacing.s12),
                    verticalArrangement = Arrangement.spacedBy(spacing.s12),
                ) {
                    nested.forEach { reply ->
                        NestedReplyRow(
                            reply = reply,
                            canReply = canReply,
                            onReply = { onEvent(ThreadEvent.ReplyTo(reply.id)) },
                        )
                    }
                    if (canLoadNested) {
                        BasicText(
                            text = if (nestedTotal > nested.size) {
                                "查看全部 $nestedTotal 条楼中楼"
                            } else {
                                "查看更多楼中楼"
                            },
                            style = typography.meta.copy(color = colors.accent),
                            modifier = Modifier
                                .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                                .clickable { onEvent(ThreadEvent.LoadNestedReplies(post.id)) }
                                .padding(vertical = spacing.s4),
                        )
                    }
                }
            }
        }
    }
}

/** Fixed width of the floor-number gutter, before the avatar. */
internal val ThreadFloorGutter: androidx.compose.ui.unit.Dp = 32.dp

/** Icon + optional count, no chrome: the board's floor actions are plain glyphs. */
@Composable
private fun FloorAction(
    icon: ThreadIconName,
    label: String?,
    tint: androidx.compose.ui.graphics.Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = spacing.s4, vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        ThreadIcon(name = icon, size = ThreadLayout.iconSmall, tint = tint)
        if (label != null) {
            BasicText(
                text = label,
                style = typography.meta.copy(
                    color = tint,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
        }
    }
}


/** One indented 楼中楼 row: accent rule, author, body, like count, reply target. */
@Composable
private fun NestedReplyRow(
    reply: ThreadNestedReply,
    canReply: Boolean,
    onReply: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier.height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        // The rule measures itself from the real row height: no character-count guess.
        Box(
            modifier = Modifier
                .width(spacing.s2)
                .fillMaxHeight()
                .background(colors.accent.copy(alpha = 0.45f)),
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = reply.authorName.ifBlank { "匿名" },
                    style = typography.bodyStrong.copy(color = colors.ink),
                )
                if (reply.replyToName != null) {
                    BasicText(
                        text = "回复 @${reply.replyToName}",
                        style = typography.meta.copy(color = colors.inkMuted),
                    )
                }
                if (reply.timeLabel.isNotBlank()) {
                    BasicText(
                        text = reply.timeLabel,
                        style = typography.meta.copy(color = colors.inkMuted),
                    )
                }
            }
            BasicText(
                text = reply.body,
                style = typography.body.copy(color = colors.ink),
            )
            if (reply.likeCount > 0) {
                BasicText(
                    text = "赞 ${reply.likeCount}",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }
            if (canReply) {
                BasicText(
                    text = "回复",
                    style = typography.meta.copy(color = colors.accent),
                    modifier = Modifier
                        .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                        .clickable(onClick = onReply)
                        .semantics { contentDescription = "回复 ${reply.authorName}" }
                        .padding(vertical = spacing.s2),
                )
            }
        }
    }
}


/**
 * 楼层 ⋯ 菜单：复制链接 / 举报 / 屏蔽作者 / 编辑 / 删除，按服务端声明的权限显示。
 *
 * Anchored `Popup`, not a Material dropdown: the menu is a `ThreadSurface` so it follows
 * the same radius/hairline/ink tokens as the rest of the reader.
 */
@Composable
private fun FloorMenu(post: ThreadPost, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    var open by remember { mutableStateOf(false) }
    Box {
        ThreadIconButton(
            contentDescription = post.floor?.let { "第 $it 楼更多操作" } ?: "更多操作",
            onClick = { open = true },
            variant = ThreadIconButtonVariant.Plain,
            size = ThreadIconButtonSize.Small,
        ) {
            ThreadIcon(name = ThreadIconName.More, tint = colors.inkMuted)
        }
        if (open) {
            Popup(
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                ThreadSurface(
                    modifier = Modifier.width(168.dp),
                    level = ai.saniou.coreui.design.tokens.ThreadSurfaceLevel.Raised,
                    contentPadding = spacing.s6,
                ) {
                    FloorMenuRow("复制链接") {
                        open = false
                        onEvent(ThreadEvent.CopyPostLink(post.id))
                    }
                    if (post.canReport) {
                        FloorMenuRow("举报") {
                            open = false
                            onEvent(ThreadEvent.ReportPost(post.id))
                        }
                    }
                    if (!post.isOwn && post.authorId.isNotBlank()) {
                        FloorMenuRow("屏蔽作者") {
                            open = false
                            onEvent(ThreadEvent.BlockAuthor(post.id))
                        }
                    }
                    if (post.canEdit) {
                        FloorMenuRow("编辑") {
                            open = false
                            onEvent(ThreadEvent.EditPost(post.id))
                        }
                    }
                    if (post.canDelete) {
                        FloorMenuRow("删除") {
                            open = false
                            onEvent(ThreadEvent.RequestDeletePost(post.id))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloorMenuRow(label: String, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    BasicText(
        text = label,
        style = typography.body.copy(color = colors.ink),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.s12, vertical = spacing.s8),
    )
}
