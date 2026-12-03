package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadSurface
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun PollBlockV2(poll: ThreadPollV2, canVote: Boolean) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadSurface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceSunken,
        shape = ThreadThemeV2.radii.smShape,
    ) {
        Column(
            modifier = Modifier.padding(spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = poll.question,
                    style = typography.label,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                when {
                    poll.closed -> ThreadBadge(text = "已结束")
                    poll.voted -> ThreadBadge(text = "已投票", tone = ThreadBadgeTone.Ok)
                }
            }
            poll.options.forEach { option ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row {
                        Text(
                            text = option.label,
                            style = typography.uiBody,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${(option.percent * 100).toInt()}%",
                            style = typography.numeric,
                            color = colors.inkMuted,
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(colors.hairline),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(option.percent.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(colors.accent),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${poll.totalVotes} 票" + if (poll.multiSelect) " · 多选" else "",
                    style = typography.meta,
                    color = colors.inkMuted,
                    modifier = Modifier.weight(1f),
                )
                if (!canVote) {
                    Text(
                        text = "当前来源不支持应用内投票",
                        style = typography.micro,
                        color = colors.inkMuted,
                    )
                }
            }
        }
    }
}

@Composable
internal fun NestedRepliesV2(
    post: ThreadPostV2,
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val visible = state.visibleNested(post)
    if (visible.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 44.dp, top = spacing.s3),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        visible.forEach { reply ->
            NestedReplyRowV2(reply = reply, maxDepth = state.dialect.maxNestingDepth)
        }
        if (state.hasMoreNested(post)) {
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.ToggleNested(post.id)) },
                text = "查看全部 ${post.nestedTotal} 条回复",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        } else if (post.id in state.expandedNested && post.nestedTotal > 0) {
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.ToggleNested(post.id)) },
                text = "收起回复",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        if (state.hasContinuation(post)) {
            Text(
                text = "更深的回复请在楼中楼中查看",
                style = typography.micro,
                color = colors.inkMuted,
            )
        }
    }
}

/**
 * C30 NestedReplyRow: Tieba 楼中楼 / Discourse tree / NMB inline refs.
 * Indent is capped at the dialect depth; deeper replies become a continuation row.
 */
@Composable
private fun NestedReplyRowV2(reply: ThreadNestedReplyV2, maxDepth: Int) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val depth = reply.depth.coerceIn(0, maxDepth)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 16).dp),
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        verticalAlignment = Alignment.Top,
    ) {
        ThreadAvatar(
            name = reply.authorName,
            size = ThreadAvatarSizeV2.Xs,
            contentDescription = null,
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = reply.authorName,
                    style = typography.micro,
                    color = colors.inkSecondary,
                    maxLines = 1,
                )
                reply.replyToName?.let { target ->
                    Text(
                        text = "回复 $target",
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                    )
                }
                reply.refLabel?.let { ThreadTag(text = it) }
                Spacer(Modifier.weight(1f))
                Text(
                    text = reply.timeLabel,
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
            Text(
                text = reply.body,
                style = typography.uiBody,
                color = colors.ink,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
