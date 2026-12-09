package ai.saniou.thread.feature.shell

import androidx.compose.runtime.Immutable

/**
 * Semantic copy for the workbench.
 *
 * Every key is a readable English identifier (`continueReading`, `statusOffline`)
 * instead of the legacy generated `s_xxxxxxxxxx` hash keys (spec §1.2). Copy is a
 * parameter everywhere so a later locale pass can supply a translated instance
 * without touching component code.
 */
@Immutable
data class WorkbenchStrings(
    val appName: String = "Thread",
    // Destinations
    val home: String = "工作台",
    val channels: String = "板块",
    val feed: String = "动态",
    val library: String = "资料库",
    val inbox: String = "收件箱",
    val chat: String = "聊天",
    val settings: String = "设置",
    // Search and palette
    val search: String = "搜索",
    val searchPlaceholder: String = "搜索当前来源",
    val searchScopeSource: String = "当前来源",
    val searchScopeAll: String = "全部来源",
    val searchRecent: String = "最近",
    val searchSubmitHint: String = "按 Enter 在「%s」中搜索",
    val searchEmpty: String = "输入关键词开始搜索",
    val commandPalettePlaceholder: String = "搜索命令或页面",
    val commandPaletteEmpty: String = "没有匹配的命令",
    val commandGoTo: String = "前往",
    val commandActions: String = "操作",
    val commandSources: String = "来源",
    // Actions
    val compose: String = "发帖",
    val composeHint: String = "新建帖子",
    val refresh: String = "刷新",
    val refreshAll: String = "刷新全部",
    val more: String = "更多",
    val back: String = "返回",
    val close: String = "关闭",
    val save: String = "收藏",
    val share: String = "分享",
    val markRead: String = "标记已读",
    val copyLink: String = "复制链接",
    val openInBrowser: String = "在浏览器中打开",
    // Account
    val account: String = "账户",
    val accountSwitch: String = "切换账户",
    val accountManage: String = "管理账户",
    val accountDetails: String = "账户详情",
    val accountSignOut: String = "退出登录",
    // Status
    val statusOk: String = "在线",
    val statusStale: String = "缓存",
    val statusStaleLabel: String = "缓存 %s",
    val statusOffline: String = "离线",
    val statusDegraded: String = "网络降级",
    val statusSyncing: String = "同步中",
    val statusDetails: String = "网络诊断",
    val statusNetwork: String = "网络设置",
    // Sources
    val sources: String = "来源",
    val addSource: String = "添加来源",
    val sourceUnread: String = "%d 条未读",
    val sourceChannels: String = "%d 个板块",
    val allRead: String = "全部已读",
    // Home
    val continueReading: String = "继续阅读",
    val unread: String = "未读",
    val activity: String = "动态",
    val discover: String = "发现",
    val seeAll: String = "查看全部",
    val homeEmptyTitle: String = "还没有内容",
    val homeEmptyBody: String = "添加来源后，这里会显示继续阅读、未读和动态。",
    val homeErrorTitle: String = "部分来源加载失败",
    val homeRetry: String = "重试",
    val continueProgress: String = "已读 %d%%",
    val continueResume: String = "继续阅读",
    val unreadSourcesEmpty: String = "所有来源都已读完",
    val activityEmpty: String = "今天还没有新动态",
    val discoverEmpty: String = "还没有可发现的来源",
    val loading: String = "正在加载",
    val loadMore: String = "加载更多",
    // Entries
    val entryUnsupported: String = "无法打开此链接",
    // Reading / routes
    val readingEmptyTitle: String = "选择一篇帖子",
    val readingEmptyBody: String = "从列表打开内容，或按 / 搜索。",
    val threadPlaceholder: String = "帖子内容",
    val channelPlaceholder: String = "板块内容",
    val userProfile: String = "用户主页",
    val composePlaceholder: String = "发帖编辑器",
    val settingsPlaceholder: String = "设置内容",
    val settingsTitle: String = "设置",
    val diagnostics: String = "诊断",
    val toggleRail: String = "显示或隐藏导航栏",
    val toggleSourceColumn: String = "显示或隐藏来源栏",
    val resizeSourceColumn: String = "调整来源栏宽度",
    val paneList: String = "列表",
    val paneReading: String = "阅读",
) {
    fun label(destination: WorkbenchDestination): String = when (destination) {
        WorkbenchDestination.Home -> home
        WorkbenchDestination.Channels -> channels
        WorkbenchDestination.Feed -> feed
        WorkbenchDestination.Library -> library
        WorkbenchDestination.Inbox -> inbox
        WorkbenchDestination.Chat -> chat
    }

    fun unreadCount(count: Int): String = sourceUnread.replace("%d", count.toString())

    fun continueReadingProgress(percent: Int): String =
        continueProgress.replace("%d", percent.coerceIn(0, 100).toString())

    fun searchSubmit(sourceName: String): String = searchSubmitHint.replace("%s", sourceName)

    fun staleLabel(age: String): String = statusStaleLabel.replace("%s", age)

    companion object {
        val Default: WorkbenchStrings = WorkbenchStrings()
    }
}
