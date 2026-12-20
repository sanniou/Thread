package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.settings.BackupPayloadCheck
import ai.saniou.thread.feature.settings.SettingsBackupEvent
import ai.saniou.thread.feature.settings.SettingsEvent
import ai.saniou.thread.feature.settings.SettingsState
import ai.saniou.thread.feature.settings.SettingsStorageEvent
import ai.saniou.thread.feature.settings.StorageAction
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * Destructive confirmations owned by backup/storage (and the appearance reset).
 *
 * Rendered at the page root, outside the scrolling column, so the dialog's scrim
 * covers the whole page instead of scrolling with one panel.
 */
@Composable
internal fun SettingsMaintenanceDialogs(
    state: SettingsState,
    onEvent: (SettingsEvent) -> Unit,
) {
    val backup = state.backup
    val storage = state.storage

    if (state.showResetConfirm) {
        SettingsConfirmDialog(
            title = "恢复默认配置？",
            body = "会恢复外观、阅读与网络传输设置；账号、来源、收藏、历史、草稿、屏蔽规则与 WebDAV 凭据都会保留。",
            confirmText = "恢复默认",
            confirmEnabled = !state.saving,
            testTag = "settings-reset",
            onDismiss = { onEvent(SettingsEvent.CancelReset) },
            onConfirm = { onEvent(SettingsEvent.ConfirmReset) },
        )
    }

    backup.importConfirm?.let { payload ->
        val declared = (backup.payloadCheck as? BackupPayloadCheck.Ready)?.declared
        SettingsConfirmDialog(
            title = "导入到本机？",
            body = buildString {
                append("会覆盖同 id 的记录。将导入 ${payload.length} 个字符的 JSON")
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
        SettingsConfirmDialog(
            title = "从 WebDAV 恢复？",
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
        SettingsConfirmDialog(
            title = "远程备份已更新",
            body = "服务器上的备份文件已被其他设备更新。选择「保留本机并覆盖」会用这台设备的数据覆盖它；" +
                "选择「使用远程版本」会先确认，再下载并覆盖同 id 的本机记录。",
            confirmText = "保留本机并覆盖",
            confirmVariant = ThreadButtonVariant.Danger,
            confirmEnabled = true,
            testTag = "settings-backup-webdav-conflict",
            onDismiss = { onEvent(SettingsBackupEvent.CancelWebDavConflict) },
            onConfirm = { onEvent(SettingsBackupEvent.WebDavKeepLocal) },
        ) {
            ThreadButton(
                text = "使用远程版本",
                onClick = { onEvent(SettingsBackupEvent.WebDavUseRemote) },
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                modifier = Modifier.testTag("settings-backup-webdav-use-remote"),
            )
        }
    }

    if (backup.clearConfigConfirm) {
        SettingsConfirmDialog(
            title = "清除 WebDAV 配置？",
            body = "只删除本机保存的地址与凭据；服务器上的备份文件不会被删除。" +
                "清除后「立即备份」和「从备份恢复」会被禁用，直到重新保存配置。",
            confirmText = "清除",
            confirmEnabled = !backup.anyRunning,
            testTag = "settings-backup-clear-config",
            onDismiss = { onEvent(SettingsBackupEvent.CancelClearConfig) },
            onConfirm = { onEvent(SettingsBackupEvent.ConfirmClearConfig) },
        )
    }

    storage.pending?.let { action ->
        SettingsConfirmDialog(
            title = "${action.label}？",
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
private fun SettingsConfirmDialog(
    title: String,
    body: String,
    confirmText: String,
    confirmEnabled: Boolean,
    testTag: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    confirmVariant: ThreadButtonVariant = ThreadButtonVariant.Danger,
    extraAction: (@Composable () -> Unit)? = null,
) {
    ThreadDialog(
        visible = true,
        onDismiss = onDismiss,
        title = title,
        modifier = Modifier.testTag(testTag),
        actions = {
            if (extraAction != null) extraAction()
            ThreadButton(
                text = "取消",
                onClick = onDismiss,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
            ThreadButton(
                text = confirmText,
                onClick = onConfirm,
                variant = confirmVariant,
                size = ThreadButtonSize.Small,
                enabled = confirmEnabled,
                modifier = Modifier.testTag("$testTag-confirm"),
            )
        },
    ) {
        BasicText(
            text = body,
            style = ThreadTheme.typography.body.copy(color = ThreadTheme.colors.inkSecondary),
            modifier = Modifier.padding(vertical = ThreadTheme.spacing.s8),
        )
    }
}
