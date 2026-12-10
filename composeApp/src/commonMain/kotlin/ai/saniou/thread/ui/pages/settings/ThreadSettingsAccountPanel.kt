package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadRowVariant
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.Account
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 账号安全：已登录账号的身份信息 + 来源站点负责的安全入口。
 *
 * Thread stores no password and owns no second factor, so every security row opens the source
 * site instead of pretending to change something locally. `Source` declares only its public web
 * root ([ai.saniou.thread.domain.repository.Source.publicBaseUrl]) and no per-account security
 * route, so the row opens that root — [accountSecurityUrl] is the one place that rule lives. An
 * account whose source declares no public URL, or a host without a browser, gets no rows rather
 * than dead ones.
 */
@Composable
internal fun AccountPanel(dependencies: ThreadSettingsDependencies) {
    PanelTitle("账号安全", "保护账号安全，建议开启更多保护措施")
    val accounts by dependencies.accountRepository.getCurrentAccounts()
        .collectAsState(initial = emptyList<Account>())

    if (accounts.isEmpty()) {
        EmptyHint("还没有登录任何来源。选择一个来源登录后，这里会显示账号与安全入口。")
        dependencies.onOpenLogin?.let { openLogin ->
            ThreadButton(
                text = "登录账号",
                onClick = openLogin,
                variant = ThreadButtonVariant.Primary,
                size = ThreadButtonSize.Small,
            )
        }
    } else {
        val openSecurity = dependencies.onOpenAccountSecurity
        val securityAccounts = accounts.filter { account ->
            dependencies.canOpenAccountSecurity(account.sourceId)
        }
        Column(verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s12)) {
            accounts.forEach { account ->
                AccountIdentityRow(account, dependencies.onOpenProfile)
            }
            if (securityAccounts.isNotEmpty()) {
                SectionLabel("安全操作")
                securityAccounts.forEach { account ->
                    // Several signed-in sources each own their security page; the account
                    // label is what keeps the repeated rows unambiguous.
                    BasicText(
                        text = account.alias?.takeIf { it.isNotBlank() }
                            ?.let { "$it · ${account.sourceId}" }
                            ?: account.sourceId,
                        style = ThreadTheme.typography.meta.copy(
                            color = ThreadTheme.colors.inkMuted,
                        ),
                    )
                    AccountSecurityRows(
                        onOpenAccountSecurity = { openSecurity?.invoke(account.sourceId) },
                    )
                }
                BasicText(
                    "以上操作会打开来源站点；Thread 不自建密码或二次验证。",
                    style = ThreadTheme.typography.meta.copy(
                        color = ThreadTheme.colors.inkMuted,
                    ),
                    modifier = Modifier.padding(top = ThreadTheme.spacing.s4),
                )
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8)) {
        dependencies.onOpenSearch?.let { openSearch ->
            ThreadButton(
                text = "搜索",
                onClick = openSearch,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
            )
        }
        dependencies.onOpenSources?.let { openSources ->
            ThreadButton(
                text = "管理数据源",
                onClick = openSources,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
            )
        }
    }
}

/**
 * Whether the security rows can point anywhere real for [sourceId].
 *
 * Both halves are required: the host must have a browser-backed callback, and the source must
 * declare a public web root ([accountSecurityUrl]). A source with no web UI (Tieba/NMB
 * connectors) answers an empty base URL, and guessing a host would send the reader to someone
 * else's site.
 */
private fun ThreadSettingsDependencies.canOpenAccountSecurity(sourceId: String): Boolean {
    if (onOpenAccountSecurity == null) return false
    return sources?.firstOrNull { it.id == sourceId }?.accountSecurityUrl() != null
}

@Composable
private fun AccountIdentityRow(account: Account, onOpenProfile: ((String?) -> Unit)?) {
    val displayName = account.alias?.takeIf { it.isNotBlank() } ?: "账号 ${account.id.take(6)}"
    ThreadRow(
        title = displayName,
        meta = "UID ${account.uid ?: "来源未返回"} · ${account.sourceId}",
        variant = ThreadRowVariant.Setting,
        leading = { ThreadAvatar(name = displayName, size = 36.dp, url = account.avatar) },
        trailing = if (account.uid != null) {
            { VerifiedBadge() }
        } else {
            null
        },
        onClick = onOpenProfile?.let { open -> { open(account.sourceId) } },
    )
}

@Composable
private fun AccountSecurityRows(onOpenAccountSecurity: () -> Unit) {
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        AccountSecurityRow(
            title = "修改密码",
            description = "在来源站点修改登录密码；Thread 不保存密码",
            onClick = onOpenAccountSecurity,
        )
        AccountSecurityRow(
            title = "绑定手机",
            description = "手机号由来源站点绑定；Thread 不读取完整号码",
            onClick = onOpenAccountSecurity,
        )
        AccountSecurityRow(
            title = "绑定邮箱",
            description = "邮箱由来源站点绑定；Thread 不读取完整邮箱",
            onClick = onOpenAccountSecurity,
        )
        AccountSecurityRow(
            title = "登录设备",
            description = "查看和管理登录设备请在来源站点操作",
            onClick = onOpenAccountSecurity,
        )
        AccountSecurityRow(
            title = "登录保护",
            description = "二次验证由来源站点提供；这里没有可切换的本地开关",
            onClick = onOpenAccountSecurity,
        )
    }
}

@Composable
private fun AccountSecurityRow(
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    ThreadRow(
        title = title,
        description = description,
        variant = ThreadRowVariant.Setting,
        onClick = onClick,
    )
}
