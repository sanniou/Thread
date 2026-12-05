package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
internal fun SettingsMaintenanceSheetsV2(
    state: SettingsStateV2,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val backup = state.backup
    val storage = state.storage

    backup.importConfirm?.let { payload ->
        val declared = (backup.payloadCheck as? BackupPayloadCheckV2.Ready)?.declared
        SettingsConfirmSheetV2(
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
            onDismiss = { onEvent(SettingsBackupEventV2.CancelImport) },
            onConfirm = { onEvent(SettingsBackupEventV2.ConfirmImport) },
        )
    }

    if (backup.restoreConfirm) {
        SettingsConfirmSheetV2(
            title = "从 WebDAV 恢复？",
            subtitle = "会先下载再应用",
            body = "将读取已配置地址上的 JSON 并覆盖同 id 的本机记录。下载或解析失败时本机数据不变；" +
                "成功后无法撤销，建议先「立即备份」。",
            confirmText = "恢复",
            confirmEnabled = !backup.anyRunning,
            testTag = "settings-backup-restore",
            onDismiss = { onEvent(SettingsBackupEventV2.CancelRestore) },
            onConfirm = { onEvent(SettingsBackupEventV2.ConfirmRestore) },
        )
    }

    if (backup.clearConfigConfirm) {
        SettingsConfirmSheetV2(
            title = "清除 WebDAV 配置？",
            subtitle = "只删除本机保存的地址与凭据",
            body = "服务器上的备份文件不会被删除。清除后「立即备份」和「从备份恢复」会被禁用，直到重新保存配置。",
            confirmText = "清除",
            confirmEnabled = !backup.anyRunning,
            testTag = "settings-backup-clear-config",
            onDismiss = { onEvent(SettingsBackupEventV2.CancelClearConfig) },
            onConfirm = { onEvent(SettingsBackupEventV2.ConfirmClearConfig) },
        )
    }

    storage.pending?.let { action ->
        SettingsConfirmSheetV2(
            title = "${action.label}？",
            subtitle = "无法撤销",
            body = when (action) {
                StorageActionV2.ClearHistory -> "将删除全部浏览历史记录。数据库文件不一定变小：SQLite 通常复用已分配的页。"
                StorageActionV2.ClearDrafts -> "将丢弃所有尚未发布的草稿。已发布的内容与设置不受影响。"
                StorageActionV2.ClearImageCache -> "将删除图片缓存，下次打开图片会重新下载。"
            },
            confirmText = "清空",
            confirmEnabled = !storage.busy,
            testTag = "settings-storage",
            onDismiss = { onEvent(SettingsStorageEventV2.CancelClear) },
            onConfirm = { onEvent(SettingsStorageEventV2.ConfirmClear) },
        )
    }
}

@Composable
private fun SettingsConfirmSheetV2(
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
            style = ThreadThemeV2.typography.uiBody,
            color = ThreadThemeV2.colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = ThreadThemeV2.spacing.s6,
                vertical = ThreadThemeV2.spacing.s4,
            ),
        )
    }
}
