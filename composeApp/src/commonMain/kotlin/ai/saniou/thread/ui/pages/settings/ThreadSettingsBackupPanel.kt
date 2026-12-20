package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.thread.feature.settings.BackupDestination
import ai.saniou.thread.feature.settings.BackupOperation
import ai.saniou.thread.feature.settings.BackupPayloadCheck
import ai.saniou.thread.feature.settings.SettingsBackup
import ai.saniou.thread.feature.settings.SettingsBackupEvent
import ai.saniou.thread.feature.settings.SettingsEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.design.tokens.ThreadTheme

/** 备份与恢复: export, checked import and WebDAV, all through one port and one banner. */
@Composable
internal fun SettingsBackupPanel(
    backup: SettingsBackup,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        PanelTitle("备份与恢复", "应用自己的 JSON 备份；导入会覆盖同 id 的记录，所以先检查再确认")
        SettingsNote(
            "导出的是来源、订阅、书签、阅读状态与设置。WebDAV 使用 Basic 认证，凭据随本机设置保存。",
        )

        ThreadHairline()
        BackupExportRows(backup = backup, onEvent = onEvent)
        backup.lastExport?.let { summary ->
            BackupSummaryRow(
                title = "上次导出",
                value = buildString {
                    append(summary.line)
                    backup.lastExportDestination?.let { destination ->
                        append(" · ")
                        append(destination)
                    }
                },
                testTag = "settings-backup-last-export",
            )
        }

        ThreadHairline()
        BackupImportRows(backup = backup, onEvent = onEvent)
        backup.lastImport?.let { summary ->
            BackupSummaryRow(
                title = "上次导入",
                value = summary.line,
                testTag = "settings-backup-last-import",
            )
        }

        ThreadHairline()
        BackupWebDavRows(backup = backup, onEvent = onEvent)
        backup.lastBackup?.let { summary ->
            BackupSummaryRow(
                title = "上次备份",
                value = summary.line,
                testTag = "settings-backup-last-webdav",
            )
        }

        backup.feedback?.let { feedback ->
            SettingsInlineBanner(
                message = feedback.message,
                isError = feedback.isError,
                onDismiss = { onEvent(SettingsBackupEvent.DismissBackupFeedback) },
                modifier = Modifier.testTag("settings-backup-feedback"),
            )
        }
    }
}

@Composable
private fun BackupExportRows(
    backup: SettingsBackup,
    onEvent: (SettingsEvent) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s8)
            .testTag("settings-backup-export"),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        SettingsLabel(
            title = "导出",
            summary = if (backup.canSaveFile) {
                "写出一份 JSON 到选择的位置，或复制到剪贴板"
            } else {
                "当前宿主没有保存文件的入口，只能复制 JSON"
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8)) {
            if (backup.canSaveFile) {
                ThreadButton(
                    text = "保存到文件",
                    onClick = {
                        onEvent(SettingsBackupEvent.ExportRequested(BackupDestination.File))
                    },
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                    enabled = !backup.anyRunning,
                    loading = backup.running == BackupOperation.Export,
                    modifier = Modifier.testTag("settings-backup-export-file"),
                )
            }
            ThreadButton(
                text = "复制 JSON",
                onClick = {
                    onEvent(SettingsBackupEvent.ExportRequested(BackupDestination.Clipboard))
                },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = !backup.anyRunning && backup.canCopyText,
                modifier = Modifier.testTag("settings-backup-export-clipboard"),
            )
        }
    }
}

@Composable
private fun BackupImportRows(
    backup: SettingsBackup,
    onEvent: (SettingsEvent) -> Unit,
) {
    val check = backup.payloadCheck
    val canConfirm = check is BackupPayloadCheck.Ready && !backup.anyRunning
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s8)
            .testTag("settings-backup-import"),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        SettingsLabel(
            title = "导入",
            summary = "粘贴导出的 JSON，先检查再确认；确认后由仓库在本机应用",
        )
        ThreadField(
            value = backup.importDraft,
            onValueChange = { onEvent(SettingsBackupEvent.ImportDraftChanged(it)) },
            type = ThreadFieldType.Multiline,
            label = "导出数据（JSON）",
            placeholder = "粘贴 thread-user-data JSON",
            helper = "检查只解析结构，不改动任何数据",
            errorMessage = (check as? BackupPayloadCheck.Rejected)?.message,
            enabled = !backup.anyRunning,
            modifier = Modifier.testTag("settings-backup-import-draft"),
            fieldContentDescription = "导出数据 JSON",
        )
        if (check is BackupPayloadCheck.Ready) {
            SettingsNote(
                "文件声明 v${check.version} · ${check.declared.line}",
                modifier = Modifier.testTag("settings-backup-import-check"),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8)) {
            ThreadButton(
                text = "检查",
                onClick = { onEvent(SettingsBackupEvent.ImportChecked) },
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                enabled = !backup.anyRunning && backup.importDraft.isNotBlank(),
                modifier = Modifier.testTag("settings-backup-import-check-action"),
            )
            if (backup.canReadFile) {
                ThreadButton(
                    text = "从文件读取",
                    onClick = { onEvent(SettingsBackupEvent.ImportFileRequested) },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    enabled = !backup.anyRunning,
                    modifier = Modifier.testTag("settings-backup-import-file"),
                )
            }
            ThreadButton(
                text = "确认导入",
                onClick = { onEvent(SettingsBackupEvent.ImportConfirmRequested) },
                variant = ThreadButtonVariant.Danger,
                size = ThreadButtonSize.Small,
                enabled = canConfirm,
                loading = backup.running == BackupOperation.Import,
                modifier = Modifier.testTag("settings-backup-import-confirm"),
            )
        }
    }
}

@Composable
private fun BackupWebDavRows(
    backup: SettingsBackup,
    onEvent: (SettingsEvent) -> Unit,
) {
    val canWrite = backup.canSaveConfig
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s8)
            .testTag("settings-backup-webdav"),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        SettingsLabel(
            title = "WebDAV",
            summary = "一个指向 JSON 文件的完整地址，例如 https://dav.example.com/thread/user-data.json",
            enabled = canWrite,
        )
        ThreadField(
            value = backup.endpointDraft,
            onValueChange = { onEvent(SettingsBackupEvent.EndpointChanged(it)) },
            label = "地址",
            placeholder = "https://dav.example.com/thread/user-data.json",
            errorMessage = backup.endpointError,
            enabled = canWrite,
            modifier = Modifier.testTag("settings-backup-endpoint"),
            fieldContentDescription = "WebDAV 地址",
        )
        ThreadField(
            value = backup.usernameDraft,
            onValueChange = { onEvent(SettingsBackupEvent.UsernameChanged(it)) },
            label = "用户名（可选）",
            helper = "留空则不带 Authorization 头",
            errorMessage = backup.usernameError,
            enabled = canWrite,
            modifier = Modifier.testTag("settings-backup-username"),
            fieldContentDescription = "WebDAV 用户名",
        )
        ThreadField(
            value = backup.passwordDraft,
            onValueChange = { onEvent(SettingsBackupEvent.PasswordChanged(it)) },
            label = "密码（可选）",
            helper = backup.passwordHint,
            enabled = canWrite,
            secret = true,
            modifier = Modifier.testTag("settings-backup-password"),
            fieldContentDescription = "WebDAV 密码",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8)) {
            ThreadButton(
                text = "保存配置",
                onClick = { onEvent(SettingsBackupEvent.SaveConfigRequested) },
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                enabled = canWrite,
                loading = backup.savingConfig,
                modifier = Modifier.testTag("settings-backup-webdav-save"),
            )
            ThreadButton(
                text = "清除配置",
                onClick = { onEvent(SettingsBackupEvent.ClearConfigRequested) },
                variant = ThreadButtonVariant.Danger,
                size = ThreadButtonSize.Small,
                enabled = backup.configKnown && backup.lastSavedConfig != null && !backup.anyRunning,
                modifier = Modifier.testTag("settings-backup-webdav-clear"),
            )
        }
        ThreadHairline()
        BackupRemoteActionRow(
            title = "立即备份",
            summary = "把当前数据写到上面的地址；成功后显示仓库报告的数量",
            buttonText = "备份",
            destructive = false,
            enabled = backup.configKnown && backup.lastSavedConfig != null && !backup.anyRunning,
            running = backup.running == BackupOperation.Backup,
            testTag = "settings-backup-now",
            onClick = { onEvent(SettingsBackupEvent.BackupToWebDavRequested) },
        )
        ThreadHairline()
        BackupRemoteActionRow(
            title = "从备份恢复",
            summary = "读取该地址并覆盖同 id 的本机记录；需要先确认",
            buttonText = "恢复",
            destructive = true,
            enabled = backup.configKnown && backup.lastSavedConfig != null && !backup.anyRunning,
            running = backup.running == BackupOperation.Restore,
            testTag = "settings-backup-restore",
            onClick = { onEvent(SettingsBackupEvent.RestoreRequested) },
        )
    }
}

@Composable
private fun BackupRemoteActionRow(
    title: String,
    summary: String,
    buttonText: String,
    destructive: Boolean,
    enabled: Boolean,
    running: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = ThreadTheme.spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SettingsLabel(title = title, summary = summary, enabled = enabled || running)
        }
        ThreadButton(
            text = buttonText,
            onClick = onClick,
            variant = if (destructive) ThreadButtonVariant.Danger else ThreadButtonVariant.Primary,
            size = ThreadButtonSize.Small,
            enabled = enabled,
            loading = running,
            contentDescription = title,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun BackupSummaryRow(title: String, value: String, testTag: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s8)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        SettingsLabel(title = title)
        androidx.compose.foundation.text.BasicText(
            text = value,
            style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkSecondary),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
