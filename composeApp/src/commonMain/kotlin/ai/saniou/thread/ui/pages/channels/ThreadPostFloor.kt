package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.threadReadingMeasure
import ai.saniou.thread.v2.thread.ThreadEventV2
import ai.saniou.thread.v2.thread.ThreadNestedReplyV2
import ai.saniou.thread.v2.thread.ThreadPostV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/**
 * One floor of contract §7.2.
 *
 * The header is `#N` in `meta`, the author in `bodyStrong`, the server's own badges and time,
 * then the actions right-aligned: the like control paints the real `liked` flag as a filled
 * (Secondary) or outline (Ghost) button and prints the real count, and reply is ghost text.
 * The body stops at the 68-character measure and starts on the same 16dp gutter as the title.
 */
@Composable
internal fun PostFloor(
    post: ThreadPostV2,
    canReply: Boolean,
    supportsLike: Boolean,
    likeLabel: String,
    nested: List<ThreadNestedReplyV2> = emptyList(),
    nestedTotal: Int = 0,
    canLoadNested: Boolean = false,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val measure = threadReadingMeasure()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s16, vertical = spacing.s20),
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        // The board gives every floor its author avatar; the OP's is the same size as a
        // reply's, because the title block already carries the larger byline.
        ThreadAvatar(name = post.authorName, size = ThreadLayout.avatarSmall)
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
                Spacer(modifier = Modifier.weight(1f))
                if (supportsLike) {
                    FloorAction(
                        icon = if (post.liked) ThreadIconName.Liked else ThreadIconName.Like,
                        label = if (post.likeCount > 0) post.likeCount.toString() else null,
                        tint = if (post.liked) colors.accent else colors.inkMuted,
                        contentDescription = buildString {
                            append(if (post.liked) "取消$likeLabel" else likeLabel)
                            post.floor?.let { append("第 $it 楼") }
                        },
                        onClick = { onEvent(ThreadEventV2.ToggleLike(post.id)) },
                    )
                }
                if (canReply) {
                    FloorAction(
                        icon = ThreadIconName.Reply,
                        label = null,
                        tint = colors.inkMuted,
                        contentDescription = post.floor?.let { "回复第 $it 楼" } ?: "回复",
                        onClick = { onEvent(ThreadEventV2.ReplyTo(post.id)) },
                    )
                }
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
            PostContent(post = post, onEvent = onEvent)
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
                    nested.forEach { reply -> NestedReplyRow(reply) }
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
                                .clickable { onEvent(ThreadEventV2.LoadNestedReplies(post.id)) }
                                .padding(vertical = spacing.s4),
                        )
                    }
                }
            }
        }
    }
}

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


/** One indented 楼中楼 row: accent rule, author, body, like count. */
@Composable
private fun NestedReplyRow(reply: ThreadNestedReplyV2) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
        Box(
            modifier = Modifier
                .width(spacing.s2)
                .height(if (reply.body.length > 36) spacing.s40 else spacing.s24)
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
        }
    }
}
