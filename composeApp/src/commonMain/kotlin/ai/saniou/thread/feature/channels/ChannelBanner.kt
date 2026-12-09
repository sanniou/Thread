package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.theme.ThreadTheme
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
internal fun ChannelBanner(
    state: ChannelState,
    onEvent: (ChannelEvent) -> Unit,
) {
    val preferenceError = state.preferencesError
    if (preferenceError != null) {
        ChannelMessageBanner(
            message = preferenceError,
            onDismiss = { onEvent(ChannelForumEvent.DismissPreferencesError) },
        )
        return
    }
    val message = state.bannerMessage ?: return
    ChannelMessageBanner(
        message = message,
        onDismiss = { onEvent(ChannelEvent.DismissBanner) },
    )
}

@Composable
private fun ChannelMessageBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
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
            size = ThreadIconButtonSize.Compact,
            modifier = Modifier.testTag("channel-banner-dismiss"),
        ) {
            Text("×", style = typography.label)
        }
    }
}
