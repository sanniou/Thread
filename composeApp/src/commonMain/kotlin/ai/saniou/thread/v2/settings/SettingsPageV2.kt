package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.invites.InvitesDependenciesV2
import ai.saniou.thread.v2.invites.InvitesSheetV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.CoroutineScope

private const val SETTINGS_PAGE_TAG = "v2-settings-page"
private const val SETTINGS_INVITES_OPEN_TAG = "settings-invites-open"

/** Theme options in the order the Settings control presents them. */
private val ThemeOptionsV2 = listOf(
    ThreadThemeModeV2.Paper,
    ThreadThemeModeV2.Graphite,
    ThreadThemeModeV2.Amoled,
)

/** Comfortable first: it is the default and the least surprising first choice. */
private val DensityOptionsV2 = listOf(
    ThreadDensityV2.Comfortable,
    ThreadDensityV2.Compact,
    ThreadDensityV2.Spacious,
)

private val MotionOptionsV2 = listOf(false, true)

/**
 * Stateful wrapper used by the shell. A host that already owns a store (the app
 * root does, so the shell can repaint live) passes it in; tests and previews let
 * this composable create one from the fake port.
 */
@Composable
fun SettingsScreenV2(
    dependencies: SettingsDependenciesV2,
    modifier: Modifier = Modifier,
    store: SettingsStoreV2? = null,
    about: SettingsAboutV2 = SettingsAboutV2.Default,
    invites: InvitesDependenciesV2? = null,
    inviteSourceId: String? = null,
) {
    val scope = rememberCoroutineScope()
    val activeStore = store ?: rememberStore(dependencies, scope)
    LaunchedEffect(activeStore) { activeStore.start() }
    // Only the store this composable created is disposed here; the app root owns
    // (and disposes) the shared instance so theme changes outlive the Settings route.
    DisposableEffect(activeStore) {
        onDispose { if (store == null) activeStore.stop() }
    }
    val state by activeStore.state.collectAsState()
    SettingsPageV2(
        state = state,
        onEvent = activeStore::dispatch,
        modifier = modifier,
        about = about,
        invites = invites,
        inviteSourceId = inviteSourceId,
    )
}

@Composable
private fun rememberStore(
    dependencies: SettingsDependenciesV2,
    scope: CoroutineScope,
): SettingsStoreV2 = remember(dependencies, scope) {
    SettingsStoreV2(dependencies = dependencies, scope = scope)
}

/**
 * T10 Settings in the reading pane: Appearance, Reading, Network, Sources and About.
 *
 * Stateless by design; every control dispatches one [SettingsEventV2] and the
 * store persists it through [SettingsDependenciesV2]. A small inline banner is
 * the only save feedback (the page does not depend on a toast host).
 *
 * The Network section ([SettingsNetworkSectionV2]) owns its own state slice and
 * feedback banner: a failed DoH/CDN write must not repaint the appearance rows.
 */
@Composable
fun SettingsPageV2(
    state: SettingsStateV2,
    onEvent: (SettingsEventV2) -> Unit,
    modifier: Modifier = Modifier,
    about: SettingsAboutV2 = SettingsAboutV2.Default,
    invites: InvitesDependenciesV2? = null,
    inviteSourceId: String? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val window = ThreadThemeV2.window
    val uriHandler = LocalUriHandler.current
    val enabled = state.controlsEnabled
    // Only a source that really exposes invites gets the account entry; a
    // signed-out source is resolved by the host before it passes the id.
    val inviteSource = inviteSourceId?.takeIf { invites?.available(it) == true }
    var invitesOpen by remember { mutableStateOf(false) }
    var shortcutsOpen by remember { mutableStateOf(false) }
    // A sign-out/source switch removes the entry; the open sheet must not survive it.
    LaunchedEffect(inviteSource) {
        if (inviteSource == null) invitesOpen = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(SETTINGS_PAGE_TAG),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            state.feedback?.let { feedback ->
                SettingsFeedbackBannerV2(
                    feedback = feedback,
                    onDismiss = { onEvent(SettingsEventV2.DismissFeedback) },
                    modifier = Modifier.padding(vertical = spacing.s3),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = spacing.s3),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = window.panes.readingContentMax),
                ) {
                    ThreadSectionHeader(title = "外观")
                    SettingsChoiceRowV2(
                        title = "主题",
                        summary = themeSummary(state.themeSelection),
                        options = ThemeOptionsV2,
                        selected = state.themeSelection,
                        label = ::themeLabel,
                        onSelect = { onEvent(SettingsEventV2.ThemeSelected(it)) },
                        enabled = enabled,
                        testTag = "settings-theme",
                    )
                    ThreadDivider(inset = ThreadDividerInset.Start16)
                    SettingsChoiceRowV2(
                        title = "密度",
                        summary = "行高、间距与缩略图一起调整",
                        options = DensityOptionsV2,
                        selected = SettingsAppearanceMapperV2.density(state.preferences.density),
                        label = ::densityLabel,
                        onSelect = { onEvent(SettingsEventV2.DensitySelected(it)) },
                        enabled = enabled,
                        testTag = "settings-density",
                    )
                    ThreadDivider(inset = ThreadDividerInset.Start16)
                    SettingsStepperRowV2(
                        title = "字号",
                        summary = "0.85× – 1.40×，步进 0.05×；2.0 界面文字即时缩放（渲染上限 0.90×–1.15×）",
                        valueText = "${state.fontScalePercent}%",
                        decreaseDescription = "减小字号",
                        increaseDescription = "增大字号",
                        canDecrease = state.fontScalePercent >
                            SettingsAppearanceMapperV2.FONT_SCALE_MIN_PERCENT,
                        canIncrease = state.fontScalePercent <
                            SettingsAppearanceMapperV2.FONT_SCALE_MAX_PERCENT,
                        onDecrease = { onEvent(SettingsEventV2.FontScaleStep(-1)) },
                        onIncrease = { onEvent(SettingsEventV2.FontScaleStep(1)) },
                        enabled = enabled,
                        testTag = "settings-font-scale",
                    )
                    ThreadDivider(inset = ThreadDividerInset.Start16)
                    SettingsChoiceRowV2(
                        title = "减少动效",
                        summary = "开启后动画时长上限 120ms；「系统默认」目前等同关闭",
                        options = MotionOptionsV2,
                        selected = state.appearance.reducedMotion,
                        label = { reduced -> if (reduced) "减少动效" else "系统默认" },
                        onSelect = { onEvent(SettingsEventV2.MotionSelected(it)) },
                        enabled = enabled,
                        testTag = "settings-motion",
                    )
                    ThreadDivider(inset = ThreadDividerInset.Start16)
                    SettingsActionRowV2(
                        title = "恢复默认外观",
                        summary = "主题、密度、字号、动效与阅读排版回到默认值；来源列表不变",
                        enabled = enabled && !state.saving,
                    ) {
                        ThreadButton(
                            onClick = { onEvent(SettingsEventV2.RequestReset) },
                            text = "恢复默认",
                            variant = ThreadButtonVariant.Destructive,
                            size = ThreadButtonSize.Compact,
                            enabled = enabled && !state.saving,
                            modifier = Modifier.testTag("settings-reset"),
                        )
                    }

                    Spacer(Modifier.height(spacing.s6))
                    ThreadSectionHeader(title = "阅读")
                    SettingsStepperRowV2(
                        title = "阅读宽度",
                        summary = "520 – 1080 dp，步进 40 dp",
                        valueText = "${state.readerWidthDp} dp",
                        decreaseDescription = "减小阅读宽度",
                        increaseDescription = "增大阅读宽度",
                        canDecrease = state.readerWidthDp >
                            SettingsAppearanceMapperV2.READER_WIDTH_MIN_DP,
                        canIncrease = state.readerWidthDp <
                            SettingsAppearanceMapperV2.READER_WIDTH_MAX_DP,
                        onDecrease = { onEvent(SettingsEventV2.ReaderWidthStep(-1)) },
                        onIncrease = { onEvent(SettingsEventV2.ReaderWidthStep(1)) },
                        enabled = enabled,
                        testTag = "settings-reader-width",
                    )
                    ThreadDivider(inset = ThreadDividerInset.Start16)
                    SettingsStepperRowV2(
                        title = "行高",
                        summary = "1.20 – 2.20，步进 0.05",
                        valueText = lineHeightLabel(state.readerLineHeightPercent),
                        decreaseDescription = "减小行高",
                        increaseDescription = "增大行高",
                        canDecrease = state.readerLineHeightPercent >
                            SettingsAppearanceMapperV2.READER_LINE_HEIGHT_MIN_PERCENT,
                        canIncrease = state.readerLineHeightPercent <
                            SettingsAppearanceMapperV2.READER_LINE_HEIGHT_MAX_PERCENT,
                        onDecrease = { onEvent(SettingsEventV2.ReaderLineHeightStep(-1)) },
                        onIncrease = { onEvent(SettingsEventV2.ReaderLineHeightStep(1)) },
                        enabled = enabled,
                        testTag = "settings-line-height",
                    )

                    Spacer(Modifier.height(spacing.s6))
                    ThreadSectionHeader(title = "屏蔽规则")
                    SettingsBlockSectionV2(
                        block = state.block,
                        enabled = enabled,
                        onEvent = onEvent,
                    )

                    Spacer(Modifier.height(spacing.s6))
                    ThreadSectionHeader(title = "存储")
                    SettingsStorageSectionV2(
                        storage = state.storage,
                        onEvent = onEvent,
                        modifier = Modifier.testTag("settings-storage"),
                    )

                    Spacer(Modifier.height(spacing.s6))
                    ThreadSectionHeader(title = "备份与恢复")
                    SettingsBackupSectionV2(
                        backup = state.backup,
                        onEvent = onEvent,
                        modifier = Modifier.testTag("settings-backup"),
                    )

                    Spacer(Modifier.height(spacing.s6))
                    ThreadSectionHeader(title = "网络")
                    SettingsNetworkSectionV2(
                        network = state.network,
                        onEvent = onEvent,
                        modifier = Modifier.testTag("settings-network"),
                        cdn = state.cdn,
                        diagnostics = state.diagnostics,
                        sources = state.sources,
                        canCopyText = state.backup.canCopyText,
                    )

                    if (inviteSource != null && invites != null) {
                        Spacer(Modifier.height(spacing.s6))
                        ThreadSectionHeader(title = "账户")
                        SettingsActionRowV2(
                            title = "邀请链接",
                            summary = "查看待接受的邀请，创建公开或邮件邀请，并复制或撤销链接",
                            enabled = enabled,
                        ) {
                            ThreadButton(
                                onClick = { invitesOpen = true },
                                text = "管理",
                                variant = ThreadButtonVariant.Secondary,
                                size = ThreadButtonSize.Compact,
                                contentDescription = "管理邀请链接",
                                modifier = Modifier.testTag(SETTINGS_INVITES_OPEN_TAG),
                            )
                        }
                    }

                    Spacer(Modifier.height(spacing.s6))
                    ThreadSectionHeader(
                        title = "来源",
                        count = if (state.sourcesLoaded) state.sources.size.toString() else null,
                    )
                    SettingsSourcesV2(state = state, modifier = Modifier.testTag("settings-sources"))

                    Spacer(Modifier.height(spacing.s6))
                    ThreadSectionHeader(title = "关于")
                    SettingsAboutV2Content(
                        about = about,
                        onOpen = { url -> runCatching { uriHandler.openUri(url) } },
                        onOpenShortcuts = { shortcutsOpen = true },
                        modifier = Modifier.testTag("settings-about"),
                    )
                    Spacer(Modifier.height(spacing.s6))
                }
            }
        }

        // Destructive confirmations owned by the backup/storage slices.
        SettingsMaintenanceSheetsV2(state = state, onEvent = onEvent)

        if (shortcutsOpen) {
            SettingsShortcutsSheetV2(onDismiss = { shortcutsOpen = false })
        }

        if (invitesOpen && inviteSource != null && invites != null) {
            InvitesSheetV2(
                dependencies = invites,
                sourceId = inviteSource,
                sourceName = state.sources.firstOrNull { it.id == inviteSource }?.name.orEmpty(),
                onDismiss = { invitesOpen = false },
            )
        }

        if (state.showResetConfirm) {
            ThreadSheetScaffold(
                title = "恢复默认外观？",
                subtitle = "只重置外观与阅读偏好",
                onDismiss = { onEvent(SettingsEventV2.CancelReset) },
                dismissContentDescription = "取消恢复默认",
                actions = {
                    ThreadButton(
                        onClick = { onEvent(SettingsEventV2.CancelReset) },
                        text = "取消",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                    ThreadButton(
                        onClick = { onEvent(SettingsEventV2.ConfirmReset) },
                        text = "恢复默认",
                        variant = ThreadButtonVariant.Destructive,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag("settings-reset-confirm"),
                    )
                },
            ) {
                Text(
                    text = "主题、密度、字号、动效、阅读宽度和行高将恢复默认值；来源列表与网络设置不受影响。",
                    style = ThreadThemeV2.typography.uiBody,
                    color = ThreadThemeV2.colors.inkSecondary,
                    modifier = Modifier.padding(
                        horizontal = ThreadThemeV2.spacing.s6,
                        vertical = ThreadThemeV2.spacing.s4,
                    ),
                )
            }
        }
    }
}
