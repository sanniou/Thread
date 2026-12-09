package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable

/**
 * 通知设置：只描述真正存在的通知。
 *
 * The shell's only notification is one tray balloon when the inbox unread total grows
 * (`ShellBootstrapCoordinator.notifyInbox`), and its dispatch reads no local preference. The
 * five `notify_*` category switches and the `notify_delivery` radio group used to be written
 * here and read by nobody — controls that promised a filter the dispatcher never consulted.
 * They are removed instead of left as write-only toggles; the category copy now points at the
 * source site, which is what actually decides whether a reply/mention/reaction event exists.
 */
@Composable
internal fun NoticePanel() {
    PanelTitle("通知设置", "提醒类型由来源站点决定")
    EmptyHint(
        "本机没有按类型筛选的通知开关：桌面端唯一的系统提醒是收件箱出现新的未读时的托盘气泡。" +
            "回复、提及、赞与收藏等提醒是否产生、以什么方式送达，都由来源站点自己的通知设置决定。",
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
