package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.invites.InvitesDependenciesV2
import ai.saniou.thread.v2.invites.InvitesSheetV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope

private const val SETTINGS_PAGE_TAG = "v2-settings-page"
private const val SETTINGS_INVITES_OPEN_TAG = "settings-invites-open"
private const val SEGMENTED_MAX_WIDTH_DP = 360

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
                    ThreadSectionHeader(title = "网络")
                    SettingsNetworkSectionV2(
                        network = state.network,
                        onEvent = onEvent,
                        modifier = Modifier.testTag("settings-network"),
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
                        modifier = Modifier.testTag("settings-about"),
                    )
                    Spacer(Modifier.height(spacing.s6))
                }
            }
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

/* ------------------------------------------------------------------------- */
/* Rows                                                                      */
/* ------------------------------------------------------------------------- */

@Composable
private fun <T> SettingsChoiceRowV2(
    title: String,
    summary: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    enabled: Boolean,
    testTag: String,
) {
    SettingsControlShellV2(title = title, summary = summary) {
        ThreadSegmentedTabs(
            options = options,
            selected = selected,
            onSelect = onSelect,
            label = label,
            enabled = enabled,
            modifier = Modifier
                .widthIn(max = SEGMENTED_MAX_WIDTH_DP.dp)
                .fillMaxWidth()
                .testTag(testTag),
        )
    }
}

@Composable
internal fun SettingsControlShellV2(
    title: String,
    summary: String,
    content: @Composable () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        SettingsLabelV2(title = title, summary = summary)
        content()
    }
}

@Composable
private fun SettingsStepperRowV2(
    title: String,
    summary: String,
    valueText: String,
    decreaseDescription: String,
    increaseDescription: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    enabled: Boolean,
    testTag: String,
) {
    val spacing = ThreadThemeV2.spacing
    val window = ThreadThemeV2.window
    val label: @Composable () -> Unit = {
        SettingsLabelV2(title = title, summary = summary)
    }
    val controls: @Composable () -> Unit = {
        SettingsStepperControlsV2(
            valueText = valueText,
            decreaseDescription = decreaseDescription,
            increaseDescription = increaseDescription,
            canDecrease = canDecrease,
            canIncrease = canIncrease,
            onDecrease = onDecrease,
            onIncrease = onIncrease,
            enabled = enabled,
        )
    }
    if (window.isPhone) {
        // Phone rows put the control under the two-line summary; keeping them
        // side by side squeezes the summary into the value/stepper.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s4)
                .testTag(testTag),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            label()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                controls()
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(start = spacing.s5, end = spacing.s3, top = spacing.s3, bottom = spacing.s3)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                label()
            }
            controls()
        }
    }
}

@Composable
private fun SettingsStepperControlsV2(
    valueText: String,
    decreaseDescription: String,
    increaseDescription: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    enabled: Boolean,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        Text(
            text = valueText,
            style = typography.numeric,
            color = if (enabled) colors.ink else colors.inkDisabled,
            maxLines = 1,
        )
        ThreadIconButton(
            contentDescription = decreaseDescription,
            onClick = onDecrease,
            enabled = enabled && canDecrease,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text(text = "−", style = typography.label, color = LocalContentColor.current)
        }
        ThreadIconButton(
            contentDescription = increaseDescription,
            onClick = onIncrease,
            enabled = enabled && canIncrease,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text(text = "+", style = typography.label, color = LocalContentColor.current)
        }
    }
}

@Composable
private fun SettingsActionRowV2(
    title: String,
    summary: String,
    enabled: Boolean,
    action: @Composable () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SettingsLabelV2(title = title, summary = summary, enabled = enabled)
        }
        action()
    }
}

@Composable
internal fun SettingsLabelV2(
    title: String,
    summary: String,
    enabled: Boolean = true,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
        Text(
            text = title,
            style = typography.uiBody,
            color = if (enabled) colors.ink else colors.inkDisabled,
            maxLines = 1,
        )
        Text(
            text = summary,
            style = typography.meta,
            color = if (enabled) colors.inkMuted else colors.inkDisabled,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Sources and About                                                         */
/* ------------------------------------------------------------------------- */

@Composable
private fun SettingsSourcesV2(
    state: SettingsStateV2,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        when {
            state.sourcesLoading -> SettingsSourceNoteV2("正在读取来源目录…")
            state.sourceError != null -> SettingsSourceNoteV2(
                "来源目录读取失败：${state.sourceError}",
                error = true,
            )

            state.sources.isEmpty() -> SettingsSourceNoteV2("没有已启用的来源")
            else -> state.sources.forEachIndexed { index, source ->
                if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
                SourceSettingRowV2(source)
            }
        }
    }
}

@Composable
private fun SettingsSourceNoteV2(text: String, error: Boolean = false) {
    val colors = ThreadThemeV2.colors
    Text(
        text = text,
        style = ThreadThemeV2.typography.meta,
        color = if (error) colors.danger else colors.inkMuted,
        modifier = Modifier.padding(
            horizontal = ThreadThemeV2.spacing.s5,
            vertical = ThreadThemeV2.spacing.s4,
        ),
    )
}

@Composable
private fun SourceSettingRowV2(source: SourceSettingV2) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = spacing.s5, vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = source.name,
                style = typography.rowTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sourceMetaLine(source),
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ThreadBadge(
            text = if (source.enabled) "已启用" else "未启用",
            tone = if (source.enabled) ThreadBadgeTone.Ok else ThreadBadgeTone.Neutral,
        )
    }
}

private fun sourceMetaLine(source: SourceSettingV2): String = buildList {
    add(source.id)
    if (source.capabilities.isNotEmpty()) {
        add(source.capabilities.joinToString(" · "))
    } else {
        add("无额外能力标记")
    }
}.joinToString(" · ")

@Composable
private fun SettingsAboutV2Content(
    about: SettingsAboutV2,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsAboutRowV2(label = "版本", value = about.version)
        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsAboutRowV2(label = "构建", value = about.build)
        ThreadDivider(inset = ThreadDividerInset.Start16)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadButton(
                onClick = { onOpen(about.sourceUrl) },
                text = "源代码",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onOpen(about.issuesUrl) },
                text = "问题反馈",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
        Text(
            text = "第三方依赖的许可证随各自发布包提供；应用内暂未内置许可证清单。",
            style = typography.meta,
            color = colors.inkMuted,
            modifier = Modifier.padding(
                start = spacing.s5,
                end = spacing.s5,
                bottom = spacing.s4,
            ),
        )
    }
}

@Composable
private fun SettingsAboutRowV2(label: String, value: String) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = spacing.s5, vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Text(
            text = label,
            style = typography.uiBody,
            color = colors.ink,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = typography.numeric,
            color = colors.inkSecondary,
            maxLines = 1,
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Feedback and labels                                                       */
/* ------------------------------------------------------------------------- */

@Composable
private fun SettingsFeedbackBannerV2(
    feedback: SettingsFeedbackV2,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val message = when (feedback) {
        SettingsFeedbackV2.Saved -> "设置已保存"
        SettingsFeedbackV2.Reset -> "已恢复默认外观"
        is SettingsFeedbackV2.Failed -> feedback.message
    }
    SettingsInlineBannerV2(
        message = message,
        isError = feedback.isError,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

/** One 44dp inline banner shared by the appearance and network sections. */
@Composable
internal fun SettingsInlineBannerV2(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(if (isError) colors.dangerSoft else colors.okSoft)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.uiBody,
            color = if (isError) colors.danger else colors.ok,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text(text = "×", style = typography.label, color = LocalContentColor.current)
        }
    }
}

private fun themeLabel(theme: ThreadThemeModeV2): String = when (theme) {
    ThreadThemeModeV2.Paper -> "Paper"
    ThreadThemeModeV2.Graphite -> "Graphite"
    ThreadThemeModeV2.Amoled -> "AMOLED"
}

private fun themeSummary(theme: ThreadThemeModeV2): String = when (theme) {
    ThreadThemeModeV2.Paper -> "暖纸浅色"
    ThreadThemeModeV2.Graphite -> "深灰暗色"
    ThreadThemeModeV2.Amoled ->
        "纯黑省电；重启后仍保持 AMOLED"
}

private fun densityLabel(density: ThreadDensityV2): String = when (density) {
    ThreadDensityV2.Comfortable -> "舒适"
    ThreadDensityV2.Compact -> "紧凑"
    ThreadDensityV2.Spacious -> "宽松"
}

private fun lineHeightLabel(percent: Int): String {
    val whole = percent / 100
    val fraction = (percent % 100).toString().padStart(2, '0')
    return "$whole.$fraction"
}
