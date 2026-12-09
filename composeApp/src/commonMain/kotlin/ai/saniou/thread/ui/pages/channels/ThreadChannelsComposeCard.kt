package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.channels.ChannelDependencies
import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.feature.channels.ChannelSource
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
 * 发帖 as a floating 560dp card over the workspace, not a replacement pane.
 *
 * The card keeps the two/three live columns visible behind the scrim, uses one soft
 * window-sized shadow and the same rounded surface as the shell, and hosts the real
 * composer unchanged. Its own cancel/publish lifecycle stays in [ChannelComposeOverlay].
 */
@Composable
internal fun ThreadChannelsComposeCard(
    channelDependencies: ChannelDependencies,
    source: ChannelSource,
    channel: ChannelItem,
    onPublished: () -> Unit,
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
