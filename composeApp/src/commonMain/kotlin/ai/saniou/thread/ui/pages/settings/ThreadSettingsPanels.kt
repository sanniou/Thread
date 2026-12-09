package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.repository.saveValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

@Composable
internal fun NoticePanel(dependencies: ThreadSettingsDependencies) {
    PanelTitle("通知", "选择你希望收到的提醒")
    NoticeToggle(dependencies, "notify_reply", "回复我的帖子", "别人回复你发布或参与的主题时提醒", true)
    NoticeToggle(dependencies, "notify_mention", "提及我", "帖子里出现 @我 时提醒", true)
    NoticeToggle(dependencies, "notify_reaction", "收到赞与收藏", "你的帖子被点赞或收藏时提醒", true)
    NoticeToggle(dependencies, "notify_system", "系统通知", "站点公告与账号安全提醒", true)
    NoticeToggle(dependencies, "notify_activity", "活动与提醒", "关注的人发帖、活动开始等", false)
}

@Composable
internal fun NoticeToggle(
    dependencies: ThreadSettingsDependencies,
    key: String,
    title: String,
    description: String,
    defaultValue: Boolean,
) {
    val scope = rememberCoroutineScope()
    val stored by dependencies.settingsRepository.observeValue<Boolean>(key)
        .collectAsState(initial = defaultValue)
    ToggleRow(
        title = title,
        description = description,
        checked = stored ?: defaultValue,
        onCheckedChange = { on ->
            scope.launch { dependencies.settingsRepository.saveValue(key, on) }
        },
    )
}

@Composable
internal fun ShortcutPanel() {
    PanelTitle("快捷键", "当前生效的固定键位")
    val shortcuts = listOf(
        "Ctrl/⌘ + K" to "打开搜索",
        "Ctrl/⌘ + N" to "新建帖子",
        "Ctrl/⌘ + R" to "刷新当前页面",
        "Ctrl + Enter" to "发送回复",
        "?" to "显示快捷键帮助",
    )
    Column(verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8)) {
        shortcuts.forEach { (keys, action) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    action,
                    style = ThreadTheme.typography.body.copy(color = ThreadTheme.colors.ink),
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    keys,
                    style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
                )
            }
        }
    }
}

@Composable
internal fun AccountPanel(dependencies: ThreadSettingsDependencies) {
    PanelTitle("账号", "已登录的来源账号")
    val accounts by dependencies.accountRepository.getCurrentAccounts()
        .collectAsState(initial = emptyList<Account>())
    if (accounts.isEmpty()) {
        EmptyHint("还没有登录任何来源。选择一个来源登录后，这里会列出账号。")
        dependencies.onOpenLogin?.let { openLogin ->
            ThreadButton(
                text = "登录账号",
                onClick = openLogin,
                variant = ThreadButtonVariant.Primary,
                size = ThreadButtonSize.Small,
            )
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s4)) {
            accounts.forEach { account ->
                ThreadRow(
                    title = account.alias ?: "账号 ${account.id.take(6)}",
                    meta = "${account.sourceId} · UID ${account.uid ?: "未返回"}",
                    onClick = dependencies.onOpenProfile,
                )
            }
        }
    }
    if (dependencies.onOpenSearch != null) {
        ThreadButton(
            text = "搜索",
            onClick = dependencies.onOpenSearch,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
        )
    }
    if (dependencies.onOpenSources != null) {
        ThreadButton(
            text = "管理数据源",
            onClick = dependencies.onOpenSources,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
        )
    }
}

@Composable
internal fun AboutPanel() {
    PanelTitle("关于 Thread", "桌面优先的论坛与阅读工作台")
    EmptyHint("Thread · 草稿预览版。参考项目：TiebaLite（GPLv3）、lightdao、CFluxDo；感谢原作者。")
}

@Composable
internal fun EmptyHint(text: String) {
    ThreadSurface(level = ai.saniou.coreui.design.tokens.ThreadSurfaceLevel.Sunken) {
        BasicText(
            text = text,
            style = ThreadTheme.typography.body.copy(color = ThreadTheme.colors.inkSecondary),
        )
    }
}
