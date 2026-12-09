package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Settings -> 备份与恢复.
 *
 * Three blocks in one section because they share one port and one banner:
 * 1. export (file when the host has a save dialog, clipboard otherwise);
 * 2. import with a *local structural check first* — nothing is written until the
 *    payload passed the check and the user confirmed the destructive sheet;
 * 3. WebDAV config plus 立即备份 / 从备份恢复.
 *
 * Every summary line comes from a repository result. The pre-import preview is
 * explicitly labelled 文件声明 because it counts the payload's arrays, not the rows
 * the importer accepted.
 */
@Composable
internal fun SettingsBackupSection(
    backup: SettingsBackup,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        BackupNote(
            "导出的是应用自己的 JSON（来源、订阅、书签、阅读状态与设置）；导入会覆盖同 id 的记录，" +
                "所以先检查、再确认。WebDAV 使用 Basic 认证，凭据随本机设置保存。",
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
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

        ThreadDivider(inset = ThreadDividerInset.Start16)
        BackupImportRows(backup = backup, onEvent = onEvent)
        backup.lastImport?.let { summary ->
            BackupSummaryRow(
                title = "上次导入",
                value = summary.line,
                testTag = "settings-backup-last-import",
            )
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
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
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag("settings-backup-export"),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        SettingsLabel(
            title = "导出",
            summary = if (backup.canSaveFile) {
                "写出一份 JSON 到选择的位置，或复制到剪贴板"
            } else {
                "当前宿主没有保存文件的入口，只能复制 JSON"
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            if (backup.canSaveFile) {
                ThreadButton(
                    onClick = {
                        onEvent(
                            SettingsBackupEvent.ExportRequested(BackupDestination.File),
                        )
                    },
                    text = "保存到文件",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = !backup.anyRunning,
                    loading = backup.running == BackupOperation.Export,
                    modifier = Modifier.testTag("settings-backup-export-file"),
                )
            }
            ThreadButton(
                onClick = {
                    onEvent(SettingsBackupEvent.ExportRequested(BackupDestination.Clipboard))
                },
                text = "复制 JSON",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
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
    val spacing = ThreadTheme.spacing
    val check = backup.payloadCheck
    val canConfirm = check is BackupPayloadCheck.Ready && !backup.anyRunning
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag("settings-backup-import"),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        SettingsLabel(
            title = "导入",
            summary = "粘贴导出的 JSON，先检查再确认；确认后由仓库在本机应用",
        )
        ThreadTextField(
            value = backup.importDraft,
            onValueChange = { onEvent(SettingsBackupEvent.ImportDraftChanged(it)) },
            label = "导出数据（JSON）",
            placeholder = "粘贴 thread-user-data JSON",
            helper = "检查只解析结构，不改动任何数据",
            error = (check as? BackupPayloadCheck.Rejected)?.message,
            enabled = !backup.anyRunning,
            singleLine = false,
            appearance = ThreadTextFieldAppearance.Boxed,
            contentDescription = "导出数据 JSON",
            modifier = Modifier.testTag("settings-backup-import-draft"),
        )
        when (check) {
            is BackupPayloadCheck.Ready -> Text(
                text = "文件声明 v${check.version} · ${check.declared.line}",
                style = ThreadTheme.typography.meta,
                color = ThreadTheme.colors.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("settings-backup-import-check"),
            )

            BackupPayloadCheck.Empty -> Unit
            is BackupPayloadCheck.Rejected -> Unit
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            ThreadButton(
                onClick = { onEvent(SettingsBackupEvent.ImportChecked) },
                text = "检查",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = !backup.anyRunning && backup.importDraft.isNotBlank(),
                modifier = Modifier.testTag("settings-backup-import-check-action"),
            )
            if (backup.canReadFile) {
                ThreadButton(
                    onClick = { onEvent(SettingsBackupEvent.ImportFileRequested) },
                    text = "从文件读取",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = !backup.anyRunning,
                    modifier = Modifier.testTag("settings-backup-import-file"),
                )
            }
            ThreadButton(
                onClick = { onEvent(SettingsBackupEvent.ImportConfirmRequested) },
                text = "确认导入",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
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
    val spacing = ThreadTheme.spacing
    val canWrite = backup.canSaveConfig
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag("settings-backup-webdav"),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        SettingsLabel(
            title = "WebDAV",
            summary = "一个指向 JSON 文件的完整地址，例如 https://dav.example.com/thread/user-data.json",
            enabled = canWrite,
        )
        ThreadTextField(
            value = backup.endpointDraft,
            onValueChange = { onEvent(SettingsBackupEvent.EndpointChanged(it)) },
            label = "地址",
            placeholder = "https://dav.example.com/thread/user-data.json",
            error = backup.endpointError,
            enabled = canWrite,
            appearance = ThreadTextFieldAppearance.Boxed,
            contentDescription = "WebDAV 地址",
            modifier = Modifier.testTag("settings-backup-endpoint"),
        )
        ThreadTextField(
            value = backup.usernameDraft,
            onValueChange = { onEvent(SettingsBackupEvent.UsernameChanged(it)) },
            label = "用户名（可选）",
            helper = "留空则不带 Authorization 头",
            error = backup.usernameError,
            enabled = canWrite,
            appearance = ThreadTextFieldAppearance.Boxed,
            contentDescription = "WebDAV 用户名",
            modifier = Modifier.testTag("settings-backup-username"),
        )
        ThreadTextField(
            value = backup.passwordDraft,
            onValueChange = { onEvent(SettingsBackupEvent.PasswordChanged(it)) },
            label = "密码（可选）",
            helper = backup.passwordHint,
            enabled = canWrite,
            appearance = ThreadTextFieldAppearance.Boxed,
            visualTransformation = PasswordVisualTransformation(),
            contentDescription = "WebDAV 密码",
            modifier = Modifier.testTag("settings-backup-password"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            ThreadButton(
                onClick = { onEvent(SettingsBackupEvent.SaveConfigRequested) },
                text = "保存配置",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = canWrite,
                loading = backup.savingConfig,
                modifier = Modifier.testTag("settings-backup-webdav-save"),
            )
            ThreadButton(
                onClick = { onEvent(SettingsBackupEvent.ClearConfigRequested) },
                text = "清除配置",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                enabled = backup.configKnown && backup.lastSavedConfig != null && !backup.anyRunning,
                modifier = Modifier.testTag("settings-backup-webdav-clear"),
            )
        }
        ThreadDivider()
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
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SettingsLabel(title = title, summary = summary, enabled = enabled || running)
        }
        ThreadButton(
            onClick = onClick,
            text = buttonText,
            variant = if (destructive) ThreadButtonVariant.Destructive else ThreadButtonVariant.Primary,
            size = ThreadButtonSize.Compact,
            enabled = enabled,
            loading = running,
            contentDescription = title,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun BackupSummaryRow(title: String, value: String, testTag: String) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ThreadTheme.spacing.s5, vertical = ThreadTheme.spacing.s3)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s4),
    ) {
        Text(text = title, style = typography.uiBody, color = colors.ink, maxLines = 1)
        Text(
            text = value,
            style = typography.meta,
            color = colors.inkSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun BackupNote(text: String) {
    Text(
        text = text,
        style = ThreadTheme.typography.meta,
        color = ThreadTheme.colors.inkMuted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ThreadTheme.spacing.s5,
                end = ThreadTheme.spacing.s5,
                top = ThreadTheme.spacing.s4,
                bottom = 6.dp,
            ),
    )
}
