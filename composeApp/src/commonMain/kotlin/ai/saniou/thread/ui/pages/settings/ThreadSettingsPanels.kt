package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.repository.saveValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

/**
 * 通知设置：五个提醒开关，加一个真实的本地通知方式偏好。
 *
 * 通知方式只决定本机怎么展示；来源站点自己的提醒配置不会被这段代码改写，所以面板
 * 底部写明这一点，而不是假装能代替站点设置。
 */
@Composable
internal fun NoticePanel(dependencies: ThreadSettingsDependencies) {
    PanelTitle("通知设置", "选择你希望接收的通知类型")
    NoticeToggle(dependencies, "notify_reply", "回复我的帖子", "别人回复你发布或参与的主题时提醒", true)
    NoticeToggle(dependencies, "notify_mention", "提及我", "帖子里出现 @我 时提醒", true)
    NoticeToggle(dependencies, "notify_reaction", "收到赞与收藏", "你的帖子被点赞或收藏时提醒", true)
    NoticeToggle(dependencies, "notify_system", "系统通知", "站点公告与账号安全提醒", true)
    NoticeToggle(dependencies, "notify_activity", "活动与提醒", "关注的人发帖、活动开始等", false)
    NoticeDeliveryGroup(dependencies)
}

/** The three delivery preferences of the board; the stored value is the option key. */
private enum class NoticeDelivery(val key: String, val label: String) {
    System("system", "系统通知"),
    Banner("banner", "应用内横幅"),
    Email("email", "邮件通知"),
}

@Composable
private fun NoticeDeliveryGroup(dependencies: ThreadSettingsDependencies) {
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    val stored by dependencies.settingsRepository.observeValue<String>("notify_delivery")
        .collectAsState(initial = null)
    val selected = stored?.let { key -> NoticeDelivery.entries.firstOrNull { it.key == key } }
        ?: NoticeDelivery.System

    SectionLabel("通知方式")
    Row(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.s24),
    ) {
        NoticeDelivery.entries.forEach { option ->
            ThreadRadioOption(
                label = option.label,
                selected = option == selected,
                onSelect = {
                    scope.launch {
                        dependencies.settingsRepository.saveValue("notify_delivery", option.key)
                    }
                },
            )
        }
    }
    BasicText(
        "通知方式只保存在本机；实际投递仍由来源站点的通知设置决定。",
        style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
    )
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
internal fun AboutPanel() {
    PanelTitle("关于 Thread", "桌面优先的论坛与阅读工作台")
    EmptyHint("Thread · 草稿预览版。参考项目：TiebaLite（GPLv3）、lightdao、CFluxDo；感谢原作者。")
}

/** A sunken token plate; the only "empty" rendering the settings panels use. */
@Composable
internal fun EmptyHint(text: String) {
    ThreadSurface(level = ThreadSurfaceLevel.Sunken) {
        BasicText(
            text = text,
            style = ThreadTheme.typography.body.copy(color = ThreadTheme.colors.inkSecondary),
        )
    }
}
