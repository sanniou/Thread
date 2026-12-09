package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.InterfaceDensity
import ai.saniou.thread.domain.model.settings.MotionMode
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.repository.saveValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** What the settings page needs; one repository, because appearance is one document. */
class ThreadSettingsDependencies(
    val appearanceRepository: AppearanceRepository,
    val settingsRepository: SettingsRepository,
    val accountRepository: AccountRepository,
    /** Null keeps the action hidden on hosts that do not own that surface. */
    val onOpenLogin: (() -> Unit)? = null,
    val onOpenSources: (() -> Unit)? = null,
    val onOpenProfile: (() -> Unit)? = null,
    val onOpenSearch: (() -> Unit)? = null,
)

private enum class SettingsSection(val label: String, val icon: ThreadIconName) {
    General("通用", ThreadIconName.Settings),
    Appearance("外观", ThreadIconName.Preview),
    Reading("阅读", ThreadIconName.Library),
    Notifications("通知", ThreadIconName.Inbox),
    Shortcuts("快捷键", ThreadIconName.Search),
    Account("账号", ThreadIconName.Chat),
    About("关于", ThreadIconName.Comment),
}

/**
 * 设置：左侧分节导航 + 右侧面板，和看板一致。
 *
 * Every control writes the real [AppearancePreferences] document; there is no local
 * mirror that would disagree with the next launch. The theme cards preview the four
 * palettes with the same gradients the shell paints.
 */
@Composable
fun ThreadSettingsPage(
    dependencies: ThreadSettingsDependencies,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    val stored by dependencies.appearanceRepository.observe()
        .collectAsState(initial = AppearancePreferences())
    var section by remember { mutableStateOf(SettingsSection.Appearance) }

    fun save(next: AppearancePreferences) {
        scope.launch { dependencies.appearanceRepository.save(next) }
    }

    Row(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .width(232.dp)
                .fillMaxHeight()
                .padding(spacing.s12),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BasicText(
                "设置",
                style = typography.title.copy(color = colors.ink),
                modifier = Modifier.padding(horizontal = spacing.s12, vertical = spacing.s12),
            )
            SettingsSection.entries.forEach { entry ->
                SettingsNavRow(
                    section = entry,
                    selected = section == entry,
                    onClick = { section = entry },
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.s24, vertical = spacing.s20),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(spacing.s20),
            ) {
                when (section) {
                    SettingsSection.Appearance -> AppearancePanel(stored, ::save)
                    SettingsSection.General -> GeneralPanel(stored, ::save)
                    SettingsSection.Reading -> ReadingPanel(stored, ::save)
                    SettingsSection.Notifications -> NoticePanel(dependencies)
                    SettingsSection.Shortcuts -> ShortcutPanel()
                    SettingsSection.Account -> AccountPanel(dependencies)
                    SettingsSection.About -> AboutPanel()
                }
            }
        }
    }
}

@Composable
private fun SettingsNavRow(
    section: SettingsSection,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ThreadTheme.radius.md))
            .background(if (selected) colors.accentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.s12, vertical = spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        ThreadIcon(
            name = section.icon,
            size = 18.dp,
            tint = if (selected) colors.accent else colors.inkSecondary,
        )
        BasicText(
            section.label,
            style = typography.body.copy(
                color = if (selected) colors.accent else colors.ink,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
        )
    }
}

@Composable
private fun PanelTitle(title: String, subtitle: String? = null) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicText(title, style = typography.title.copy(color = colors.ink))
        subtitle?.let { BasicText(it, style = typography.meta.copy(color = colors.inkMuted)) }
    }
}

@Composable
private fun SectionLabel(text: String) {
    BasicText(
        text,
        style = ThreadTheme.typography.bodyStrong.copy(color = ThreadTheme.colors.inkSecondary),
    )
}

@Composable
private fun AppearancePanel(
    prefs: AppearancePreferences,
    save: (AppearancePreferences) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    PanelTitle("外观设置", "主题、字号与动效；改动立即生效")
    SectionLabel("主题")
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s12)) {
        ThemeCard("跟随系统", null, prefs.themeMode == ThemeMode.SYSTEM) {
            save(prefs.copy(themeMode = ThemeMode.SYSTEM))
        }
        ThemeCard("浅色", listOf(Color(0xFFBFD8F5), Color(0xFFEAF2FC), Color(0xFFF7FAFF)), prefs.themeMode == ThemeMode.LIGHT) {
            save(prefs.copy(themeMode = ThemeMode.LIGHT))
        }
        ThemeCard("深色", listOf(Color(0xFF1B2434), Color(0xFF2E3D55), Color(0xFF4E6B8C)), prefs.themeMode == ThemeMode.DARK) {
            save(prefs.copy(themeMode = ThemeMode.DARK))
        }
        ThemeCard("极光", listOf(Color(0xFF10313A), Color(0xFF1E5B63), Color(0xFF7FD6C8)), prefs.themeMode == ThemeMode.AMOLED) {
            save(prefs.copy(themeMode = ThemeMode.AMOLED))
        }
    }

    SectionLabel("字体大小")
    ValuedTabs(
        items = listOf("A 小" to 0.9f, "A 标准" to 1f, "A 大" to 1.15f, "A 特大" to 1.3f),
        selected = prefs.fontScale,
        onSelect = { save(prefs.copy(fontScale = it)) },
    )

    SectionLabel("阅读宽度")
    ReadingWidthSlider(
        value = prefs.readerWidthDp,
        onValueChange = { save(prefs.copy(readerWidthDp = it)) },
    )

    SectionLabel("动态效果")
    ToggleRow(
        title = "开启动态效果",
        description = "关闭后页面切换与悬停反馈立即完成",
        checked = prefs.motionMode == MotionMode.SYSTEM,
        onCheckedChange = { on -> save(prefs.copy(motionMode = if (on) MotionMode.SYSTEM else MotionMode.REDUCED)) },
    )
    ToggleRow(
        title = "自动加载更多",
        description = "展开楼中楼时自动取下一页",
        checked = prefs.nestedTreeAutoLoad,
        onCheckedChange = { on -> save(prefs.copy(nestedTreeAutoLoad = on)) },
    )
}

@Composable
private fun GeneralPanel(prefs: AppearancePreferences, save: (AppearancePreferences) -> Unit) {
    PanelTitle("通用", "密度与界面行为")
    SectionLabel("界面密度")
    ValuedTabs(
        items = InterfaceDensity.entries.map { density ->
            when (density) {
                InterfaceDensity.COMPACT -> "紧凑" to density.ordinal.toFloat()
                InterfaceDensity.COMFORTABLE -> "舒适" to density.ordinal.toFloat()
                InterfaceDensity.SPACIOUS -> "宽松" to density.ordinal.toFloat()
            }
        },
        selected = prefs.density.ordinal.toFloat(),
        onSelect = { index -> save(prefs.copy(density = InterfaceDensity.entries[index.toInt()])) },
    )
    ToggleRow(
        title = "显示帖子图片",
        description = "关闭后正文只显示文字",
        checked = prefs.showPostImages,
        onCheckedChange = { on -> save(prefs.copy(showPostImages = on)) },
    )
}

@Composable
private fun ReadingPanel(prefs: AppearancePreferences, save: (AppearancePreferences) -> Unit) {
    PanelTitle("阅读", "正文排版")
    SectionLabel("行高")
    ValuedTabs(
        items = listOf("紧凑" to 1.45f, "标准" to 1.65f, "宽松" to 1.85f),
        selected = prefs.readerLineHeight,
        onSelect = { save(prefs.copy(readerLineHeight = it)) },
    )
    ToggleRow(
        title = "中英文间距",
        description = "在中文与拉丁字母/数字之间插入细空格",
        checked = prefs.panguSpacing,
        onCheckedChange = { on -> save(prefs.copy(panguSpacing = on)) },
    )
}

@Composable
private fun NoticePanel(dependencies: ThreadSettingsDependencies) {
    PanelTitle("通知", "选择你希望收到的提醒")
    NoticeToggle(dependencies, "notify_reply", "回复我的帖子", "别人回复你发布或参与的主题时提醒", true)
    NoticeToggle(dependencies, "notify_mention", "提及我", "帖子里出现 @我 时提醒", true)
    NoticeToggle(dependencies, "notify_reaction", "收到赞与收藏", "你的帖子被点赞或收藏时提醒", true)
    NoticeToggle(dependencies, "notify_system", "系统通知", "站点公告与账号安全提醒", true)
    NoticeToggle(dependencies, "notify_activity", "活动与提醒", "关注的人发帖、活动开始等", false)
}

@Composable
private fun NoticeToggle(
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
private fun ShortcutPanel() {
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
private fun AccountPanel(dependencies: ThreadSettingsDependencies) {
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
private fun AboutPanel() {
    PanelTitle("关于 Thread", "桌面优先的论坛与阅读工作台")
    EmptyHint("Thread · 草稿预览版。参考项目：TiebaLite（GPLv3）、lightdao、CFluxDo；感谢原作者。")
}

@Composable
private fun EmptyHint(text: String) {
    ThreadSurface(level = ai.saniou.coreui.design.tokens.ThreadSurfaceLevel.Sunken) {
        BasicText(
            text,
            style = ThreadTheme.typography.body.copy(color = ThreadTheme.colors.inkSecondary),
        )
    }
}

@Composable
private fun ThemeCard(
    label: String,
    gradient: List<Color>?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(ThreadTheme.radius.md))
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                .background(
                    if (gradient == null) {
                        Brush.linearGradient(
                            listOf(colors.surfaceRaised, colors.surfaceSunken),
                        )
                    } else {
                        Brush.linearGradient(gradient)
                    },
                )
                .then(
                    if (selected) {
                        Modifier.background(Color.Transparent)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (gradient == null) {
                BasicText(
                    "自动",
                    style = typography.meta.copy(color = colors.inkSecondary),
                )
            } else {
                // Board thumbnails are landscapes; a two-ridge silhouette keeps that
                // read without shipping a photo asset per theme.
                androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                    val sky = Brush.verticalGradient(gradient)
                    drawRect(brush = sky)
                    val far = androidx.compose.ui.graphics.Path().apply {
                        moveTo(0f, size.height * 0.72f)
                        lineTo(size.width * 0.36f, size.height * 0.34f)
                        lineTo(size.width * 0.62f, size.height * 0.72f)
                        close()
                    }
                    drawPath(far, color = gradient.last().copy(alpha = 0.55f))
                    val near = androidx.compose.ui.graphics.Path().apply {
                        moveTo(size.width * 0.28f, size.height)
                        lineTo(size.width * 0.58f, size.height * 0.48f)
                        lineTo(size.width, size.height * 0.86f)
                        lineTo(size.width, size.height)
                        close()
                    }
                    drawPath(near, color = gradient.last().copy(alpha = 0.82f))
                }
            }
        }
        BasicText(
            label,
            style = typography.meta.copy(
                color = if (selected) colors.accent else colors.inkSecondary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
        )
    }
}

@Composable
private fun <T> ValuedTabs(
    items: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    ThreadTabs(
        items = items.map { (label, value) -> ThreadTabItem(value.toString(), label) },
        selectedId = selected.toString(),
        onSelect = { id -> items.firstOrNull { it.second.toString() == id }?.let { onSelect(it.second) } },
        stretch = false,
    )
}

@Composable
private fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(title, style = typography.body.copy(color = colors.ink))
            BasicText(description, style = typography.meta.copy(color = colors.inkMuted))
        }
        ThreadSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 40×22 胶囊开关；Track/Thumb 都用 token，不引入第二套控件。 */
@Composable
private fun ThreadSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = ThreadTheme.colors
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 22.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (checked) colors.accent else colors.hairline)
            .clickable { onCheckedChange(!checked) }
            .padding(2.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(Color.White),
        )
    }
}


/** Board reading-width slider: 560–920dp, with the current value named on the right. */
@Composable
private fun ReadingWidthSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val min = 560f
    val max = 920f
    val clamped = value.coerceIn(min.toInt(), max.toInt())
    val fraction = (clamped - min) / (max - min)
    var trackWidth by remember { mutableStateOf(0) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        BasicText(
            "‹",
            style = typography.body.copy(color = colors.inkMuted),
            modifier = Modifier.clickable { onValueChange((clamped - 40).coerceAtLeast(min.toInt())) },
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .onSizeChanged { trackWidth = it.width }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        if (trackWidth > 0) {
                            val ratio = (change.position.x / trackWidth).coerceIn(0f, 1f)
                            onValueChange((min + ratio * (max - min)).toInt())
                        }
                    }
                }
                .clickable {
                    // A plain click also moves the thumb; there is no invisible dead zone.
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.hairline),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.accent),
            )
            Box(
                modifier = Modifier
                    .offset(x = (trackWidth * fraction).dp.coerceAtMost((trackWidth - 16).dp))
                    .size(16.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.accent),
            )
        }
        BasicText(
            "›",
            style = typography.body.copy(color = colors.inkMuted),
            modifier = Modifier.clickable { onValueChange((clamped + 40).coerceAtMost(max.toInt())) },
        )
        BasicText(
            when {
                clamped <= 640 -> "紧凑"
                clamped >= 860 -> "宽"
                else -> "舒适"
            },
            style = typography.meta.copy(color = colors.inkSecondary),
        )
    }
}
