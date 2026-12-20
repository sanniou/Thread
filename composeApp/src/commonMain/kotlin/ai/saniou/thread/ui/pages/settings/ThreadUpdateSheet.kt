package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSheet
import ai.saniou.coreui.design.primitives.ThreadSheetSide
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.update.UpdateCheckResult
import ai.saniou.thread.domain.model.update.UpdatePolicy
import ai.saniou.thread.feature.update.UpdateDependencies
import ai.saniou.thread.feature.update.UpdateEvent
import ai.saniou.thread.feature.update.UpdateStore
import ai.saniou.thread.feature.update.UpdateUiState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Host for the update sheet: owns the store, starts the policy observation, and renders the
 * sheet while [open].
 *
 * The store lives as long as the sheet is shown: a check or download that outlived the sheet
 * would be invisible progress the user cannot cancel. Closing cancels both through
 * [UpdateStore.stop], which also deletes a partial package.
 */
@Composable
internal fun ThreadUpdateSheetHost(
    dependencies: UpdateDependencies,
    currentVersion: String,
    open: Boolean,
    onDismiss: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
) {
    if (!open) return
    val scope = rememberCoroutineScope()
    val store = remember(dependencies) {
        UpdateStore(dependencies = dependencies, scope = scope)
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()
    ThreadUpdateSheet(
        state = state,
        currentVersion = currentVersion,
        onCheck = { store.dispatch(UpdateEvent.CheckRequested) },
        onDownload = { store.dispatch(UpdateEvent.DownloadRequested) },
        onCancelDownload = { store.dispatch(UpdateEvent.CancelRequested) },
        onOpenPackage = { store.dispatch(UpdateEvent.OpenPackageRequested) },
        onOpenReleasePage = onOpenReleasePage,
        onCopyDownloadLink = { store.dispatch(UpdateEvent.CopyDownloadLinkRequested) },
        onPolicySelected = { store.dispatch(UpdateEvent.PolicySelected(it)) },
        onDismiss = onDismiss,
        canOpenPackage = dependencies.canOpenPackage,
    )
}

/** Update sheet: check result, release notes, and the download/install actions. */
@Composable
internal fun ThreadUpdateSheet(
    state: UpdateUiState,
    currentVersion: String,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenPackage: (String) -> Unit,
    onOpenReleasePage: (String) -> Unit,
    onCopyDownloadLink: () -> Unit = {},
    onPolicySelected: (UpdatePolicy) -> Unit,
    onDismiss: () -> Unit,
    canOpenPackage: Boolean = false,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius

    val result = state.result
    val release = state.release
    val downloading = state.downloading
    val title = when {
        state.checking -> "正在检查更新"
        result is UpdateCheckResult.Available -> "发现新版本 ${release?.version.orEmpty()}"
        result is UpdateCheckResult.UpToDate -> "已是最新版本"
        result is UpdateCheckResult.Failed -> "检查更新失败"
        else -> "检查更新"
    }
    ThreadSheet(
        visible = true,
        onDismiss = onDismiss,
        title = title,
        subtitle = "当前版本 $currentVersion",
        side = ThreadSheetSide.Right,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.s12),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                when {
                    downloading -> ThreadButton(
                        text = "取消下载",
                        onClick = onCancelDownload,
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                    )

                    state.downloadedPath != null && canOpenPackage -> ThreadButton(
                        text = "打开安装包",
                        onClick = { state.downloadedPath?.let(onOpenPackage) },
                        size = ThreadButtonSize.Small,
                        modifier = Modifier.testTag("update-open-package"),
                    )

                    release != null -> ThreadButton(
                        text = "下载",
                        onClick = onDownload,
                        enabled = release.downloadUrl != null,
                        size = ThreadButtonSize.Small,
                        modifier = Modifier.testTag("update-download"),
                    )

                    result !is UpdateCheckResult.UpToDate -> ThreadButton(
                        text = "重新检查",
                        onClick = onCheck,
                        size = ThreadButtonSize.Small,
                        modifier = Modifier.testTag("update-recheck"),
                    )
                }
                if (release != null && !release.downloadUrl.isNullOrBlank()) {
                    ThreadButton(
                        text = "复制下载链接",
                        onClick = onCopyDownloadLink,
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                        modifier = Modifier.testTag("update-copy-link"),
                    )
                }
                if (release != null) {
                    ThreadButton(
                        text = "打开发布页",
                        onClick = { onOpenReleasePage(release.pageUrl) },
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                    )
                }
            }
            state.copyMessage?.let { message ->
                BasicText(
                    text = message,
                    style = typography.meta.copy(color = colors.inkSecondary),
                    modifier = Modifier.testTag("update-copy-message"),
                )
            }
            when (result) {
                is UpdateCheckResult.Failed -> BasicText(
                    text = result.message,
                    style = typography.body.copy(color = colors.danger),
                )

                is UpdateCheckResult.UpToDate -> BasicText(
                    text = "当前没有更新的版本。",
                    style = typography.body.copy(color = colors.inkSecondary),
                )

                is UpdateCheckResult.Available -> {
                    if (release?.downloadUrl == null) {
                        BasicText(
                            text = "这个版本没有为当前平台提供安装包，请打开发布页手动下载。",
                            style = typography.meta.copy(color = colors.inkSecondary),
                        )
                    }
                    val notes = release?.notes.orEmpty()
                    if (notes.isNotBlank()) {
                        BasicText(
                            text = "更新内容",
                            style = typography.heading.copy(color = colors.ink),
                        )
                        SelectionContainer {
                            BasicText(
                                text = notes,
                                style = typography.body.copy(color = colors.inkSecondary),
                                modifier = Modifier.heightIn(max = 320.dp),
                            )
                        }
                    }
                }

                null -> BasicText(
                    text = if (state.checking) "正在读取发布信息…" else "点击“检查更新”读取最新版本。",
                    style = typography.body.copy(color = colors.inkSecondary),
                )
            }

            if (downloading) {
                val fraction = state.fraction
                Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
                    BasicText(
                        text = fraction?.let { "正在下载 ${(it * 100).toInt()}%" } ?: "正在下载…",
                        style = typography.meta.copy(color = colors.inkSecondary),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(radii.full))
                            .background(colors.surfaceSunken)
                            .testTag("update-progress"),
                    ) {
                        if (fraction != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(6.dp)
                                    .background(colors.accent),
                            )
                        }
                    }
                }
            }

            state.downloadError?.let {
                BasicText(
                    text = it,
                    style = typography.meta.copy(color = colors.danger),
                )
            }
            state.downloadedPath?.let { path ->
                BasicText(
                    text = state.installMessage ?: if (canOpenPackage) {
                        "已下载到 $path，打开后会交给系统安装。"
                    } else {
                        "已下载到 $path。当前平台没有打开安装包的入口，请手动运行它。"
                    },
                    style = typography.meta.copy(color = colors.inkSecondary),
                )
            }

            BasicText(
                text = "检查策略",
                style = typography.heading.copy(color = colors.ink),
                modifier = Modifier.padding(top = spacing.s4),
            )
            UpdatePolicy.entries.forEach { policy ->
                UpdatePolicyRow(
                    policy = policy,
                    selected = state.policy == policy,
                    onSelect = { onPolicySelected(policy) },
                )
            }
        }
    }
}

@Composable
private fun UpdatePolicyRow(
    policy: UpdatePolicy,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .testTag("update-policy-${policy.name.lowercase()}")
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .background(if (selected) colors.surfaceSunken else colors.surfaceRaised)
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = spacing.s12, vertical = spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = policy.label,
                style = typography.bodyStrong.copy(color = colors.ink),
            )
            BasicText(
                text = policy.description,
                style = typography.meta.copy(color = colors.inkSecondary),
            )
        }
        if (selected) {
            BasicText(
                text = "已选",
                style = typography.label.copy(color = colors.accent),
            )
        }
    }
}
