package ai.saniou.thread.v2.account

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

const val AccountSheetTagV2: String = "v2-account-sheet"

/**
 * App-level account overlay: source tabs, the accounts of the selected source,
 * an honest empty state with a real login action, and destructive confirms.
 *
 * Every control is a v2 primitive (44dp targets); the sheet never fabricates an
 * account row. `Esc` cancels a confirm first and closes the sheet otherwise.
 */
@Composable
fun AccountSheetV2(
    state: AccountStateV2,
    onEvent: (AccountEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(AccountSheetTagV2)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.key != Key.Escape) {
                    return@onPreviewKeyEvent false
                }
                when {
                    state.pendingSignOut != null || state.pendingSwitch != null ->
                        onEvent(AccountEventV2.CancelConfirm)

                    else -> onEvent(AccountEventV2.Close)
                }
                true
            },
    ) {
        val signOut = state.pendingSignOut
        val switch = state.pendingSwitch
        when {
            signOut != null -> SignOutConfirmV2(state, signOut, onEvent)
            switch != null -> SwitchConfirmV2(state, switch, onEvent)
            else -> AccountListSheetV2(state, onEvent)
        }
    }
}

@Composable
private fun AccountListSheetV2(
    state: AccountStateV2,
    onEvent: (AccountEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val source = state.selectedSource
    val count = state.selectedAccounts.size

    ThreadSheetScaffold(
        title = "账户",
        subtitle = source?.let { if (count > 0) "${it.name} · $count 个账户" else it.name },
        onDismiss = { onEvent(AccountEventV2.Close) },
        dismissContentDescription = "关闭账户面板",
        actions = {
            ThreadButton(
                onClick = { onEvent(AccountEventV2.Close) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        if (state.sources.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                state.sources.forEach { candidate ->
                    ThreadChip(
                        label = candidate.name,
                        selected = candidate.id == state.selectedSourceId,
                        count = state.accountsFor(candidate.id).size,
                        onClick = { onEvent(AccountEventV2.SelectSource(candidate.id)) },
                        modifier = Modifier.testTag("account-source-${candidate.id}"),
                        role = Role.Tab,
                    )
                }
            }
            Spacer(Modifier.height(spacing.s4))
        }

        val error = state.errorMessage
        if (error != null) {
            AccountErrorBannerV2(
                message = error,
                onDismiss = { onEvent(AccountEventV2.DismissError) },
            )
            Spacer(Modifier.height(spacing.s4))
        }

        when {
            !state.loaded -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp),
                contentAlignment = Alignment.Center,
            ) {
                ThreadSpinner()
            }

            count == 0 -> ThreadEmptyState(
                reason = ThreadEmptyReasonV2.SignedOut,
                title = source?.let { "「${it.name}」还没有账户" } ?: "还没有账户",
                body = if (state.canLogin) {
                    "登录后，账户只保存在本机，可随时切换或退出。"
                } else {
                    "该来源不支持登录，因此不会创建账户。"
                },
                primaryAction = if (state.canLogin) {
                    {
                        ThreadButton(
                            onClick = { onEvent(AccountEventV2.StartLogin) },
                            text = "登录…",
                            modifier = Modifier.testTag("account-login"),
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.testTag("account-empty"),
            )

            else -> Column(Modifier.fillMaxWidth()) {
                state.selectedAccounts.forEach { account ->
                    AccountRowV2(
                        account = account,
                        source = source,
                        onSwitch = { onEvent(AccountEventV2.RequestSwitch(account.id)) },
                        onSignOut = { onEvent(AccountEventV2.RequestSignOut(account.id)) },
                    )
                }
            }
        }

        if (state.canLogin) {
            Spacer(Modifier.height(spacing.s4))
            ThreadButton(
                onClick = { onEvent(AccountEventV2.StartLogin) },
                text = if (count == 0) "登录" else "添加账户",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Regular,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("account-add"),
            )
        }

        if (source != null && !state.canLogin) {
            Spacer(Modifier.height(spacing.s3))
            Text(
                text = "「${source.name}」没有登录能力。",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
    }
}

@Composable
private fun AccountRowV2(
    account: AccountV2,
    source: AccountSourceV2?,
    onSwitch: () -> Unit,
    onSignOut: () -> Unit,
) {
    val sourceName = source?.name ?: account.sourceId
    ThreadListRow(
        title = account.displayName,
        meta = account.detail ?: sourceName,
        onClick = { if (!account.isCurrent) onSwitch() },
        modifier = Modifier.testTag("account-row-${account.id}"),
        avatarName = account.displayName,
        avatarSource = source?.accent,
        badges = {
            ThreadBadge(
                text = sourceName,
                tone = ThreadBadgeTone.Source,
                source = source?.accent,
            )
            if (account.isCurrent) {
                ThreadBadge(text = "当前", tone = ThreadBadgeTone.Accent)
            }
        },
        trailing = {
            if (!account.isCurrent) {
                ThreadButton(
                    onClick = onSwitch,
                    text = "切换",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                )
            }
            ThreadButton(
                onClick = onSignOut,
                text = "退出",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
        contentDescription = if (account.isCurrent) {
            "当前账户：${account.displayName}"
        } else {
            "账户：${account.displayName}"
        },
    )
}

@Composable
private fun SignOutConfirmV2(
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
private fun SwitchConfirmV2(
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

@Composable
private fun AccountErrorBannerV2(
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
