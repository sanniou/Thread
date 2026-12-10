package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.channels.ChannelDependencies
import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.feature.channels.ChannelSource
import ai.saniou.thread.feature.channels.PublishedTopic
import ai.saniou.thread.ui.shell.ThreadShellClass
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * 发帖 over the workspace: a full pane at a wide window, the floating 560dp card below it.
 *
 * The board's 站帖 panel is a task that owns the whole workspace once there is width to
 * write in; at medium/compact the same composer stays a 560dp card so the two/one live
 * columns keep their place behind it. Both branches host the identical
 * [ChannelComposeOverlay], so the draft, the poll and the publish lifecycle cannot drift
 * between them.
 *
 * @param shellClass resolved once by the shell; [ThreadShellClass.Wide] is the only class
 * that gets the full pane.
 */
@Composable
internal fun ThreadChannelsComposeCard(
    channelDependencies: ChannelDependencies,
    source: ChannelSource,
    channel: ChannelItem,
    shellClass: ThreadShellClass,
    onPublished: (PublishedTopic) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val radii = ThreadTheme.radius
    val shape = RoundedCornerShape(radii.lg)
    Box(
        modifier = modifier
            .background(colors.scrim)
            .fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        if (shellClass == ThreadShellClass.Wide) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.surfaceRaised)
                    .testTag(ThreadChannelsTestTags.ComposeFullPane),
            ) {
                ChannelComposeOverlay(
                    channelDependencies = channelDependencies,
                    source = source,
                    channel = channel,
                    modifier = Modifier.fillMaxSize(),
                    onPublished = onPublished,
                    onCancel = onCancel,
                )
            }
            return@Box
        }
        Box(
            modifier = Modifier
                .width(ThreadLayout.sheetMaxWidth)
                .fillMaxHeight(0.92f)
                .shadow(
                    elevation = ThreadLayout.windowShadow,
                    shape = shape,
                    ambientColor = colors.shadow,
                    spotColor = colors.shadow,
                )
                .clip(shape)
                .background(colors.surfaceRaised)
                .border(1.dp, colors.hairline, shape)
                .testTag(ThreadChannelsTestTags.ComposeCard),
        ) {
            ChannelComposeOverlay(
                channelDependencies = channelDependencies,
                source = source,
                channel = channel,
                modifier = Modifier.fillMaxSize(),
                onPublished = onPublished,
                onCancel = onCancel,
            )
        }
    }
}
