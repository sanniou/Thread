package ai.saniou.thread.feature.account

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.theme.ThreadTheme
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
 * Split from `AccountSheet.kt` for size only; both read the same [AccountState] and dispatch
 * through the same events. Sign-out removes the local credential, switching only moves the
 * "current" marker — the copy says so, because the two are easy to confuse.
 */
@Composable
internal fun SignOutConfirm(
    state: AccountState,
    account: Account,
    onEvent: (AccountEvent) -> Unit,
) {
    val source = state.source(account.sourceId)
    ThreadSheetScaffold(
        title = "退出登录？",
        subtitle = account.displayName,
        onDismiss = { onEvent(AccountEvent.CancelConfirm) },
        dismissContentDescription = "取消退出登录",
        actions = {
            ThreadButton(
                onClick = { onEvent(AccountEvent.CancelConfirm) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(AccountEvent.ConfirmSignOut) },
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
            style = ThreadTheme.typography.uiBody,
            color = ThreadTheme.colors.inkSecondary,
            modifier = Modifier.padding(horizontal = ThreadTheme.spacing.s6),
        )
    }
}

@Composable
internal fun SwitchConfirm(
    state: AccountState,
    account: Account,
    onEvent: (AccountEvent) -> Unit,
) {
    val source = state.source(account.sourceId)
    ThreadSheetScaffold(
        title = "切换账户？",
        subtitle = account.displayName,
        onDismiss = { onEvent(AccountEvent.CancelConfirm) },
        dismissContentDescription = "取消切换账户",
        actions = {
            ThreadButton(
                onClick = { onEvent(AccountEvent.CancelConfirm) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(AccountEvent.ConfirmSwitch) },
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
            style = ThreadTheme.typography.uiBody,
            color = ThreadTheme.colors.inkSecondary,
            modifier = Modifier.padding(horizontal = ThreadTheme.spacing.s6),
        )
    }
}

/**
 * Dismissible error strip. Shared by the list and the confirm sheets so a failure is reported
 * in one place with one control.
 */
@Composable
internal fun AccountErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                colors.dangerSoft,
                RoundedCornerShape(ThreadTheme.radii.sm),
            )
            .padding(start = spacing.s4, end = spacing.s2, top = spacing.s2, bottom = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Text(
            text = message,
            style = ThreadTheme.typography.meta,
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
