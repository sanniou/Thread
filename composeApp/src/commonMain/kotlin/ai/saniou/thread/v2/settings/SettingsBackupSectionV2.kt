package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
internal fun SettingsBackupSectionV2(
    backup: SettingsBackupV2,
    onEvent: (SettingsEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        BackupNoteV2(
            "导出的是应用自己的 JSON（来源、订阅、书签、阅读状态与设置）；导入会覆盖同 id 的记录，" +
                "所以先检查、再确认。WebDAV 使用 Basic 认证，凭据随本机设置保存。",
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        BackupExportRowsV2(backup = backup, onEvent = onEvent)
        backup.lastExport?.let { summary ->
            BackupSummaryRowV2(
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
        BackupImportRowsV2(backup = backup, onEvent = onEvent)
        backup.lastImport?.let { summary ->
            BackupSummaryRowV2(
                title = "上次导入",
                value = summary.line,
                testTag = "settings-backup-last-import",
            )
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
        BackupWebDavRowsV2(backup = backup, onEvent = onEvent)
        backup.lastBackup?.let { summary ->
            BackupSummaryRowV2(
                title = "上次备份",
                value = summary.line,
                testTag = "settings-backup-last-webdav",
            )
        }

        backup.feedback?.let { feedback ->
            SettingsInlineBannerV2(
                message = feedback.message,
                isError = feedback.isError,
                onDismiss = { onEvent(SettingsBackupEventV2.DismissBackupFeedback) },
                modifier = Modifier.testTag("settings-backup-feedback"),
            )
        }
    }
}

@Composable
private fun BackupExportRowsV2(
    backup: SettingsBackupV2,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag("settings-backup-export"),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        SettingsLabelV2(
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
                            SettingsBackupEventV2.ExportRequested(BackupDestinationV2.File),
                        )
                    },
                    text = "保存到文件",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = !backup.anyRunning,
                    loading = backup.running == BackupOperationV2.Export,
                    modifier = Modifier.testTag("settings-backup-export-file"),
                )
            }
            ThreadButton(
                onClick = {
                    onEvent(SettingsBackupEventV2.ExportRequested(BackupDestinationV2.Clipboard))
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
private fun BackupImportRowsV2(
    backup: SettingsBackupV2,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val check = backup.payloadCheck
    val canConfirm = check is BackupPayloadCheckV2.Ready && !backup.anyRunning
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag("settings-backup-import"),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        SettingsLabelV2(
            title = "导入",
            summary = "粘贴导出的 JSON，先检查再确认；确认后由仓库在本机应用",
        )
        ThreadTextField(
            value = backup.importDraft,
            onValueChange = { onEvent(SettingsBackupEventV2.ImportDraftChanged(it)) },
            label = "导出数据（JSON）",
            placeholder = "粘贴 thread-user-data JSON",
            helper = "检查只解析结构，不改动任何数据",
            error = (check as? BackupPayloadCheckV2.Rejected)?.message,
            enabled = !backup.anyRunning,
            singleLine = false,
            appearance = ThreadTextFieldAppearanceV2.Boxed,
            contentDescription = "导出数据 JSON",
            modifier = Modifier.testTag("settings-backup-import-draft"),
        )
        when (check) {
            is BackupPayloadCheckV2.Ready -> Text(
                text = "文件声明 v${check.version} · ${check.declared.line}",
                style = ThreadThemeV2.typography.meta,
                color = ThreadThemeV2.colors.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("settings-backup-import-check"),
            )

            BackupPayloadCheckV2.Empty -> Unit
            is BackupPayloadCheckV2.Rejected -> Unit
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            ThreadButton(
                onClick = { onEvent(SettingsBackupEventV2.ImportChecked) },
                text = "检查",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = !backup.anyRunning && backup.importDraft.isNotBlank(),
                modifier = Modifier.testTag("settings-backup-import-check-action"),
            )
            if (backup.canReadFile) {
                ThreadButton(
                    onClick = { onEvent(SettingsBackupEventV2.ImportFileRequested) },
                    text = "从文件读取",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = !backup.anyRunning,
                    modifier = Modifier.testTag("settings-backup-import-file"),
                )
            }
            ThreadButton(
                onClick = { onEvent(SettingsBackupEventV2.ImportConfirmRequested) },
                text = "确认导入",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                enabled = canConfirm,
                loading = backup.running == BackupOperationV2.Import,
                modifier = Modifier.testTag("settings-backup-import-confirm"),
            )
        }
    }
}

@Composable
private fun BackupWebDavRowsV2(
    backup: SettingsBackupV2,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val canWrite = backup.canSaveConfig
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag("settings-backup-webdav"),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        SettingsLabelV2(
            title = "WebDAV",
            summary = "一个指向 JSON 文件的完整地址，例如 https://dav.example.com/thread/user-data.json",
            enabled = canWrite,
        )
        ThreadTextField(
            value = backup.endpointDraft,
            onValueChange = { onEvent(SettingsBackupEventV2.EndpointChanged(it)) },
            label = "地址",
            placeholder = "https://dav.example.com/thread/user-data.json",
            error = backup.endpointError,
            enabled = canWrite,
            appearance = ThreadTextFieldAppearanceV2.Boxed,
            contentDescription = "WebDAV 地址",
            modifier = Modifier.testTag("settings-backup-endpoint"),
        )
        ThreadTextField(
            value = backup.usernameDraft,
            onValueChange = { onEvent(SettingsBackupEventV2.UsernameChanged(it)) },
            label = "用户名（可选）",
            helper = "留空则不带 Authorization 头",
            error = backup.usernameError,
            enabled = canWrite,
            appearance = ThreadTextFieldAppearanceV2.Boxed,
            contentDescription = "WebDAV 用户名",
            modifier = Modifier.testTag("settings-backup-username"),
        )
        ThreadTextField(
            value = backup.passwordDraft,
            onValueChange = { onEvent(SettingsBackupEventV2.PasswordChanged(it)) },
            label = "密码（可选）",
            helper = backup.passwordHint,
            enabled = canWrite,
            appearance = ThreadTextFieldAppearanceV2.Boxed,
            visualTransformation = PasswordVisualTransformation(),
            contentDescription = "WebDAV 密码",
            modifier = Modifier.testTag("settings-backup-password"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            ThreadButton(
                onClick = { onEvent(SettingsBackupEventV2.SaveConfigRequested) },
                text = "保存配置",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = canWrite,
                loading = backup.savingConfig,
                modifier = Modifier.testTag("settings-backup-webdav-save"),
            )
            ThreadButton(
                onClick = { onEvent(SettingsBackupEventV2.ClearConfigRequested) },
                text = "清除配置",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                enabled = backup.configKnown && backup.lastSavedConfig != null && !backup.anyRunning,
                modifier = Modifier.testTag("settings-backup-webdav-clear"),
            )
        }
        ThreadDivider()
        BackupRemoteActionRowV2(
            title = "立即备份",
            summary = "把当前数据写到上面的地址；成功后显示仓库报告的数量",
            buttonText = "备份",
            destructive = false,
            enabled = backup.configKnown && backup.lastSavedConfig != null && !backup.anyRunning,
            running = backup.running == BackupOperationV2.Backup,
            testTag = "settings-backup-now",
            onClick = { onEvent(SettingsBackupEventV2.BackupToWebDavRequested) },
        )
        BackupRemoteActionRowV2(
            title = "从备份恢复",
            summary = "读取该地址并覆盖同 id 的本机记录；需要先确认",
            buttonText = "恢复",
            destructive = true,
            enabled = backup.configKnown && backup.lastSavedConfig != null && !backup.anyRunning,
            running = backup.running == BackupOperationV2.Restore,
            testTag = "settings-backup-restore",
            onClick = { onEvent(SettingsBackupEventV2.RestoreRequested) },
        )
    }
}

@Composable
private fun BackupRemoteActionRowV2(
    title: String,
    summary: String,
    buttonText: String,
    destructive: Boolean,
    enabled: Boolean,
    running: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SettingsLabelV2(title = title, summary = summary, enabled = enabled || running)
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
private fun BackupSummaryRowV2(title: String, value: String, testTag: String) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ThreadThemeV2.spacing.s5, vertical = ThreadThemeV2.spacing.s3)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s4),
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
private fun BackupNoteV2(text: String) {
    Text(
        text = text,
        style = ThreadThemeV2.typography.meta,
        color = ThreadThemeV2.colors.inkMuted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ThreadThemeV2.spacing.s5,
                end = ThreadThemeV2.spacing.s5,
                top = ThreadThemeV2.spacing.s4,
                bottom = 6.dp,
            ),
    )
}
