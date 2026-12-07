package ai.saniou.thread.v2.account

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/**
 * Destructive confirms for the account sheet: sign-out and account switch.
 *
 * Split from `AccountSheetV2.kt` for size only; both read the same [AccountStateV2] and dispatch
 * through the same events. Sign-out removes the local credential, switching only moves the
 * "current" marker — the copy says so, because the two are easy to confuse.
 */
@Composable
internal fun SignOutConfirmV2(
    state: AccountStateV2,
    account: AccountV2,
    onEvent: (AccountEventV2) -> Unit,
) {
    val source = state.source(account.sourceId)
    ThreadSheetScaffold(
        title = "退出登录？",
        subtitle = account.displayName,
        onDismiss = { onEvent(AccountEventV2.CancelConfirm) },
        dismissContentDescription = "取消退出登录",
        actions = {
            ThreadButton(
                onClick = { onEvent(AccountEventV2.CancelConfirm) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(AccountEventV2.ConfirmSignOut) },
                text = "退出登录",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                modifier = Modifier.testTag("account-sign-out-confirm"),
            )
        },
    ) {
        Text(
            text = "这会删除${source?.let { "「${it.name}」" } ?: ""}在本机保存的登录凭据。" +
                "服务器上的帖子不会被删除。",
            style = ThreadThemeV2.typography.uiBody,
            color = ThreadThemeV2.colors.inkSecondary,
            modifier = Modifier.padding(horizontal = ThreadThemeV2.spacing.s6),
        )
    }
}

@Composable
internal fun SwitchConfirmV2(
    state: AccountStateV2,
    account: AccountV2,
    onEvent: (AccountEventV2) -> Unit,
) {
    val source = state.source(account.sourceId)
    ThreadSheetScaffold(
        title = "切换账户？",
        subtitle = account.displayName,
        onDismiss = { onEvent(AccountEventV2.CancelConfirm) },
        dismissContentDescription = "取消切换账户",
        actions = {
            ThreadButton(
                onClick = { onEvent(AccountEventV2.CancelConfirm) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(AccountEventV2.ConfirmSwitch) },
                text = "切换",
                variant = ThreadButtonVariant.Primary,
                size = ThreadButtonSize.Compact,
                modifier = Modifier.testTag("account-switch-confirm"),
            )
        },
    ) {
        Text(
            text = (source?.let { "「${it.name}」" } ?: "") +
                "将使用该账户发帖、回复和读取需要登录的内容。",
            style = ThreadThemeV2.typography.uiBody,
            color = ThreadThemeV2.colors.inkSecondary,
            modifier = Modifier.padding(horizontal = ThreadThemeV2.spacing.s6),
        )
    }
}

/**
 * Dismissible error strip. Shared by the list and the confirm sheets so a failure is reported
 * in one place with one control.
 */
@Composable
internal fun AccountErrorBannerV2(
    message: String,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                colors.dangerSoft,
                RoundedCornerShape(ThreadThemeV2.radii.sm),
            )
            .padding(start = spacing.s4, end = spacing.s2, top = spacing.s2, bottom = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Text(
            text = message,
            style = ThreadThemeV2.typography.meta,
            color = colors.danger,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = onDismiss,
            text = "关闭",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
    }
}
