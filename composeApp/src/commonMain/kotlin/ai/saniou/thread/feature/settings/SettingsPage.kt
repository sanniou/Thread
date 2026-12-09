package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerOrientation
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.invites.InvitesDependencies
import ai.saniou.thread.feature.invites.InvitesSheet
import ai.saniou.thread.feature.update.UpdateDependencies
import ai.saniou.thread.feature.update.UpdateSheetHost
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope

private const val SETTINGS_PAGE_TAG = "thread-settings-page"
private const val SETTINGS_HUB_BACK_TAG = "settings-hub-back"

/**
 * Stateful wrapper used by the shell. A host that already owns a store (the app
 * root does, so the shell can repaint live) passes it in; tests and previews let
 * this composable create one from the fake port.
 */
@Composable
fun SettingsScreen(
    dependencies: SettingsDependencies,
    modifier: Modifier = Modifier,
    store: SettingsStore? = null,
    about: SettingsAbout = SettingsAbout.Default,
    invites: InvitesDependencies? = null,
    inviteSourceId: String? = null,
    update: UpdateDependencies? = null,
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
    // The experimental slice has its own small store: seven taps and two flags do
    // not belong in the appearance store's revision/rollback path.
    val experimentalStore = remember(dependencies, scope) {
        SettingsExperimentalStore(dependencies = dependencies, scope = scope)
    }
    LaunchedEffect(experimentalStore) { experimentalStore.start() }
    DisposableEffect(experimentalStore) {
        onDispose { experimentalStore.stop() }
    }
    val experimental by experimentalStore.state.collectAsState()
    SettingsPage(
        state = state,
        onEvent = activeStore::dispatch,
        experimental = experimental,
        onExperimentalEvent = experimentalStore::dispatch,
        modifier = modifier,
        about = about,
        invites = invites,
        inviteSourceId = inviteSourceId,
        update = update,
    )
}

@Composable
private fun rememberStore(
    dependencies: SettingsDependencies,
    scope: CoroutineScope,
): SettingsStore = remember(dependencies, scope) {
    SettingsStore(dependencies = dependencies, scope = scope)
}

/**
 * T10 Settings: a searchable index plus one section body at a time.
 *
 * Wide windows are a master–detail split (index 300dp + detail); narrow windows show
 * the index first and drill into one section with a back row. The selected section
 * and query live in [SettingsHub] and change only through [SettingsHubReducer],
 * so the page itself is stateless for navigation.
 *
 * Each slice (network, storage, backup, blocks) keeps its own banner: a failed DoH
 * write must not repaint an appearance row.
 */
@Composable
fun SettingsPage(
    state: SettingsState,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
    about: SettingsAbout = SettingsAbout.Default,
    invites: InvitesDependencies? = null,
    inviteSourceId: String? = null,
    update: UpdateDependencies? = null,
    experimental: SettingsExperimental = SettingsExperimental(),
    onExperimentalEvent: (SettingsExperimentalEvent) -> Unit = {},
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val uriHandler = LocalUriHandler.current
    // A host without a browser is a real failure: route the platform's own message to the
    // inline banner instead of wrapping the open in a `runCatching` nobody reads.
    val openExternal: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }.onFailure { error ->
            onEvent(SettingsEvent.ExternalOpenFailed(error.message))
        }
    }
    val enabled = state.controlsEnabled
    // Only a source that really exposes invites gets the account entry; a
    // signed-out source is resolved by the host before it passes the id.
    val inviteSource = inviteSourceId?.takeIf { invites?.available(it) == true }
    var invitesOpen by remember { mutableStateOf(false) }
    var shortcutsOpen by remember { mutableStateOf(false) }
    var licensesOpen by remember { mutableStateOf(false) }
    var diagnosticsOpen by remember { mutableStateOf(false) }
    var updateOpen by remember { mutableStateOf(false) }
    // A sign-out/source switch removes the entry; the open sheet must not survive it.
    LaunchedEffect(inviteSource) {
        if (inviteSource == null) invitesOpen = false
    }
    // The split depends on the space this page actually gets, not the window: at
    // 1280dp the shell already spends ~600dp on rail + list, and a 300dp index there
    // would leave an unusable detail pane.
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(SETTINGS_PAGE_TAG),
    ) {
        // 实验性：窄窗口并排目录 forces the split below the design breakpoint.
        val designWide = maxWidth >= 720.dp
        val wide = designWide || experimental.forceSplitIndex
        val section = state.hub.detailSection(wide)
        Column(modifier = Modifier.fillMaxSize()) {
            state.feedback?.let { feedback ->
                SettingsFeedbackBanner(
                    feedback = feedback,
                    onDismiss = { onEvent(SettingsEvent.DismissFeedback) },
                    // 实验性：保存提示带修订号.
                    revision = if (experimental.verboseFeedback) state.revision else null,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )
            }
            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (wide || section == null) {
                    SettingsIndexPane(
                        hub = state.hub,
                        selected = section,
                        onEvent = onEvent,
                        wide = wide,
                        modifier = if (wide) {
                            Modifier.width(if (designWide) 300.dp else 220.dp).fillMaxHeight()
                        } else {
                            Modifier.weight(1f).fillMaxHeight()
                        },
                    )
                    if (wide) {
                        ThreadDivider(orientation = ThreadDividerOrientation.Vertical)
                    }
                }
                if (section != null) {
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        if (!wide) {
                            SettingsHubBackRow(
                                title = section.title,
                                onClick = { onEvent(SettingsHubEvent.IndexRequested) },
                            )
                            ThreadDivider()
                        }
                        SettingsSectionContent(
                            section = section,
                            state = state,
                            onEvent = onEvent,
                            about = about,
                            invites = invites,
                            inviteSourceId = inviteSource,
                            onOpenUrl = openExternal,
                            onOpenInvites = { invitesOpen = true },
                            onOpenShortcuts = { shortcutsOpen = true },
                            onOpenLicenses = { licensesOpen = true },
                            onOpenDiagnostics = { diagnosticsOpen = true },
                            onCheckUpdate = { updateOpen = true },
                            canCheckUpdate = update != null,
                            experimental = experimental,
                            onExperimentalEvent = onExperimentalEvent,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Destructive confirmations owned by the backup/storage slices.
        SettingsMaintenanceSheets(state = state, onEvent = onEvent)

        if (shortcutsOpen) {
            SettingsShortcutsSheet(
                onDismiss = { shortcutsOpen = false },
                overrides = state.preferences.shortcutOverrides,
            )
        }

        if (licensesOpen) {
            SettingsLicensesSheet(
                onOpen = openExternal,
                onDismiss = { licensesOpen = false },
            )
        }

        if (diagnosticsOpen) {
            val lines = diagnosticsLines(state, about)
            SettingsDiagnosticsSheet(
                lines = lines,
                canCopyText = state.backup.canCopyText,
                onCopy = { onEvent(SettingsEvent.CopyTextRequested(diagnosticsText(lines))) },
                onDismiss = { diagnosticsOpen = false },
            )
        }

        if (update != null) {
            UpdateSheetHost(
                dependencies = update,
                currentVersion = about.version,
                open = updateOpen,
                onDismiss = { updateOpen = false },
                onOpenReleasePage = openExternal,
            )
        }

        if (invitesOpen && inviteSource != null && invites != null) {
            InvitesSheet(
                dependencies = invites,
                sourceId = inviteSource,
                sourceName = state.sources.firstOrNull { it.id == inviteSource }?.name.orEmpty(),
                onDismiss = { invitesOpen = false },
            )
        }

        if (state.showResetConfirm) {
            ThreadSheetScaffold(
                title = "恢复默认配置？",
                subtitle = "保留账号、来源与数据",
                onDismiss = { onEvent(SettingsEvent.CancelReset) },
                dismissContentDescription = "取消恢复默认",
                actions = {
                    ThreadButton(
                        onClick = { onEvent(SettingsEvent.CancelReset) },
                        text = "取消",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                    ThreadButton(
                        onClick = { onEvent(SettingsEvent.ConfirmReset) },
                        text = "恢复默认",
                        variant = ThreadButtonVariant.Destructive,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag("settings-reset-confirm"),
                    )
                },
            ) {
                Text(
                    text = "外观、阅读宽度与行高、DoH、代理、图片来源、超时与限速将恢复默认值。" +
                        "账号与凭据、来源列表、收藏、历史、草稿、屏蔽规则和 WebDAV 配置保留。",
                    style = ThreadTheme.typography.uiBody,
                    color = colors.inkSecondary,
                    modifier = Modifier.padding(
                        horizontal = spacing.s6,
                        vertical = spacing.s4,
                    ),
                )
            }
        }
    }
}

/** Narrow-window drill-down header: back to the index, then the section name. */
@Composable
private fun SettingsHubBackRow(title: String, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s4, vertical = spacing.s2),
    ) {
        ThreadButton(
            onClick = onClick,
            text = "‹ 全部设置",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            contentDescription = "返回设置目录",
            modifier = Modifier.testTag(SETTINGS_HUB_BACK_TAG),
        )
        Text(
            text = title,
            style = ThreadTheme.typography.sectionTitle,
            color = colors.ink,
            modifier = Modifier.padding(start = spacing.s3),
        )
    }
}
