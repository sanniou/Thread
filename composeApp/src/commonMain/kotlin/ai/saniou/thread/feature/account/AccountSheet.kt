package ai.saniou.thread.feature.account

import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.auth.AuthSessionExpiryBanner
import ai.saniou.thread.feature.auth.AuthSessionExpiry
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

const val AccountSheetTag: String = "thread-account-sheet"

/**
 * App-level account overlay: source tabs, the accounts of the selected source,
 * an honest empty state with a real login action, and destructive confirms.
 *
 * Every control is a primitive (44dp targets); the sheet never fabricates an
 * account row. `Esc` cancels a confirm first and closes the sheet otherwise.
 */
@Composable
fun AccountSheet(
    state: AccountState,
    onEvent: (AccountEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    // The raw credential is handed to the clipboard from here — outside any text node — and
    // the state drops it again immediately (CopyHandled). A failed write is reported, never
    // swallowed: a silent failure would look like a successful copy.
    val clipboard = rememberThreadClipboard()
    LaunchedEffect(state.pendingCopy) {
        val secret = state.pendingCopy ?: return@LaunchedEffect
        runCatching { clipboard.copyText(secret) }.fold(
            onSuccess = { onEvent(AccountEvent.CopyHandled) },
            onFailure = { onEvent(AccountEvent.CopyFailed("无法写入剪贴板")) },
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(AccountSheetTag)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || event.key != Key.Escape) {
                    return@onPreviewKeyEvent false
                }
                when {
                    // Esc dismisses the innermost surface only: a sub-sheet or confirm must not
                    // close the whole overlay and discard the draft the reader was typing.
                    state.pendingSignOut != null || state.pendingSwitch != null ||
                        state.copyTarget != null || state.revokeTarget != null ->
                        onEvent(AccountEvent.CancelConfirm)

                    state.qrImport != null -> onEvent(AccountEvent.CancelQrImport)
                    else -> onEvent(AccountEvent.Close)
                }
                true
            },
    ) {
        val signOut = state.pendingSignOut
        val switch = state.pendingSwitch
        val copyTarget = state.copyTarget
        val qr = state.qrImport
        val siteCookies = state.siteCookies
        val revokeTarget = state.revokeTarget
        when {
            signOut != null -> SignOutConfirm(state, signOut, onEvent)
            switch != null -> SwitchConfirm(state, switch, onEvent)
            copyTarget != null -> AccountCredentialCopySheet(
                account = copyTarget,
                sourceName = state.source(copyTarget.sourceId)?.name ?: copyTarget.sourceId,
                onEvent = onEvent,
            )

            qr != null -> AccountQrImportSheet(state = state, qr = qr, onEvent = onEvent)
            siteCookies != null -> AccountSiteCookieSheetView(
                sheet = siteCookies,
                onEvent = onEvent,
            )
            revokeTarget != null -> AccountRevokeSheet(
                account = revokeTarget,
                sourceName = state.source(revokeTarget.sourceId)?.name ?: revokeTarget.sourceId,
                onEvent = onEvent,
            )
            else -> AccountListSheet(state, onEvent)
        }
    }
}

@Composable
private fun AccountListSheet(
    state: AccountState,
    onEvent: (AccountEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val source = state.selectedSource
    val count = state.selectedAccounts.size

    ThreadSheetScaffold(
        title = "账户",
        subtitle = source?.let { if (count > 0) "${it.name} · $count 个账户" else it.name },
        onDismiss = { onEvent(AccountEvent.Close) },
        dismissContentDescription = "关闭账户面板",
        actions = {
            ThreadButton(
                onClick = { onEvent(AccountEvent.Close) },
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
                        onClick = { onEvent(AccountEvent.SelectSource(candidate.id)) },
                        modifier = Modifier.testTag("account-source-${candidate.id}"),
                        role = Role.Tab,
                    )
                }
            }
            Spacer(Modifier.height(spacing.s4))
        }

        val error = state.errorMessage
        if (error != null) {
            AccountErrorBanner(
                message = error,
                onDismiss = { onEvent(AccountEvent.DismissError) },
            )
            Spacer(Modifier.height(spacing.s4))
        }

        // Server-confirmed expiry is shown above the rows: the banner explains the state and
        // every entry carries a 重新登录 button that starts the source's real login flow.
        val expiries = state.expiredAccounts.mapNotNull { account ->
            val owner = state.source(account.sourceId) ?: return@mapNotNull null
            AuthSessionExpiry(
                accountId = account.id,
                sourceId = account.sourceId,
                sourceName = owner.name,
                accountName = account.displayName,
                message = state.expiryMessage(account.id),
            )
        }
        if (expiries.isNotEmpty()) {
            AuthSessionExpiryBanner(
                expiries = expiries,
                onReauthenticate = {
                    onEvent(AccountEvent.RequestReauthenticate(it.accountId))
                },
            )
            Spacer(Modifier.height(spacing.s4))
        }

        val notice = state.notice
        if (notice != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = notice,
                    style = typography.meta,
                    color = colors.inkSecondary,
                    modifier = Modifier.weight(1f).testTag("account-notice"),
                )
                ThreadButton(
                    onClick = { onEvent(AccountEvent.DismissNotice) },
                    text = "知道了",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
            Spacer(Modifier.height(spacing.s3))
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
                reason = ThreadEmptyReason.SignedOut,
                title = source?.let { "「${it.name}」还没有账户" } ?: "还没有账户",
                body = if (state.canLogin) {
                    "登录后，账户只保存在本机，可随时切换或退出。"
                } else {
                    "该来源不支持登录，因此不会创建账户。"
                },
                primaryAction = if (state.canLogin) {
                    {
                        ThreadButton(
                            onClick = { onEvent(AccountEvent.StartLogin) },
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
                    AccountRow(
                        account = account,
                        source = source,
                        expired = state.isExpired(account.id),
                        expiryMessage = state.expiryMessage(account.id),
                        verifying = account.id in state.verifying,
                        onSwitch = { onEvent(AccountEvent.RequestSwitch(account.id)) },
                        onSignOut = { onEvent(AccountEvent.RequestSignOut(account.id)) },
                        supportsRevoke = source?.supportsRevoke == true,
                        onCopy = { onEvent(AccountEvent.RequestCredentialCopy(account.id)) },
                        onRevoke = { onEvent(AccountEvent.RequestRevoke(account.id)) },
                        onReauth = {
                            onEvent(AccountEvent.RequestReauthenticate(account.id))
                        },
                    )
                }
            }
        }

        if (state.canLogin) {
            Spacer(Modifier.height(spacing.s4))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadButton(
                    onClick = { onEvent(AccountEvent.StartLogin) },
                    text = if (count == 0) "登录" else "添加账户",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Regular,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("account-add"),
                )
                // Only cookie-import sources get this: Tieba uses a WebView and Discourse an
                // API key, so a QR entry there would decode a payload nothing could apply.
                if (state.canImportCookiePayload) {
                    ThreadButton(
                        onClick = { onEvent(AccountEvent.StartQrImport) },
                        text = "导入二维码",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Regular,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("account-qr-import-open"),
                    )
                }
            }
        }
        // The site's own cookie list is a different action from pasting one hash: only a
        // source that exposes the endpoint (NMB) gets the entry.
        if (state.canLogin && state.selectedSource?.supportsSiteCookies == true) {
            Spacer(Modifier.height(spacing.s2))
            ThreadButton(
                onClick = { onEvent(AccountEvent.StartSiteCookieImport) },
                text = "从站点导入饼干",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Regular,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("account-site-cookie-open"),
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
private fun AccountRow(
    account: Account,
    source: AccountSource?,
    expired: Boolean,
    expiryMessage: String?,
    verifying: Boolean,
    supportsRevoke: Boolean,
    onSwitch: () -> Unit,
    onSignOut: () -> Unit,
    onCopy: () -> Unit,
    onReauth: () -> Unit,
    onRevoke: () -> Unit,
) {
    val sourceName = source?.name ?: account.sourceId
    ThreadListRow(
        title = account.displayName,
        meta = expiryMessage ?: account.detail ?: sourceName,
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
            if (expired) {
                ThreadBadge(text = "登录失效", tone = ThreadBadgeTone.Danger)
            }
        },
        // Copy and re-auth stay reachable from the row itself on both pointer models: hover
        // actions on desktop, the same commands in the context menu (right click / long press).
        contextMenuItems = buildList {
            add(ThreadPopoverEntry.Item(label = "复制登录凭据", onClick = onCopy))
            if (expired) {
                add(ThreadPopoverEntry.Item(label = "重新登录", onClick = onReauth))
            }
            if (supportsRevoke) {
                add(
                    ThreadPopoverEntry.Item(
                        label = "在本站注销凭据",
                        onClick = onRevoke,
                        destructive = true,
                    ),
                )
            }
            add(ThreadPopoverEntry.Divider)
            add(
                ThreadPopoverEntry.Item(
                    label = "退出登录",
                    onClick = onSignOut,
                    destructive = true,
                ),
            )
        },
        hoverActions = {
            ThreadButton(
                onClick = onCopy,
                text = "复制凭据",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
        trailing = {
            if (verifying) {
                ThreadSpinner(size = 16.dp)
            }
            when {
                expired -> ThreadButton(
                    onClick = onReauth,
                    text = "重新登录",
                    variant = ThreadButtonVariant.Primary,
                    size = ThreadButtonSize.Compact,
                    modifier = Modifier.testTag("account-reauth-${account.id}"),
                )

                !account.isCurrent -> ThreadButton(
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
        contentDescription = when {
            expired -> "登录已失效的账户：${account.displayName}"
            account.isCurrent -> "当前账户：${account.displayName}"
            else -> "账户：${account.displayName}"
        },
    )
}
