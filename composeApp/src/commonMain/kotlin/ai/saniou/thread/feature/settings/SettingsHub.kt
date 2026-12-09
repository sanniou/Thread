package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.invites.InvitesDependencies
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * The Settings hub: grouped sections with a searchable index and a desktop
 * master–detail split.
 *
 * The index is data ([SettingsSectionId] + [SettingsCatalog]), not a copy of the
 * composables, so search can name a row the page really renders. Selecting a section
 * swaps the detail pane; on a narrow window the index drills down with a back row.
 * Keyboard focus and scroll stay per-section because only one body is composed.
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

/* ------------------------------------------------------------------------- */
/* Index pane                                                                */
/* ------------------------------------------------------------------------- */

private const val HUB_INDEX_TAG = "settings-hub-index"

@Composable
internal fun SettingsIndexPane(
    hub: SettingsHub,
    selected: SettingsSectionId?,
    onEvent: (SettingsEvent) -> Unit,
    wide: Boolean,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(ThreadTheme.colors.surfaceRaised)
            .testTag(HUB_INDEX_TAG),
    ) {
        ThreadSearchField(
            value = hub.query,
            onValueChange = { onEvent(SettingsHubEvent.QueryChanged(it)) },
            placeholder = "搜索设置",
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s3, vertical = spacing.s3)
                .testTag("settings-hub-search"),
            clearContentDescription = "清除搜索",
            fieldModifier = Modifier.testTag("settings-hub-search-input"),
        )
        val listModifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
        Column(modifier = listModifier) {
            if (hub.isSearching) {
                val results = hub.results
                if (results.isEmpty()) {
                    Text(
                        text = "没有匹配的设置",
                        style = ThreadTheme.typography.meta,
                        color = ThreadTheme.colors.inkMuted,
                        modifier = Modifier
                            .padding(horizontal = spacing.s5, vertical = spacing.s4)
                            .testTag("settings-hub-empty"),
                    )
                } else {
                    results.forEach { result ->
                        ThreadListRow(
                            title = result.title,
                            meta = result.section.title,
                            onClick = { onEvent(SettingsHubEvent.SectionSelected(result.section)) },
                            modifier = Modifier.testTag(
                                "settings-hub-result-${result.section.name}-${result.title}",
                            ),
                        )
                    }
                }
            } else {
                SettingsSectionId.entries.forEach { section ->
                    ThreadListRow(
                        title = section.title,
                        meta = section.summary,
                        onClick = { onEvent(SettingsHubEvent.SectionSelected(section)) },
                        selected = selected == section,
                        modifier = Modifier.testTag("settings-hub-section-${section.name}"),
                    )
                }
            }
        }
        if (wide) {
            Text(
                text = "搜索会定位到分组；分组内只显示该组设置。",
                style = ThreadTheme.typography.meta,
                color = ThreadTheme.colors.inkMuted,
                modifier = Modifier.padding(spacing.s4),
            )
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Detail pane                                                               */
/* ------------------------------------------------------------------------- */

@Composable
internal fun SettingsSectionContent(
    section: SettingsSectionId,
    state: SettingsState,
    onEvent: (SettingsEvent) -> Unit,
    about: SettingsAbout,
    invites: InvitesDependencies?,
    inviteSourceId: String?,
    onOpenUrl: (String) -> Unit,
    onOpenInvites: () -> Unit,
    onOpenShortcuts: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onCheckUpdate: () -> Unit = {},
    canCheckUpdate: Boolean = false,
    experimental: SettingsExperimental = SettingsExperimental(),
    onExperimentalEvent: (SettingsExperimentalEvent) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val window = ThreadTheme.window
    val enabled = state.controlsEnabled
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = spacing.s3),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = window.panes.readingContentMax),
        ) {
            when (section) {
                SettingsSectionId.Appearance -> AppearanceSection(state, onEvent, enabled)
                SettingsSectionId.Navigation -> SettingsNavigationSection(
                    state = state,
                    onEvent = onEvent,
                    enabled = enabled,
                )

                SettingsSectionId.Reading -> ReadingSection(state, onEvent, enabled)
                SettingsSectionId.Blocks -> Column {
                    SettingsBlockSection(
                        block = state.block,
                        enabled = enabled,
                        onEvent = onEvent,
                    )
                }

                SettingsSectionId.Storage -> SettingsStorageSection(
                    storage = state.storage,
                    onEvent = onEvent,
                    modifier = Modifier.testTag("settings-storage"),
                )

                SettingsSectionId.Backup -> SettingsBackupSection(
                    backup = state.backup,
                    onEvent = onEvent,
                    modifier = Modifier.testTag("settings-backup"),
                )

                SettingsSectionId.Network -> SettingsNetworkSection(
                    network = state.network,
                    onEvent = onEvent,
                    modifier = Modifier.testTag("settings-network"),
                    cdn = state.cdn,
                    diagnostics = state.diagnostics,
                    sources = state.sources,
                    canCopyText = state.backup.canCopyText,
                    consent = state.consent,
                )

                SettingsSectionId.Account -> {
                    if (inviteSourceId != null && invites != null) {
                        SettingsActionRow(
                            title = "邀请链接",
                            summary = "查看待接受的邀请，创建公开或邮件邀请，并复制或撤销链接",
                            enabled = enabled,
                        ) {
                            ThreadButton(
                                onClick = onOpenInvites,
                                text = "管理",
                                variant = ThreadButtonVariant.Secondary,
                                size = ThreadButtonSize.Compact,
                                contentDescription = "管理邀请链接",
                                modifier = Modifier.testTag("settings-invites-open"),
                            )
                        }
                    } else {
                        SettingsUnavailableNote(
                            "当前来源没有公开的邀请接口，或尚未登录。",
                            testTag = "settings-invites-unavailable",
                        )
                    }
                }

                SettingsSectionId.Sources -> Column {
                    SettingsSources(
                        state = state,
                        modifier = Modifier.testTag("settings-sources"),
                    )
                }

                SettingsSectionId.About -> SettingsAboutContent(
                    about = about,
                    onOpen = onOpenUrl,
                    onOpenShortcuts = onOpenShortcuts,
                    onOpenLicenses = onOpenLicenses,
                    onOpenDiagnostics = onOpenDiagnostics,
                    onOpenNetwork = {
                        onEvent(SettingsHubEvent.SectionSelected(SettingsSectionId.Network))
                    },
                    onCheckUpdate = onCheckUpdate,
                    canCheckUpdate = canCheckUpdate,
                    experimental = experimental,
                    onExperimentalEvent = onExperimentalEvent,
                    modifier = Modifier.testTag("settings-about"),
                )
            }
        }
        Spacer(Modifier.height(spacing.s6))
    }
}

@Composable
private fun SettingsUnavailableNote(text: String, testTag: String) {
    Text(
        text = text,
        style = ThreadTheme.typography.meta,
        color = ThreadTheme.colors.inkMuted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ThreadTheme.spacing.s5, vertical = ThreadTheme.spacing.s4)
            .testTag(testTag),
    )
}
