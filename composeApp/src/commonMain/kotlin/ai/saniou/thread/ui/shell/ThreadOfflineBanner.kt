package ai.saniou.thread.ui.shell

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * The shell's 离线状态 strip.
 *
 * It only exists while the probe says OFFLINE; UNKNOWN is not painted as a failure. The
 * retry calls the real `checkNow`, so the banner cannot disappear without a completed
 * probe — there is no local dismissal that would hide a still-dead network.
 */
@Composable
fun ThreadOfflineBanner(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.warningSoft)
            .padding(horizontal = spacing.s16, vertical = spacing.s8)
            .testTag(ThreadOfflineBannerTestTags.Banner),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        BasicText(
            "当前离线：已缓存内容仍可阅读，网络操作会明确提示",
            style = typography.meta.copy(color = colors.warning),
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            text = "重试",
            onClick = onRetry,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
            modifier = Modifier.testTag(ThreadOfflineBannerTestTags.Retry),
        )
    }
}

object ThreadOfflineBannerTestTags {
    const val Banner = "shell-offline-banner"
    const val Retry = "shell-offline-retry"
}
