package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * The destructive confirmations owned by the backup/storage slices.
 *
 * Rendered at the page root (not inside the scrolling column) for the same reason as
 * the appearance reset sheet: [ThreadSheetScaffold] is an overlay with its own scrim.
 * Each sheet names exactly what will be deleted, and its confirm button is disabled
 * while the corresponding operation is already running.
 */
@Composable
internal fun SettingsMaintenanceSheets(
    state: SettingsState,
    onEvent: (SettingsEvent) -> Unit,
) {
    val backup = state.backup
    val storage = state.storage

    backup.importConfirm?.let { payload ->
        val declared = (backup.payloadCheck as? BackupPayloadCheck.Ready)?.declared
        SettingsConfirmSheet(
            title = "导入到本机？",
            subtitle = "会覆盖同 id 的记录",
            body = buildString {
                append("将导入 ${payload.length} 个字符的 JSON")
                declared?.let { append("（文件声明：${it.line}）") }
                append("。重复 id、未知来源类型或没有任何可用来源时，仓库会拒绝导入并保留本机数据。")
            },
            confirmText = "导入",
            confirmEnabled = !backup.anyRunning,
            testTag = "settings-backup-import",
            onDismiss = { onEvent(SettingsBackupEvent.CancelImport) },
            onConfirm = { onEvent(SettingsBackupEvent.ConfirmImport) },
        )
    }

    if (backup.restoreConfirm) {
        SettingsConfirmSheet(
            title = "从 WebDAV 恢复？",
            subtitle = "会先下载再应用",
            body = "将读取已配置地址上的 JSON 并覆盖同 id 的本机记录。下载或解析失败时本机数据不变；" +
                "成功后无法撤销，建议先「立即备份」。",
            confirmText = "恢复",
            confirmEnabled = !backup.anyRunning,
            testTag = "settings-backup-restore",
            onDismiss = { onEvent(SettingsBackupEvent.CancelRestore) },
            onConfirm = { onEvent(SettingsBackupEvent.ConfirmRestore) },
        )
    }

    if (backup.webDavConflict) {
        WebDavConflictSheet(
            onDismiss = { onEvent(SettingsBackupEvent.CancelWebDavConflict) },
            onKeepLocal = { onEvent(SettingsBackupEvent.WebDavKeepLocal) },
            onUseRemote = { onEvent(SettingsBackupEvent.WebDavUseRemote) },
        )
    }

    if (backup.clearConfigConfirm) {
        SettingsConfirmSheet(
            title = "清除 WebDAV 配置？",
            subtitle = "只删除本机保存的地址与凭据",
            body = "服务器上的备份文件不会被删除。清除后「立即备份」和「从备份恢复」会被禁用，直到重新保存配置。",
            confirmText = "清除",
            confirmEnabled = !backup.anyRunning,
            testTag = "settings-backup-clear-config",
            onDismiss = { onEvent(SettingsBackupEvent.CancelClearConfig) },
            onConfirm = { onEvent(SettingsBackupEvent.ConfirmClearConfig) },
        )
    }

    storage.pending?.let { action ->
        SettingsConfirmSheet(
            title = "${action.label}？",
            subtitle = "无法撤销",
            body = when (action) {
                StorageAction.ClearHistory -> "将删除全部浏览历史记录。数据库文件不一定变小：SQLite 通常复用已分配的页。"
                StorageAction.ClearDrafts -> "将丢弃所有尚未发布的草稿。已发布的内容与设置不受影响。"
                StorageAction.ClearImageCache -> "将删除图片缓存，下次打开图片会重新下载。"
            },
            confirmText = "清空",
            confirmEnabled = !storage.busy,
            testTag = "settings-storage",
            onDismiss = { onEvent(SettingsStorageEvent.CancelClear) },
            onConfirm = { onEvent(SettingsStorageEvent.ConfirmClear) },
        )
    }
}

@Composable
private fun SettingsConfirmSheet(
    title: String,
    subtitle: String,
    body: String,
    confirmText: String,
    confirmEnabled: Boolean,
    testTag: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    ThreadSheetScaffold(
        title = title,
        subtitle = subtitle,
        onDismiss = onDismiss,
        dismissContentDescription = "取消",
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = onConfirm,
                text = confirmText,
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                enabled = confirmEnabled,
                modifier = Modifier.testTag("$testTag-confirm"),
            )
        },
    ) {
        Text(
            text = body,
            style = ThreadTheme.typography.uiBody,
            color = ThreadTheme.colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = ThreadTheme.spacing.s6,
                vertical = ThreadTheme.spacing.s4,
            ),
        )
    }
}

/**
 * 远程已更新: the file this device wanted to overwrite is not the one it last read.
 *
 * Both choices are explicit — keeping the local export overwrites the other device's
 * file, using the remote one replaces local data after the normal restore confirm.
 */
@Composable
private fun WebDavConflictSheet(
    onDismiss: () -> Unit,
    onKeepLocal: () -> Unit,
    onUseRemote: () -> Unit,
) {
    ThreadSheetScaffold(
        title = "远程备份已更新",
        subtitle = "另一台设备写过这个文件",
        onDismiss = onDismiss,
        dismissContentDescription = "取消",
        modifier = Modifier.testTag("settings-backup-webdav-conflict"),
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = onKeepLocal,
                text = "保留本机并覆盖",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                modifier = Modifier.testTag("settings-backup-webdav-keep-local"),
            )
            ThreadButton(
                onClick = onUseRemote,
                text = "使用远程版本",
                size = ThreadButtonSize.Compact,
                modifier = Modifier.testTag("settings-backup-webdav-use-remote"),
            )
        },
    ) {
        Text(
            text = "服务器上的备份文件已被其他设备更新。选择「保留本机并覆盖」会用这台设备的数据覆盖它；" +
                "选择「使用远程版本」会先确认，再下载并覆盖同 id 的本机记录。",
            style = ThreadTheme.typography.uiBody,
            color = ThreadTheme.colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = ThreadTheme.spacing.s6,
                vertical = ThreadTheme.spacing.s4,
            ),
        )
    }
}
