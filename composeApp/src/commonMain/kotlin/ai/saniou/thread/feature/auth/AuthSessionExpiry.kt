package ai.saniou.thread.feature.auth

import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/**
 * One credential the server refused, as the banner needs it.
 *
 * [message] is the source's own words (already sanitized by the identity record when it came
 * from a failed refresh); the banner never invents a reason.
 */
@Immutable
data class AuthSessionExpiry(
    val accountId: String,
    val sourceId: String,
    val sourceName: String,
    val accountName: String,
    val message: String?,
)

const val AuthSessionExpiryBannerTag: String = "thread-session-expiry-banner"

/**
 * "Your login expired" strip with a real re-auth action.
 *
 * It composes to nothing when [expiries] is empty, so a shell can keep it mounted permanently
 * and pay no layout cost while every credential is valid. Every button here starts the source's
 * real login flow; there is no "dismiss and pretend" path.
 */
@Composable
fun AuthSessionExpiryBanner(
    expiries: List<AuthSessionExpiry>,
    onReauthenticate: (AuthSessionExpiry) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (expiries.isEmpty()) return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val primary = expiries.first()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.warnSoft, RoundedCornerShape(ThreadTheme.radii.sm))
            .padding(horizontal = spacing.s4, vertical = spacing.s3)
            .testTag(AuthSessionExpiryBannerTag),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadBadge(text = "登录失效", tone = ThreadBadgeTone.Warn)
            Text(
                text = authSessionExpirySummary(expiries),
                style = ThreadTheme.typography.meta,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            expiries.take(MAX_ACTIONS).forEach { expiry ->
                ThreadButton(
                    onClick = { onReauthenticate(expiry) },
                    text = "重新登录 ${expiry.sourceName}",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag("session-expiry-reauth-${expiry.accountId}"),
                )
            }
            primary.message?.takeIf { it.isNotBlank() }?.let { message ->
                Text(
                    text = message,
                    style = ThreadTheme.typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Banner copy, pure so it can be asserted without composition.
 *
 * One source names the account (two accounts of the same source would be ambiguous otherwise);
 * several sources are summarised by count, and the per-source buttons below carry the detail.
 */
fun authSessionExpirySummary(expiries: List<AuthSessionExpiry>): String {
    if (expiries.isEmpty()) return ""
    if (expiries.size == 1) {
        val only = expiries.single()
        return "「${only.accountName}」在 ${only.sourceName} 的登录已失效，需要重新登录。"
    }
    val sources = expiries.map { it.sourceName }.distinct()
    return if (sources.size == 1) {
        "${sources.single()} 有 ${expiries.size} 个账户登录已失效，需要重新登录。"
    } else {
        "${expiries.size} 个账户登录已失效（${sources.joinToString("、")}），需要重新登录。"
    }
}

private const val MAX_ACTIONS = 2
