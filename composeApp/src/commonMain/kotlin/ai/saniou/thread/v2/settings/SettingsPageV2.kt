package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerOrientation
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.invites.InvitesDependenciesV2
import ai.saniou.thread.v2.invites.InvitesSheetV2
import ai.saniou.thread.v2.update.UpdateDependenciesV2
import ai.saniou.thread.v2.update.UpdateSheetHostV2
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

private const val SETTINGS_PAGE_TAG = "v2-settings-page"
private const val SETTINGS_HUB_BACK_TAG = "settings-hub-back"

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
    update: UpdateDependenciesV2? = null,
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
        SettingsExperimentalStoreV2(dependencies = dependencies, scope = scope)
    }
    LaunchedEffect(experimentalStore) { experimentalStore.start() }
    DisposableEffect(experimentalStore) {
        onDispose { experimentalStore.stop() }
    }
    val experimental by experimentalStore.state.collectAsState()
    SettingsPageV2(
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
    dependencies: SettingsDependenciesV2,
    scope: CoroutineScope,
): SettingsStoreV2 = remember(dependencies, scope) {
    SettingsStoreV2(dependencies = dependencies, scope = scope)
}

/**
 * T10 Settings: a searchable index plus one section body at a time.
 *
 * Wide windows are a master–detail split (index 300dp + detail); narrow windows show
 * the index first and drill into one section with a back row. The selected section
 * and query live in [SettingsHubV2] and change only through [SettingsHubReducerV2],
 * so the page itself is stateless for navigation.
 *
 * Each slice (network, storage, backup, blocks) keeps its own banner: a failed DoH
 * write must not repaint an appearance row.
 */
@Composable
fun SettingsPageV2(
    state: SettingsStateV2,
    onEvent: (SettingsEventV2) -> Unit,
    modifier: Modifier = Modifier,
    about: SettingsAboutV2 = SettingsAboutV2.Default,
    invites: InvitesDependenciesV2? = null,
    inviteSourceId: String? = null,
    update: UpdateDependenciesV2? = null,
    experimental: SettingsExperimentalV2 = SettingsExperimentalV2(),
    onExperimentalEvent: (SettingsExperimentalEventV2) -> Unit = {},
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val uriHandler = LocalUriHandler.current
    // A host without a browser is a real failure: route the platform's own message to the
    // inline banner instead of wrapping the open in a `runCatching` nobody reads.
    val openExternal: (String) -> Unit = { url ->
        runCatching { uriHandler.openUri(url) }.onFailure { error ->
            onEvent(SettingsEventV2.ExternalOpenFailed(error.message))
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
                SettingsFeedbackBannerV2(
                    feedback = feedback,
                    onDismiss = { onEvent(SettingsEventV2.DismissFeedback) },
                    // 实验性：保存提示带修订号.
                    revision = if (experimental.verboseFeedback) state.revision else null,
                    modifier = Modifier.padding(vertical = spacing.s3),
                )
            }
            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (wide || section == null) {
                    SettingsIndexPaneV2(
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
                            SettingsHubBackRowV2(
                                title = section.title,
                                onClick = { onEvent(SettingsHubEventV2.IndexRequested) },
                            )
                            ThreadDivider()
                        }
                        SettingsSectionContentV2(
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
        SettingsMaintenanceSheetsV2(state = state, onEvent = onEvent)

        if (shortcutsOpen) {
            SettingsShortcutsSheetV2(
                onDismiss = { shortcutsOpen = false },
                overrides = state.preferences.shortcutOverrides,
            )
        }

        if (licensesOpen) {
            SettingsLicensesSheetV2(
                onOpen = openExternal,
                onDismiss = { licensesOpen = false },
            )
        }

        if (diagnosticsOpen) {
            val lines = diagnosticsLinesV2(state, about)
            SettingsDiagnosticsSheetV2(
                lines = lines,
                canCopyText = state.backup.canCopyText,
                onCopy = { onEvent(SettingsEventV2.CopyTextRequested(diagnosticsTextV2(lines))) },
                onDismiss = { diagnosticsOpen = false },
            )
        }

        if (update != null) {
            UpdateSheetHostV2(
                dependencies = update,
                currentVersion = about.version,
                open = updateOpen,
                onDismiss = { updateOpen = false },
                onOpenReleasePage = openExternal,
            )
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
                title = "恢复默认配置？",
                subtitle = "保留账号、来源与数据",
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
                    text = "外观、阅读宽度与行高、DoH、代理、图片来源、超时与限速将恢复默认值。" +
                        "账号与凭据、来源列表、收藏、历史、草稿、屏蔽规则和 WebDAV 配置保留。",
                    style = ThreadThemeV2.typography.uiBody,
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
private fun SettingsHubBackRowV2(title: String, onClick: () -> Unit) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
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
            style = ThreadThemeV2.typography.sectionTitle,
            color = colors.ink,
            modifier = Modifier.padding(start = spacing.s3),
        )
    }
}
