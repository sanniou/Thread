package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val CHANNEL_FOLLOW_SHEET_TAG = "v2-channel-follow-sheet"

/**
 * Follow / unfollow button for one channel. It renders only real state:
 * [ChannelStateV2.isChannelFollowed] is either the connector's detail value or
 * the catalog value; `null` is treated as "unknown, currently not followed"
 * because the follow call itself is the source of truth for the new state.
 */
@Composable
internal fun ChannelFollowButtonV2(
    state: ChannelStateV2,
    channelId: String,
    onEvent: (ChannelEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = state.selectedSource ?: return
    if (!source.supportsChannelFollow) {
        ThreadBadge(
            text = "该来源不支持关注",
            tone = ThreadBadgeTone.Neutral,
            modifier = modifier,
        )
        return
    }
    val followed = state.isChannelFollowed(channelId) == true
    val pending = state.isFollowPending(channelId)
    ThreadButton(
        onClick = { onEvent(ChannelEventV2.ToggleChannelFollow(channelId)) },
        text = if (followed) "取消关注" else "关注",
        variant = if (followed) ThreadButtonVariant.Secondary else ThreadButtonVariant.Primary,
        size = ThreadButtonSize.Compact,
        loading = pending,
        enabled = !pending,
        contentDescription = if (followed) "取消关注该板块" else "关注该板块",
        modifier = modifier,
    )
}

/** Confirmation sheet required before unfollowing; follow itself is immediate. */
@Composable
internal fun ChannelUnfollowConfirmSheetV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val channelId = state.followConfirmChannelId ?: return
    val channel = state.channel(channelId) ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    ThreadSheetScaffold(
        title = "取消关注",
        subtitle = channel.title,
        onDismiss = { onEvent(ChannelEventV2.CancelChannelFollow) },
        dismissContentDescription = "取消取消关注",
        modifier = Modifier.testTag(CHANNEL_FOLLOW_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ChannelEventV2.CancelChannelFollow) },
                text = "再想想",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(ChannelEventV2.ConfirmChannelFollow) },
                text = "确认取消关注",
                variant = ThreadButtonVariant.Primary,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "确定要取消关注「${channel.title}」吗？",
            style = typography.articleBody,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(spacing.s2))
        Text(
            text = "此操作会调用来源的真实关注接口。",
            style = typography.meta,
            color = colors.inkMuted,
        )
        state.followError?.takeIf { it.isNotBlank() }?.let { error ->
            Spacer(Modifier.height(spacing.s3))
            Text(
                text = error,
                style = typography.meta,
                color = colors.danger,
            )
        }
    }
}

/** Inline error for a failed follow call, shown in the open detail sheet. */
@Composable
internal fun ChannelFollowErrorV2(state: ChannelStateV2) {
    val error = state.followError ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Text(
            text = error,
            style = ThreadThemeV2.typography.meta,
            color = colors.danger,
        )
    }
}
