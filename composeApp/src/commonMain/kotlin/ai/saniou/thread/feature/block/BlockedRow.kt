package ai.saniou.thread.feature.block

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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

const val BLOCK_PLACEHOLDER_TAG: String = "block-placeholder"
const val BLOCK_BANNER_TAG: String = "block-banner"
const val BLOCK_REVEAL_TAG: String = "block-reveal"

/**
 * The 已屏蔽 placeholder a blocked row renders instead of its content.
 *
 * [reason] is the rule label from `ContentBlockMatcher.describe` — "关键词 spam" or
 * "用户 alice" — never the hidden body. The row is deliberately not clickable: revealing is an
 * explicit [onReveal] press, so a stray tap in the reading stream cannot leak the content.
 */
@Composable
fun BlockedRowPlaceholder(
    reason: String,
    onReveal: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "已屏蔽",
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.surfaceSunken)
            .padding(horizontal = spacing.s5, vertical = spacing.s3)
            .testTag(BLOCK_PLACEHOLDER_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = typography.uiBody,
                color = colors.inkSecondary,
                maxLines = 1,
            )
            Text(
                text = "按规则 $reason",
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ThreadButton(
            onClick = onReveal,
            text = "显示",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            contentDescription = "显示这条被屏蔽的内容",
            modifier = Modifier.testTag(BLOCK_REVEAL_TAG),
        )
    }
}

/**
 * Page-level "已屏蔽 N 条" banner with the reveal-all affordance.
 *
 * [hidden] is the count the page itself decided to hide, [revealedAll] tells the button what it
 * will do next. The banner is the only global entry point, which is what makes the count and the
 * rows agree: both read the same [BlockReveal].
 */
@Composable
fun BlockedRowsBanner(
    hidden: Int,
    revealedAll: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (hidden <= 0) return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.surfaceSunken)
            .padding(horizontal = spacing.s5, vertical = spacing.s3)
            .testTag(BLOCK_BANNER_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = if (revealedAll) {
                "已显示被屏蔽的 $hidden 条"
            } else {
                "已按你的屏蔽规则隐藏 $hidden 条"
            },
            style = ThreadTheme.typography.uiBody,
            color = colors.inkSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = onToggle,
            text = if (revealedAll) "收起" else "显示",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            contentDescription = if (revealedAll) "重新隐藏被屏蔽的内容" else "显示被屏蔽的内容",
            modifier = Modifier.testTag(BLOCK_REVEAL_TAG),
        )
    }
}
