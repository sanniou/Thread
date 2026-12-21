package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import ai.saniou.coreui.platform.LocalCustomFontPort
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.settings.AccentScheme
import ai.saniou.thread.domain.model.connectivity.ConnectivityState
import ai.saniou.thread.domain.model.settings.InterfaceDensity
import ai.saniou.thread.domain.model.settings.InterfaceFont
import ai.saniou.thread.domain.model.settings.MotionMode
import ai.saniou.thread.domain.model.settings.NavigationLayout
import ai.saniou.thread.domain.model.settings.NestedTreeDefault
import ai.saniou.thread.domain.model.settings.PostEmojiSize
import ai.saniou.thread.domain.model.settings.ThemeMode
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.NotificationPreferencesRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.feature.settings.LocalWindowTranslucency
import ai.saniou.thread.feature.settings.SettingsAppearanceMapper
import ai.saniou.thread.feature.settings.SettingsDependencies
import ai.saniou.thread.feature.settings.SettingsEvent
import ai.saniou.thread.feature.settings.SettingsExperimental
import ai.saniou.thread.feature.settings.SettingsFeedback
import ai.saniou.thread.feature.settings.SettingsExperimentalStore
import ai.saniou.thread.feature.settings.SettingsState
import ai.saniou.thread.feature.settings.SettingsStore
import ai.saniou.thread.ui.pages.profile.ThreadModerationSupport
import ai.saniou.coreui.design.primitives.threadHovered
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** What the settings page needs; one repository, because appearance is one document. */
class ThreadSettingsDependencies(
    val appearanceRepository: AppearanceRepository,
    val settingsRepository: SettingsRepository,
    val accountRepository: AccountRepository,
    /** Null keeps the action hidden on hosts that do not own that surface. */
    val onOpenLogin: (() -> Unit)? = null,
    val onOpenSources: (() -> Unit)? = null,
    val onOpenProfile: ((String?) -> Unit)? = null,
    val onOpenSearch: (() -> Unit)? = null,
    /**
     * Opens the source site's own account-security surface for [sourceId]. Thread owns no
     * password or second factor, so a null callback — or an account whose source declares no
     * public URL — hides the security rows instead of rendering dead ones.
     */
    val onOpenAccountSecurity: ((sourceId: String) -> Unit)? = null,
    /**
     * Registered source connectors, when the host exposes them. Null omits the 扩展 section
     * entirely; there is no standalone plugin registry to fall back to.
     */
    val sources: List<Source>? = null,
    /**
     * The signed-in account's own review queue, or null when nothing can serve it.
     *
     * The host resolves it through the source capability **and** the profile connector; a null
     * value removes the 举报与审核 section instead of showing a queue that can only fail.
     */
    val moderation: ThreadModerationSupport? = null,
    /** Real offline download queue; null omits the 离线媒体 section. */
    val mediaDownloads: ai.saniou.thread.feature.media.downloads.MediaDownloadQueue? = null,
    /** Per-category notification switches; null keeps the section honest and read-only. */
    val notificationPreferencesRepository: NotificationPreferencesRepository? = null,
    /** Installed version shown in 关于; empty omits the line. */
    val currentVersion: String = "",
    /** Opens the real release-check sheet; null hides the 检查更新 action. */
    val onOpenUpdate: (() -> Unit)? = null,
    /**
     * Mounted Settings logic layer. Null keeps the page on the appearance-only layout
     * (existing tests/previews); a non-null store makes the migrated sections visible
     * and routes every control through the real reducer.
     */
    val settingsStore: SettingsStore? = null,
    /** The port behind [settingsStore]; used by the experimental store and diagnostics. */
    val settingsPort: SettingsDependencies? = null,
    val experimentalStore: SettingsExperimentalStore? = null,
)

private enum class SettingsSection(val label: String, val icon: ThreadIconName) {
    General("通用", ThreadIconName.Settings),
    Appearance("外观", ThreadIconName.Preview),
    Reading("阅读", ThreadIconName.Library),
    Blocks("屏蔽", ThreadIconName.Bookmark),
    Storage("存储", ThreadIconName.Download),
    Backup("备份", ThreadIconName.Clock),
    Network("网络", ThreadIconName.Refresh),
    Navigation("导航", ThreadIconName.Channels),
    Downloads("离线媒体", ThreadIconName.Download),
    Offline("离线模式", ThreadIconName.Info),
    Notifications("通知", ThreadIconName.Notification),
    Shortcuts("快捷键", ThreadIconName.Search),
    Account("账号", ThreadIconName.Chat),
    Moderation("举报与审核", ThreadIconName.Comment),
    Extensions("扩展", ThreadIconName.Channels),
    About("关于", ThreadIconName.Info),
}

/** Sections that only exist when the Settings logic layer is mounted. */
private val MIGRATED_SECTIONS = setOf(
    SettingsSection.Blocks,
    SettingsSection.Storage,
    SettingsSection.Backup,
    SettingsSection.Network,
    SettingsSection.Navigation,
)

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
    /** Live probe state; null keeps 离线模式 honest about having no probe. */
    connectivityState: ConnectivityState? = null,
    onRetryConnectivity: () -> Unit = {},
    /**
     * Outbound-link opener supplied by the host (the workspace link policy). Null falls
     * back to the platform handler directly, which is what page-level tests use.
     */
    onOpenUri: ((String) -> Unit)? = null,
    /** One-shot request to land on a section (from another surface); id restarts the effect. */
    sectionRequest: Pair<String, Int>? = null,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    val stored by dependencies.appearanceRepository.observe()
        .collectAsState(initial = AppearancePreferences())
    var section by remember { mutableStateOf(SettingsSection.Appearance) }
    // The review section exists only where the account can really read its queue. The active
    // section falls back to 外观 so a source that lost the capability mid-session never leaves
    // the detail pane on an entry the index no longer lists.
    val moderation = dependencies.moderation
    // Keyed on stable section flags, not on a freshly built list: a source catalog flow
    // re-emits a structurally equal list on every unrelated settings write, and the old key
    // churned the section list (and the nav's identity) on each one.
    val sourceIdsKey = dependencies.sources?.map { it.id }?.sorted()?.joinToString("|")
    val hasDownloads = dependencies.mediaDownloads != null
    val hasLogicLayer = dependencies.settingsStore != null
    val visibleSections = remember(moderation, sourceIdsKey, hasDownloads, hasLogicLayer) {
        SettingsSection.entries.filter { entry ->
            val migrated = entry in MIGRATED_SECTIONS
            (entry != SettingsSection.Moderation || moderation != null) &&
                (entry != SettingsSection.Extensions || sourceIdsKey != null) &&
                (entry != SettingsSection.Downloads || hasDownloads) &&
                (!migrated || hasLogicLayer)
        }
    }
    val activeSection = section.takeIf { it in visibleSections } ?: SettingsSection.Appearance
    LaunchedEffect(sectionRequest) {
        val target = when (sectionRequest?.first) {
            "backup", "sync", "conflict" -> SettingsSection.Backup
            "offline" -> SettingsSection.Offline
            "storage" -> SettingsSection.Storage
            "downloads" -> SettingsSection.Downloads
            "extensions" -> SettingsSection.Extensions
            else -> null
        }
        if (target != null && target in visibleSections) section = target
    }

    val emptySettings = remember { MutableStateFlow(SettingsState()) }
    val settingsState by (dependencies.settingsStore?.state ?: emptySettings).collectAsState()
    val emptyExperimental = remember { MutableStateFlow(SettingsExperimental()) }
    val experimentalState by (dependencies.experimentalStore?.state ?: emptyExperimental)
        .collectAsState()
    val uriHandler = LocalUriHandler.current
    val openUri: (String) -> Unit = { url ->
        val host = onOpenUri
        if (host != null) {
            host(url)
        } else {
            runCatching { uriHandler.openUri(url) }.onFailure { error ->
                dependencies.settingsStore?.dispatch(SettingsEvent.ExternalOpenFailed(error.message))
            }
        }
    }
    var showLicenses by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }

    fun save(next: AppearancePreferences) {
        scope.launch { dependencies.appearanceRepository.save(next) }
    }

    // Switching section starts at the top; the panel is a single scroll container, so
    // without this a long 外观 scroll would carry over into 关于.
    val scrollState = rememberScrollState()
    LaunchedEffect(activeSection) { scrollState.scrollTo(0) }

    Box(modifier = modifier.fillMaxSize()) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // The 232dp rail leaves almost nothing for the panel in a narrow window; below the
        // contract's two-pane breakpoint the index becomes a horizontal tab strip.
        val compact = maxWidth < 720.dp
        if (compact) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = spacing.s12, vertical = spacing.s8),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    visibleSections.forEach { entry ->
                        SettingsNavRow(
                            section = entry,
                            selected = activeSection == entry,
                            onClick = { section = entry },
                            modifier = Modifier.widthIn(min = 44.dp),
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
                SettingsPanelContent(
                    activeSection = activeSection,
                    stored = stored,
                    save = ::save,
                    dependencies = dependencies,
                    settingsState = settingsState,
                    experimentalState = experimentalState,
                    onSettingsEvent = dependencies.settingsStore?.let { store -> store::dispatch },
                    onOpenUri = openUri,
                    onOpenLicenses = { showLicenses = true },
                    onOpenDiagnostics = { showDiagnostics = true },
                    connectivityState = connectivityState,
                    onRetryConnectivity = onRetryConnectivity,
                    moderation = moderation,
                    scrollState = scrollState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        } else {
            Row(modifier = Modifier.fillMaxSize()) {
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
                    visibleSections.forEach { entry ->
                        SettingsNavRow(
                            section = entry,
                            selected = activeSection == entry,
                            onClick = { section = entry },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Box(Modifier.fillMaxHeight().width(1.dp).background(colors.hairline))
                SettingsPanelContent(
                    activeSection = activeSection,
                    stored = stored,
                    save = ::save,
                    dependencies = dependencies,
                    settingsState = settingsState,
                    experimentalState = experimentalState,
                    onSettingsEvent = dependencies.settingsStore?.let { store -> store::dispatch },
                    onOpenUri = openUri,
                    onOpenLicenses = { showLicenses = true },
                    onOpenDiagnostics = { showDiagnostics = true },
                    connectivityState = connectivityState,
                    onRetryConnectivity = onRetryConnectivity,
                    moderation = moderation,
                    scrollState = scrollState,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
    if (dependencies.settingsStore != null) {
        SettingsMaintenanceDialogs(
            state = settingsState,
            onEvent = dependencies.settingsStore::dispatch,
        )
    }
    if (showLicenses) {
        SettingsLicensesSheet(
            onOpen = openUri,
            onDismiss = { showLicenses = false },
        )
    }
    if (showDiagnostics) {
        val about = ai.saniou.thread.feature.settings.SettingsAbout(
            version = dependencies.currentVersion.ifBlank {
                ai.saniou.thread.feature.settings.SettingsAbout.Default.version
            },
        )
        val lines = diagnosticsLines(settingsState, about)
        SettingsDiagnosticsSheet(
            lines = lines,
            canCopyText = dependencies.settingsPort?.canCopyText == true,
            onCopy = {
                dependencies.settingsStore?.dispatch(
                    SettingsEvent.CopyTextRequested(diagnosticsText(lines)),
                )
            },
            onDismiss = { showDiagnostics = false },
        )
    }
    }
}

/**
 * The right-hand panel of one settings section, shared by the rail and compact layouts so
 * the two can never drift apart.
 */
@Composable
private fun SettingsPanelContent(
    activeSection: SettingsSection,
    stored: AppearancePreferences,
    save: (AppearancePreferences) -> Unit,
    dependencies: ThreadSettingsDependencies,
    settingsState: SettingsState,
    experimentalState: SettingsExperimental,
    onSettingsEvent: ((SettingsEvent) -> Unit)?,
    onOpenUri: (String) -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    connectivityState: ConnectivityState?,
    onRetryConnectivity: () -> Unit,
    moderation: ThreadModerationSupport?,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    Box(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(horizontal = spacing.s24, vertical = spacing.s20),
    ) {
        Column(
            // `widthIn` before `fillMaxWidth`, or the fill pins the width to the pane
            // and the 720dp cap never applies — the same reversed-order bug that made
            // the poll card stretch.
            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.s20),
        ) {
            when (activeSection) {
                SettingsSection.Appearance -> AppearancePanel(
                    prefs = stored,
                    save = save,
                    settingsState = if (dependencies.settingsStore != null) settingsState else null,
                    onSettingsEvent = onSettingsEvent,
                )
                SettingsSection.General -> GeneralPanel(stored, save)
                SettingsSection.Reading -> ReadingPanel(stored, save)
                SettingsSection.Blocks -> SettingsBlockPanel(
                    block = settingsState.block,
                    enabled = settingsState.controlsEnabled,
                    onEvent = onSettingsEvent ?: {},
                )
                SettingsSection.Storage -> SettingsStoragePanel(
                    storage = settingsState.storage,
                    onEvent = onSettingsEvent ?: {},
                )
                SettingsSection.Backup -> SettingsBackupPanel(
                    backup = settingsState.backup,
                    onEvent = onSettingsEvent ?: {},
                )
                SettingsSection.Network -> SettingsNetworkPanel(
                    network = settingsState.network,
                    cdn = settingsState.cdn,
                    diagnostics = settingsState.diagnostics,
                    consent = settingsState.consent,
                    sources = settingsState.sources,
                    canCopyText = dependencies.settingsPort?.canCopyText == true,
                    onEvent = onSettingsEvent ?: {},
                )
                SettingsSection.Navigation -> SettingsNavigationPanel(
                    stored = stored,
                    onEvent = onSettingsEvent,
                    repository = dependencies.appearanceRepository,
                )
                SettingsSection.Downloads -> dependencies.mediaDownloads?.let { queue ->
                    DownloadsPanel(queue)
                } ?: EmptyHint("当前宿主没有接入下载队列")
                SettingsSection.Notifications -> dependencies.notificationPreferencesRepository?.let { repository ->
                    NotificationsPanel(repository)
                } ?: Column(verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s20)) {
                    // The section keeps its name even with nothing installed: an
                    // untitled hint would leave the reader unsure what is missing.
                    PanelTitle("通知设置", "选择哪些提醒、以什么方式送达")
                    EmptyHint("当前宿主没有接入通知偏好存储")
                }
                SettingsSection.Offline -> OfflinePanel(
                    state = connectivityState,
                    onRetry = onRetryConnectivity,
                )
                SettingsSection.Shortcuts -> ShortcutSettingsSection(
                    overrides = stored.shortcutOverrides,
                    repository = dependencies.appearanceRepository,
                )
                SettingsSection.Account -> AccountPanel(dependencies)
                SettingsSection.Moderation -> moderation?.let { support ->
                    ModerationPanel(support = support)
                }
                SettingsSection.Extensions -> ExtensionsPanel(dependencies.sources.orEmpty())
                SettingsSection.About -> ThreadAboutPanel(
                    currentVersion = dependencies.currentVersion,
                    onCheckUpdate = dependencies.onOpenUpdate,
                    onOpenUri = { url ->
                        onOpenUri(url)
                    },
                    onOpenLicenses = onOpenLicenses,
                    onOpenDiagnostics = onOpenDiagnostics,
                    experimentalStore = dependencies.experimentalStore,
                    experimental = experimentalState,
                )
            }
        }
    }
}

@Composable
private fun SettingsNavRow(
    section: SettingsSection,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val background by animateColorAsState(
        targetValue = when {
            selected -> colors.accentSoft
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        },
        animationSpec = ThreadTheme.motion.tweenSpec(
            ThreadTheme.motion.feedbackMs,
            ThreadTheme.motion.easeOut,
        ),
        label = "settings-nav-background",
    )
    Row(
        modifier = modifier
            .heightIn(min = ThreadLayout.minTouchTarget)
            .clip(RoundedCornerShape(ThreadTheme.radius.md))
            .background(background)
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { this.selected = selected }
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
            maxLines = 1,
        )
    }
}

@Composable
internal fun PanelTitle(title: String, subtitle: String? = null) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BasicText(title, style = typography.title.copy(color = colors.ink))
        subtitle?.let { BasicText(it, style = typography.meta.copy(color = colors.inkMuted)) }
    }
}

@Composable
internal fun SectionLabel(text: String) {
    BasicText(
        text,
        style = ThreadTheme.typography.bodyStrong.copy(color = ThreadTheme.colors.inkSecondary),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearancePanel(
    prefs: AppearancePreferences,
    save: (AppearancePreferences) -> Unit,
    settingsState: SettingsState?,
    onSettingsEvent: ((SettingsEvent) -> Unit)?,
) {
    val spacing = ThreadTheme.spacing
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val scope = rememberCoroutineScope()
    val fontPort = LocalCustomFontPort.current
    var fontNotice by remember { mutableStateOf<String?>(null) }
    var pickingFont by remember { mutableStateOf(false) }
    // Startup re-validation: a path whose file was deleted/corrupted falls back to the
    // stock stack in ThreadApp; the panel states that instead of leaving 自定义 selected.
    val customFontUnreadable = remember(prefs.fontFamily, prefs.customFontPath, fontPort) {
        prefs.fontFamily == InterfaceFont.CUSTOM &&
            prefs.customFontPath?.takeIf(String::isNotBlank)?.let { path ->
                fontPort == null || fontPort.resolve(path) == null
            } == true
    }
    PanelTitle("外观设置", "主题、字号与动效；改动立即生效")
    SectionLabel("主题")
    // Four cards, one per persisted ThemeMode value; the labels name what the app really
    // paints for each. 跟随系统 shows both palettes because it resolves to one of them.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        ThemeCard(
            label = "跟随系统",
            primary = ThreadThemeMode.Paper,
            secondary = ThreadThemeMode.Graphite,
            selected = prefs.themeMode == ThemeMode.SYSTEM,
        ) {
            save(prefs.copy(themeMode = ThemeMode.SYSTEM))
        }
        ThemeCard(
            label = "浅色",
            primary = ThreadThemeMode.Paper,
            selected = prefs.themeMode == ThemeMode.LIGHT,
        ) {
            save(prefs.copy(themeMode = ThemeMode.LIGHT))
        }
        ThemeCard(
            label = "深色",
            primary = ThreadThemeMode.Graphite,
            selected = prefs.themeMode == ThemeMode.DARK,
        ) {
            save(prefs.copy(themeMode = ThemeMode.DARK))
        }
        ThemeCard(
            label = "山海",
            primary = ThreadThemeMode.Aurora,
            selected = prefs.themeMode == ThemeMode.AMOLED,
        ) {
            save(prefs.copy(themeMode = ThemeMode.AMOLED))
        }
    }

    SectionLabel("强调色")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        AccentScheme.entries.forEach { accent ->
            ThreadChip(
                label = accentSchemeLabel(accent),
                selected = prefs.accent == accent,
                onClick = { save(prefs.copy(accent = accent)) },
            )
        }
    }

    SectionLabel("字体")
    ValuedTabs(
        items = listOf(
            "系统" to InterfaceFont.SYSTEM,
            "衬线" to InterfaceFont.SERIF,
            "等宽" to InterfaceFont.MONO,
        ),
        selected = prefs.fontFamily,
        onSelect = { font ->
            fontNotice = null
            save(prefs.copy(fontFamily = font, customFontPath = null, customFontName = null))
        },
    )
    if (fontPort != null && fontPort.isSupported()) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            ThreadButton(
                text = if (pickingFont) "正在读取…" else "导入字体文件",
                size = ThreadButtonSize.Small,
                variant = ThreadButtonVariant.Secondary,
                enabled = !pickingFont,
                onClick = {
                    pickingFont = true
                    scope.launch {
                        runCatching { fontPort.pick().getOrThrow() }.fold(
                            onSuccess = { choice ->
                                if (choice == null) {
                                    fontNotice = "已取消导入"
                                } else {
                                    save(
                                        prefs.copy(
                                            fontFamily = InterfaceFont.CUSTOM,
                                            customFontPath = choice.path,
                                            customFontName = choice.displayName,
                                        ),
                                    )
                                    fontNotice = "已导入 ${choice.displayName}"
                                }
                            },
                            onFailure = { error ->
                                fontNotice = error.message?.takeIf(String::isNotBlank)
                                    ?: "无法读取所选字体文件"
                            },
                        )
                        pickingFont = false
                    }
                },
            )
            if (prefs.fontFamily == InterfaceFont.CUSTOM) {
                ThreadButton(
                    text = "恢复系统字体",
                    size = ThreadButtonSize.Small,
                    variant = ThreadButtonVariant.Ghost,
                    onClick = {
                        fontNotice = null
                        save(
                            prefs.copy(
                                fontFamily = InterfaceFont.SYSTEM,
                                customFontPath = null,
                                customFontName = null,
                            ),
                        )
                    },
                )
            }
        }
        if (prefs.fontFamily == InterfaceFont.CUSTOM) {
            BasicText(
                "当前：${prefs.customFontName ?: prefs.customFontPath ?: "未选择文件"}",
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
        if (customFontUnreadable) {
            BasicText(
                "字体文件无法读取，已回退系统字体；请重新导入或恢复默认",
                style = typography.meta.copy(color = colors.danger),
            )
        }
        fontNotice?.let {
            BasicText(it, style = typography.meta.copy(color = colors.inkSecondary))
        }
    }

    SectionLabel("字体大小")
    ValuedTabs(
        items = listOf("A 小" to 0.9f, "A 标准" to 1f, "A 大" to 1.15f, "A 特大" to 1.3f),
        selected = prefs.fontScale,
        onSelect = { save(prefs.copy(fontScale = it)) },
    )

    SectionLabel("阅读宽度")
    // Drag updates the thumb at pointer rate and persists once on release; saving every
    // pointer sample used to write the preference repository dozens of times per drag.
    var widthDraft by remember(prefs.readerWidthDp) { mutableStateOf(prefs.readerWidthDp) }
    ReadingWidthSlider(
        value = widthDraft,
        onValueChange = { widthDraft = it },
        onValueChangeFinished = {
            if (widthDraft != prefs.readerWidthDp) save(prefs.copy(readerWidthDp = widthDraft))
        },
    )

    SectionLabel("动态效果")
    ToggleRow(
        title = "减少动效",
        description = "开启后页面切换与悬停反馈立即完成",
        checked = prefs.motionMode == MotionMode.REDUCED,
        onCheckedChange = { on -> save(prefs.copy(motionMode = if (on) MotionMode.REDUCED else MotionMode.SYSTEM)) },
    )
    ToggleRow(
        title = "自动加载更多",
        description = "展开楼中楼时自动取下一页",
        checked = prefs.nestedTreeAutoLoad,
        onCheckedChange = { on -> save(prefs.copy(nestedTreeAutoLoad = on)) },
    )
    ToggleRow(
        title = "视频",
        description = "关闭后正文与信息流不自动播放视频",
        checked = prefs.showPostVideo,
        onCheckedChange = { on -> save(prefs.copy(showPostVideo = on)) },
    )
    ToggleRow(
        title = "链接预览",
        description = "关闭后帖子里的外部链接只显示文本",
        checked = prefs.showLinkPreviews,
        onCheckedChange = { on -> save(prefs.copy(showLinkPreviews = on)) },
    )
    ToggleRow(
        title = "树形话题默认展开",
        description = "打开楼中楼时默认展开第一层回复",
        checked = prefs.nestedTreeDefault == NestedTreeDefault.EXPANDED,
        onCheckedChange = { on ->
            save(
                prefs.copy(
                    nestedTreeDefault = if (on) NestedTreeDefault.EXPANDED else NestedTreeDefault.COLLAPSED,
                ),
            )
        },
    )

    SectionLabel("表情大小")
    ValuedTabs(
        items = listOf(
            "小" to PostEmojiSize.SMALL,
            "标准" to PostEmojiSize.NORMAL,
            "大" to PostEmojiSize.LARGE,
        ),
        selected = prefs.postEmojiSize,
        onSelect = { save(prefs.copy(postEmojiSize = it)) },
    )

    val translucency = LocalWindowTranslucency.current
    if (translucency != null) {
        SectionLabel("窗口不透明度")
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                "${prefs.windowOpacityPercent}%",
                style = typography.tabular(typography.body).copy(color = colors.ink),
            )
            ThreadButton(
                text = "−",
                onClick = {
                    if (onSettingsEvent != null) {
                        onSettingsEvent(SettingsEvent.WindowOpacityStep(-1))
                    } else {
                        save(
                            prefs.copy(
                                windowOpacityPercent = SettingsAppearanceMapper.stepWindowOpacityPercent(
                                    prefs.windowOpacityPercent,
                                    -1,
                                ),
                            ),
                        )
                    }
                },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = prefs.windowOpacityPercent > 70,
                contentDescription = "降低窗口不透明度",
            )
            ThreadButton(
                text = "+",
                onClick = {
                    if (onSettingsEvent != null) {
                        onSettingsEvent(SettingsEvent.WindowOpacityStep(1))
                    } else {
                        save(
                            prefs.copy(
                                windowOpacityPercent = SettingsAppearanceMapper.stepWindowOpacityPercent(
                                    prefs.windowOpacityPercent,
                                    1,
                                ),
                            ),
                        )
                    }
                },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = prefs.windowOpacityPercent < 100,
                contentDescription = "提高窗口不透明度",
            )
        }
        BasicText(
            "窗口透明度由平台窗口应用；平台拒绝时内容层按同一比例向背景混合。",
            style = typography.meta.copy(color = colors.inkMuted),
        )
    }

    if (settingsState != null && onSettingsEvent != null) {
        SectionLabel("恢复")
        SettingsActionRow(
            title = "恢复默认配置",
            summary = "恢复外观、阅读与网络传输设置；账号、来源、收藏、历史、草稿、屏蔽规则与 WebDAV 凭据都保留。",
        ) {
            ThreadButton(
                text = "恢复默认",
                onClick = { onSettingsEvent(SettingsEvent.RequestReset) },
                variant = ThreadButtonVariant.Danger,
                size = ThreadButtonSize.Small,
                enabled = !settingsState.saving,
                modifier = Modifier.testTag("settings-reset-open"),
            )
        }
    }
    if (settingsState?.feedback != null) {
        SettingsInlineBanner(
            message = when (val feedback = settingsState.feedback) {
                SettingsFeedback.Saved -> "设置已保存"
                SettingsFeedback.Reset -> "已恢复默认配置"
                is SettingsFeedback.Failed -> feedback.message
            },
            isError = settingsState.feedback.isError,
            onDismiss = { onSettingsEvent?.invoke(SettingsEvent.DismissFeedback) },
            modifier = Modifier.testTag("settings-appearance-feedback"),
        )
    }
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
    ToggleRow(
        title = "剪贴板链接提示",
        description = "启动或切回窗口时提示剪贴板中的链接",
        checked = prefs.clipboardIntakeEnabled,
        onCheckedChange = { on -> save(prefs.copy(clipboardIntakeEnabled = on)) },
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

private fun accentSchemeLabel(accent: AccentScheme): String = when (accent) {
    AccentScheme.INDIGO -> "青金"
    AccentScheme.TEAL -> "青"
    AccentScheme.GREEN -> "绿"
    AccentScheme.AMBER -> "琥珀"
    AccentScheme.ROSE -> "玫红"
    AccentScheme.VIOLET -> "紫"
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
internal fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val background by animateColorAsState(
        targetValue = if (hovered) colors.surfaceSunken else Color.Transparent,
        animationSpec = ThreadTheme.motion.tweenSpec(
            ThreadTheme.motion.feedbackMs,
            ThreadTheme.motion.easeOut,
        ),
        label = "settings-toggle-row-background",
    )
    // One toggleable target for the whole row: the switch is its visual, not a second
    // nested clickable (which used to double-fire and had no Role.Switch semantics).
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadLayout.minTouchTarget)
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .background(background)
            .hoverable(interactionSource = interaction)
            .toggleable(
                value = checked,
                interactionSource = interaction,
                indication = null,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(title, style = typography.body.copy(color = colors.ink))
            BasicText(description, style = typography.meta.copy(color = colors.inkMuted))
        }
        ThreadSwitch(checked = checked)
    }
}

/** 40×22 胶囊开关；Track/Thumb 都用 token，不引入第二套控件。 */
@Composable
private fun ThreadSwitch(checked: Boolean) {
    val colors = ThreadTheme.colors
    val motion = ThreadTheme.motion
    val track by animateColorAsState(
        targetValue = if (checked) colors.accent else colors.hairline,
        animationSpec = motion.tweenSpec(motion.standardMs, motion.easeOutCubic),
        label = "settings-switch-track",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 2.dp,
        animationSpec = motion.tweenSpec(motion.standardMs, motion.easeOutCubic),
        label = "settings-switch-thumb",
    )
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 22.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(track),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .offset(x = thumbOffset)
                .size(18.dp)
                .clip(CircleShape)
                .background(colors.surfaceRaised),
        )
    }
}
