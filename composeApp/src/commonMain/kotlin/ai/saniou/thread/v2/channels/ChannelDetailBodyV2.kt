package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.format.compactCountLabelV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The forum-detail sheet's body, extracted from [ChannelPageV2] so the page keeps one file
 * per concern and stays inside its line budget.
 */

@Composable
internal fun ChannelDetailBodyV2(
    detail: ChannelDetailV2,
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val accent = state.selectedSource?.accent

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(ThreadAvatarSizeV2.Xl.size)) {
            ThreadAvatar(
                name = detail.title,
                size = ThreadAvatarSizeV2.Xl,
                source = accent,
            )
            if (!detail.avatarUrl.isNullOrBlank()) {
                ThreadImageV2(
                    url = detail.avatarUrl,
                    contentDescription = "${detail.title} 的吧头像",
                    modifier = Modifier.matchParentSize().clip(CircleShape),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = detail.title,
                style = typography.sectionTitle,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail.displayName != null && detail.displayName != detail.forumName) {
                Text(
                    text = detail.forumName,
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                if (detail.isFollowed) {
                    ThreadBadge(text = "已关注", tone = ThreadBadgeTone.Accent)
                }
                detail.level?.let { level ->
                    ThreadBadge(
                        text = detail.levelName?.takeIf { it.isNotBlank() }?.let { "$level · $it" }
                            ?: "等级 $level",
                        tone = ThreadBadgeTone.Neutral,
                    )
                }
                accent?.let { source ->
                    val sourceName = state.selectedSource?.name.orEmpty()
                    if (sourceName.isNotBlank()) {
                        ThreadBadge(
                            text = sourceName,
                            tone = ThreadBadgeTone.Source,
                            source = source,
                        )
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(spacing.s3))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ChannelFollowButtonV2(
            state = state,
            channelId = detail.channelId,
            onEvent = onEvent,
        )
    }
    ChannelFollowErrorV2(state = state)

    detail.intro?.let { intro ->
        Spacer(Modifier.height(spacing.s4))
        Text(
            text = intro,
            style = typography.uiBody,
            color = colors.inkSecondary,
        )
    }

    if (detail.stats.isNotEmpty()) {
        Spacer(Modifier.height(spacing.s4))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            detail.stats.forEach { (label, value) ->
                ChannelDetailStatV2(label = label, value = value)
            }
        }
    }

    if (detail.members.isNotEmpty()) {
        Spacer(Modifier.height(spacing.s5))
        ThreadSectionHeader(
            title = "成员",
            count = detail.memberCount?.let { "${compactCountLabelV2(it)} 人" },
        )
        detail.members.forEach { member ->
            ChannelMemberRowV2(member = member, accent = accent)
        }
    }

    if (detail.threads.isNotEmpty()) {
        Spacer(Modifier.height(spacing.s5))
        ThreadSectionHeader(
            title = "热门主题",
            count = "${detail.threads.size} 个",
        )
        detail.threads.forEach { topic ->
            ChannelTopicRowV2(
                topic = topic,
                state = state,
                onClick = { onEvent(ChannelEventV2.OpenChannelDetailThread(topic.topicId)) },
            )
        }
    }

    if (detail.members.isEmpty() && detail.threads.isEmpty()) {
        Spacer(Modifier.height(spacing.s4))
        Text(
            text = "来源没有提供成员或热门主题。",
            style = typography.meta,
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun ChannelDetailStatV2(label: String, value: Long) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .background(
                colors.surfaceSunken,
                RoundedCornerShape(ThreadThemeV2.radii.sm),
            )
            .padding(horizontal = spacing.s3, vertical = spacing.s2),
        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = compactCountLabelV2(value),
            style = typography.uiBody,
            color = colors.ink,
            maxLines = 1,
        )
        Text(
            text = label,
            style = typography.micro,
            color = colors.inkMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun ChannelMemberRowV2(
    member: ChannelMemberV2,
    accent: ThreadSourceV2?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Box(Modifier.size(ThreadAvatarSizeV2.Md.size)) {
            ThreadAvatar(
                name = member.name,
                size = ThreadAvatarSizeV2.Md,
                source = accent,
            )
            if (!member.avatarUrl.isNullOrBlank()) {
                ThreadImageV2(
                    url = member.avatarUrl,
                    contentDescription = "${member.name} 的头像",
                    modifier = Modifier.matchParentSize().clip(CircleShape),
                )
            }
        }
        Text(
            text = member.name,
            style = typography.uiBody,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        member.level?.let { level ->
            Text(
                text = "等级 $level",
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
    }
}
