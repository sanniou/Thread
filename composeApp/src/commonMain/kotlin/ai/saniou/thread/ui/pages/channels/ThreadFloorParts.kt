package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.block.BlockReveal
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadNestedReply
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/*
 * The row-level pieces of a floor: the 楼中楼 row and its actions, the author avatar/name
 * click target, and the honest 已屏蔽 placeholder. Extracted from ThreadPostFloor so that
 * file stays under the project's 450-line ceiling.
 */

/**
 * One indented 楼中楼 row: accent rule, author, body and the actions the connector really has.
 *
 * 回复/复制 always exist (the dock and the clipboard are local); 赞/举报 appear only for a source
 * whose sub-post endpoint accepts them. A blocked row keeps its place as a 已屏蔽 placeholder.
 */
@Composable
internal fun NestedReplyRow(
    postId: String,
    reply: ThreadNestedReply,
    canReply: Boolean,
    supportsLike: Boolean,
    supportsReport: Boolean,
    reveal: ai.saniou.thread.feature.block.BlockReveal,
    onReply: () -> Unit,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val blockedReason = reply.blockedReason
    if (blockedReason != null && !reveal.isRevealed(reply.id)) {
        BlockedFloorRow(
            floor = null,
            reason = blockedReason,
            label = "楼中楼已屏蔽",
            onReveal = { reveal.reveal(reply.id) },
            modifier = Modifier.padding(start = spacing.s8),
        )
        return
    }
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
                // The 楼中楼 author's own portrait from `sub_post_list[].author.portrait`.
                // A row whose payload carried no portrait paints no avatar at all: an
                // initials disc here would stand in for a picture the source could have sent,
                // and the board's nested row is text-first anyway.
                val nestedAvatar = reply.authorAvatarUrl.takeIf { it.isNotBlank() }
                if (nestedAvatar != null) {
                    ThreadAvatar(
                        name = reply.authorName,
                        size = ThreadLayout.nestedAvatar,
                        url = nestedAvatar,
                        contentDescription = "楼中楼 ${reply.authorName} 的头像",
                    )
                }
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (supportsLike) {
                    NestedAction(
                        label = if (reply.likeCount > 0) {
                            "赞 ${reply.likeCount}"
                        } else {
                            "赞"
                        },
                        tint = if (reply.liked) colors.accent else colors.inkMuted,
                        description = if (reply.liked) {
                            "取消赞 ${reply.authorName}"
                        } else {
                            "赞 ${reply.authorName}"
                        },
                        onClick = { onEvent(ThreadEvent.ToggleNestedLike(replyId = reply.id, postId = postId)) },
                    )
                }
                if (canReply) {
                    NestedAction(
                        label = "回复",
                        tint = colors.accent,
                        description = "回复 ${reply.authorName}",
                        onClick = onReply,
                    )
                }
                NestedAction(
                    label = "复制",
                    tint = colors.inkMuted,
                    description = "复制 ${reply.authorName}",
                    onClick = {
                        onEvent(ThreadEvent.CopyNestedReplyText(postId = postId, replyId = reply.id))
                    },
                )
                if (supportsReport) {
                    NestedAction(
                        label = "举报",
                        tint = colors.inkMuted,
                        description = "举报 ${reply.authorName}",
                        onClick = {
                            onEvent(ThreadEvent.ReportNestedReply(postId = postId, replyId = reply.id))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun NestedAction(
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    description: String,
    onClick: () -> Unit,
) {
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Box(
        modifier = Modifier
            .heightIn(min = ThreadLayout.minTouchTarget)
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = spacing.s4),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = typography.meta.copy(color = tint),
        )
    }
}

/**
 * Chip-level avatar whose press opens the author profile when the host wired one.
 *
 * The click is absent, not dead, without a profile callback: a signed-out or preview host
 * should not paint a tappable avatar that opens nothing.
 */
@Composable
internal fun AuthorAvatar(
    name: String,
    avatarUrl: String,
    authorId: String,
    onOpenProfile: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val clickable = authorId.isNotBlank() && onOpenProfile != null
    ThreadAvatar(
        name = name,
        size = ThreadLayout.avatarSmall,
        url = avatarUrl,
        modifier = (if (clickable) {
            Modifier
                .clip(RoundedCornerShape(ThreadTheme.radius.full))
                .clickable(role = Role.Button) { onOpenProfile?.invoke(authorId) }
                .semantics { contentDescription = "打开 $name 的用户主页" }
        } else {
            Modifier
        }).then(modifier),
    )
}

/** Modifier for a clickable author name; blank id or missing host keeps the text static. */
@Composable
internal fun authorClickable(
    authorId: String,
    onOpenProfile: ((String) -> Unit)?,
    name: String,
): Modifier {
    if (authorId.isBlank() || onOpenProfile == null) return Modifier
    return Modifier
        .clip(RoundedCornerShape(ThreadTheme.radius.sm))
        .clickable(role = Role.Button) { onOpenProfile(authorId) }
        .semantics { contentDescription = "打开 $name 的用户主页" }
}

/** Honest placeholder for a blocked floor/sub-reply: rule label plus an explicit 显示. */
@Composable
internal fun BlockedFloorRow(
    floor: Long?,
    reason: String,
    label: String = "已屏蔽",
    /** Source-resolved identity (`#12` / `No.69920996`); wins over [floor]. */
    reference: String? = null,
    onReveal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s16, vertical = spacing.s12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        val chip = reference ?: floor?.takeIf { it > 0 }?.let { "#$it" }
        if (chip != null) {
            BasicText(
                text = chip,
                style = typography.meta.copy(color = colors.inkMuted, fontFeatureSettings = "tnum"),
                modifier = Modifier.testTag(ThreadPostBlockedTag),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = label,
                style = typography.body.copy(color = colors.inkSecondary),
                modifier = Modifier.testTag(ThreadPostBlockedTag),
            )
            BasicText(
                text = "按规则 $reason",
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
        BasicText(
            text = "显示",
            style = typography.meta.copy(color = colors.accent),
            modifier = Modifier
                .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                .clickable(role = Role.Button, onClick = onReveal)
                .semantics { contentDescription = "显示这条被屏蔽的内容" }
                .padding(horizontal = spacing.s8, vertical = spacing.s4)
                .testTag(ThreadPostRevealTag),
        )
    }
}

/** Test tags of the live block placeholder and its reveal action. */
const val ThreadPostBlockedTag: String = "thread-post-blocked"
const val ThreadPostRevealTag: String = "thread-post-reveal"
