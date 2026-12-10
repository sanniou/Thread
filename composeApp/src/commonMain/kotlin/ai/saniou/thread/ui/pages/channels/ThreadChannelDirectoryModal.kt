package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.channels.ChannelEvent
import ai.saniou.thread.feature.channels.ChannelState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * The 版块目录 overlay of the m28171 board.
 *
 * The directory is no longer a third column: it opens over the workspace from the 版块
 * button in the list header and closes with ×, a scrim tap or Esc (all owned by
 * [ThreadDialog]). The modal is its own surface, so it never competes with the two live
 * columns for width.
 *
 * [ThreadChannelsTestTags.Directory] moved from the old permanent column onto this
 * modal's content; the channel list column carries
 * [ThreadChannelsTestTags.ChannelList].
 */
@Composable
internal fun ThreadChannelDirectoryModal(
    visible: Boolean,
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
    selectedChannelId: String?,
    onSelectChannel: (String) -> Unit,
    onDismiss: () -> Unit,
    /** 最近访问; empty hides the section instead of showing an invented history. */
    recentChannels: List<ai.saniou.thread.feature.channels.ChannelItem> = emptyList(),
    modifier: Modifier = Modifier,
) {
    ThreadDialog(
        visible = visible,
        onDismiss = onDismiss,
        title = "版块目录",
        dismissContentDescription = "关闭版块目录",
        contentMaxWidth = ThreadLayout.wideDialogWidth,
        modifier = modifier,
    ) {
        ThreadChannelDirectoryContent(
            state = state,
            onEvent = onEvent,
            selectedChannelId = selectedChannelId,
            onSelectChannel = onSelectChannel,
            recentChannels = recentChannels,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(ThreadChannelsTestTags.Directory),
        )
    }
}

/**
 * Confirmation required by `ChannelFollowReducer` before unfollowing, rendered beside the
 * directory modal so the reducer's `followConfirmChannelId` never becomes an invisible dead
 * end. It is a sibling overlay, never a dialog nested inside the directory dialog.
 */
@Composable
internal fun ThreadChannelFollowConfirmDialog(
    visible: Boolean,
    channelName: String?,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    ThreadDialog(
        visible = visible,
        onDismiss = onCancel,
        title = "取消加入板块？",
        dismissContentDescription = "取消",
        actions = {
            ThreadButton(
                text = "保留",
                onClick = onCancel,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
            ThreadButton(
                text = "确认取消",
                onClick = onConfirm,
                variant = ThreadButtonVariant.Danger,
                size = ThreadButtonSize.Small,
            )
        },
    ) {
        BasicText(
            text = channelName?.takeIf { it.isNotBlank() }?.let { name ->
                "「$name」会从关注列表里消失，随时可以再次加入。"
            } ?: "该板块会从关注列表里消失。",
            style = ThreadTheme.typography.body.copy(color = ThreadTheme.colors.inkSecondary),
        )
    }
}
