package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The channel page's single notice strip.
 *
 * Precedence is deliberate: a failed **stored preference** (pin/sort) outranks a failed read.
 * The write fails while the same event also starts a topic reload, and the reload clears
 * `bannerMessage` (it describes the old read) — but the pin is still not saved, and a message
 * that flashes for one frame is the same as no message at all.
 */
@Composable
internal fun ChannelBannerV2(
    state: ChannelStateV2,
    onEvent: (ChannelEventV2) -> Unit,
) {
    val preferenceError = state.preferencesError
    if (preferenceError != null) {
        ChannelMessageBannerV2(
            message = preferenceError,
            onDismiss = { onEvent(ChannelForumEventV2.DismissPreferencesError) },
        )
        return
    }
    val message = state.bannerMessage ?: return
    ChannelMessageBannerV2(
        message = message,
        onDismiss = { onEvent(ChannelEventV2.DismissBanner) },
    )
}

@Composable
private fun ChannelMessageBannerV2(
    message: String,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.warnSoft)
            .padding(start = spacing.s5, end = spacing.s2)
            .testTag("channel-banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.uiBody,
            color = colors.warn,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSizeV2.Compact,
            modifier = Modifier.testTag("channel-banner-dismiss"),
        ) {
            Text("×", style = typography.label)
        }
    }
}
