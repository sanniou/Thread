package ai.saniou.thread.feature.settings

import androidx.compose.runtime.Immutable

/**
 * The Settings hub: grouped sections with a searchable index and a desktop
 * master–detail split.
 *
 * The index is data ([SettingsSectionId] + [SettingsCatalog]), not a copy of the
 * composables, so search can name a row the page really renders.
 */
enum class SettingsSectionId(val title: String, val summary: String) {
    Appearance("外观", "主题、密度、字号与动效"),
    Navigation("导航", "布局、顺序与快捷键"),
    Reading("阅读", "阅读宽度、正文与楼中楼"),
    Blocks("屏蔽规则", "关键词、用户与显示方式"),
    Storage("存储", "占用测量与清理"),
    Backup("备份与恢复", "导出、导入与 WebDAV"),
    Network("网络", "DoH、代理、图片来源与诊断"),
    Account("账户", "邀请链接"),
    Sources("来源", "已启用的来源目录"),
    About("关于", "版本、许可与诊断"),
}

/** One searchable row: the section that renders it plus the words users look for. */
@Immutable
data class SettingsIndexRow(
    val section: SettingsSectionId,
    val title: String,
    val keywords: List<String> = emptyList(),
)

/** The row-level index the search filters. Titles match the rows the page renders. */
object SettingsCatalog {
    val rows: List<SettingsIndexRow> = listOf(
        SettingsIndexRow(SettingsSectionId.Appearance, "主题", listOf("theme", "深色", "amoled", "跟随系统")),
        SettingsIndexRow(SettingsSectionId.Appearance, "强调色", listOf("accent", "取色", "dynamic color")),
        SettingsIndexRow(SettingsSectionId.Appearance, "字体", listOf("font", "字族", "衬线", "等宽")),
        SettingsIndexRow(SettingsSectionId.Appearance, "密度", listOf("density", "紧凑", "宽松")),
        SettingsIndexRow(SettingsSectionId.Appearance, "字号", listOf("字体大小", "font", "缩放")),
        SettingsIndexRow(SettingsSectionId.Appearance, "减少动效", listOf("动画", "motion")),
        SettingsIndexRow(SettingsSectionId.Appearance, "窗口不透明度", listOf("透明", "translucent", "opacity")),
        SettingsIndexRow(SettingsSectionId.Appearance, "恢复默认外观", listOf("重置")),
        SettingsIndexRow(SettingsSectionId.Navigation, "导航布局", listOf("侧栏", "底部栏", "nav", "layout")),
        SettingsIndexRow(SettingsSectionId.Navigation, "导航顺序", listOf("排序", "reorder", "目的地")),
        SettingsIndexRow(SettingsSectionId.Navigation, "键盘快捷键", listOf("shortcut", "rebind", "按键")),
        SettingsIndexRow(SettingsSectionId.Reading, "阅读宽度", listOf("measure", "行宽")),
        SettingsIndexRow(SettingsSectionId.Reading, "行高", listOf("line height")),
        SettingsIndexRow(SettingsSectionId.Reading, "图片", listOf("图片", "image", "媒体")),
        SettingsIndexRow(SettingsSectionId.Reading, "视频", listOf("视频", "video", "音频")),
        SettingsIndexRow(SettingsSectionId.Reading, "链接预览", listOf("onebox", "link")),
        SettingsIndexRow(SettingsSectionId.Reading, "表情大小", listOf("emoji", "表情")),
        SettingsIndexRow(SettingsSectionId.Reading, "中英文空格", listOf("pangu", "混排")),
        SettingsIndexRow(SettingsSectionId.Reading, "树形话题默认状态", listOf("楼中楼", "展开", "tree")),
        SettingsIndexRow(SettingsSectionId.Reading, "回复自动加载", listOf("楼中楼", "自动", "auto")),
        SettingsIndexRow(SettingsSectionId.Blocks, "屏蔽规则", listOf("block", "关键词", "用户")),
        SettingsIndexRow(SettingsSectionId.Blocks, "屏蔽显示方式", listOf("提示", "隐藏")),
        SettingsIndexRow(SettingsSectionId.Storage, "数据库文件", listOf("占用", "大小")),
        SettingsIndexRow(SettingsSectionId.Storage, "图片缓存", listOf("缓存", "清理")),
        SettingsIndexRow(SettingsSectionId.Storage, "清空浏览历史", listOf("历史")),
        SettingsIndexRow(SettingsSectionId.Storage, "清空草稿", listOf("草稿")),
        SettingsIndexRow(SettingsSectionId.Backup, "导出", listOf("备份", "export")),
        SettingsIndexRow(SettingsSectionId.Backup, "导入", listOf("恢复", "import")),
        SettingsIndexRow(SettingsSectionId.Backup, "WebDAV", listOf("云同步", "网盘")),
        SettingsIndexRow(SettingsSectionId.Network, "DoH", listOf("dns", "加密解析")),
        SettingsIndexRow(SettingsSectionId.Network, "代理", listOf("proxy", "socks", "http")),
        SettingsIndexRow(SettingsSectionId.Network, "图片来源", listOf("cdn", "镜像")),
        SettingsIndexRow(
            SettingsSectionId.Network,
            "第三方服务",
            listOf("consent", "第三方", "隐私", "GitHub", "更新检查"),
        ),
        SettingsIndexRow(SettingsSectionId.Network, "网络诊断", listOf("日志", "请求记录", "健康")),
        SettingsIndexRow(SettingsSectionId.Account, "邀请链接", listOf("invite")),
        SettingsIndexRow(SettingsSectionId.Sources, "来源", listOf("source", "板块")),
        SettingsIndexRow(SettingsSectionId.About, "快捷键", listOf("shortcut", "键盘")),
        SettingsIndexRow(SettingsSectionId.About, "开源许可", listOf("license", "许可证")),
        SettingsIndexRow(SettingsSectionId.About, "诊断信息", listOf("diagnostics", "版本")),
        SettingsIndexRow(SettingsSectionId.About, "版本发布", listOf("更新", "release")),
    )

    /** Case-insensitive substring search over row titles/keywords and section names. */
    fun search(query: String): List<SettingsIndexRow> {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        return rows.filter { row ->
            row.title.lowercase().contains(needle) ||
                row.section.title.lowercase().contains(needle) ||
                row.keywords.any { it.lowercase().contains(needle) }
        }
    }
}

/** Index selection plus the live query; both are page state and live in the reducer. */
@Immutable
data class SettingsHub(
    val query: String = "",
    val selected: SettingsSectionId? = null,
) {
    val isSearching: Boolean
        get() = query.isNotBlank()

    val results: List<SettingsIndexRow>
        get() = SettingsCatalog.search(query)

    /** Wide windows always show a detail pane; narrow ones show the index first. */
    fun detailSection(wide: Boolean): SettingsSectionId? =
        selected ?: if (wide) SettingsSectionId.Appearance else null
}

sealed interface SettingsHubEvent : SettingsEvent {
    data class QueryChanged(val query: String) : SettingsHubEvent
    data class SectionSelected(val section: SettingsSectionId) : SettingsHubEvent
    data object IndexRequested : SettingsHubEvent
}

internal object SettingsHubReducer {

    fun reduce(state: SettingsState, event: SettingsHubEvent): SettingsReduction = when (event) {
        is SettingsHubEvent.QueryChanged -> state.copy(
            hub = state.hub.copy(query = event.query.take(80)),
        ).reduction()

        is SettingsHubEvent.SectionSelected -> state.copy(
            hub = SettingsHub(query = "", selected = event.section),
        ).reduction()

        SettingsHubEvent.IndexRequested -> state.copy(hub = SettingsHub()).reduction()
    }
}
