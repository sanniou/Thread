package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.settings.SettingsEvent
import ai.saniou.thread.feature.settings.SettingsStorage
import ai.saniou.thread.feature.settings.SettingsStorageEvent
import ai.saniou.thread.feature.settings.StorageAction
import ai.saniou.thread.feature.settings.StorageFormat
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
import androidx.compose.ui.unit.dp

/** 存储: two measured rows, three real clears and the clear-on-exit preference. */
@Composable
internal fun SettingsStoragePanel(
    storage: SettingsStorage,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = !storage.busy && !storage.loading
    Column(modifier = modifier.fillMaxWidth()) {
        PanelTitle("存储", "数据库与图片缓存的真实占用；清理只删除你选择的内容")

        when {
            storage.snapshot == null && storage.loadError != null ->
                SettingsNote("存储占用读取失败：${storage.loadError}", error = true)
            storage.snapshot == null -> SettingsNote("正在读取存储占用…")
            else -> {
                storage.loadError?.let { SettingsNote("存储占用读取失败：$it", error = true) }
                SettingsStorageSizeRow(
                    title = "数据库文件",
                    meta = storage.snapshot?.databasePath.orEmpty(),
                    value = StorageFormat.bytes(storage.snapshot?.databaseBytes),
                    testTag = "settings-storage-database",
                )
                ThreadHairline()
                SettingsStorageSizeRow(
                    title = "图片缓存",
                    meta = storage.snapshot?.imageCachePath.orEmpty(),
                    value = StorageFormat.bytes(storage.snapshot?.imageCacheBytes),
                    testTag = "settings-storage-image-cache",
                )
            }
        }

        ThreadHairline()
        StorageActionRow(
            title = StorageAction.ClearImageCache.label,
            summary = "删除图片加载器已下载与已解码的缓存；下次打开图片会重新下载",
            enabled = enabled,
            running = storage.running == StorageAction.ClearImageCache,
            destructive = false,
            testTag = "settings-storage-clear-images",
            onClear = { onEvent(SettingsStorageEvent.ClearRequested(StorageAction.ClearImageCache)) },
        )
        ThreadHairline()
        StorageActionRow(
            title = StorageAction.ClearHistory.label,
            summary = "删除全部浏览历史；数据库文件是否缩小取决于 SQLite 是否归还空间",
            enabled = enabled,
            running = storage.running == StorageAction.ClearHistory,
            destructive = true,
            testTag = "settings-storage-clear-history",
            onClear = { onEvent(SettingsStorageEvent.ClearRequested(StorageAction.ClearHistory)) },
        )
        ThreadHairline()
        StorageActionRow(
            title = StorageAction.ClearDrafts.label,
            summary = "丢弃尚未发布的草稿；已发布的内容不受影响",
            enabled = enabled,
            running = storage.running == StorageAction.ClearDrafts,
            destructive = true,
            testTag = "settings-storage-clear-drafts",
            onClear = { onEvent(SettingsStorageEvent.ClearRequested(StorageAction.ClearDrafts)) },
        )

        ThreadHairline()
        SettingsOptionRow(
            title = "退出时清空图片缓存",
            summary = "关闭应用时删除已下载的图片；下次打开会重新下载。默认关闭，以免离线阅读失效。",
            options = listOf(false, true),
            selected = storage.prefs.clearImageCacheOnExit,
            label = { on -> if (on) "开启" else "关闭" },
            onSelect = { onEvent(SettingsStorageEvent.ClearOnExitToggled(it)) },
            enabled = !storage.prefsSaving,
            testTag = "settings-storage-clear-on-exit",
        )
        storage.prefError?.let { message ->
            SettingsNote("存储偏好未保存：$message", error = true)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = ThreadTheme.spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            ThreadButton(
                text = "重新测量",
                onClick = { onEvent(SettingsStorageEvent.StorageRequested) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = !storage.busy,
                loading = storage.loading,
                modifier = Modifier.testTag("settings-storage-refresh"),
            )
        }

        storage.feedback?.let { feedback ->
            SettingsInlineBanner(
                message = feedback.message,
                isError = feedback.isError,
                onDismiss = { onEvent(SettingsStorageEvent.DismissStorageFeedback) },
                modifier = Modifier.testTag("settings-storage-feedback"),
            )
        }
    }
}

@Composable
private fun SettingsStorageSizeRow(
    title: String,
    meta: String,
    value: String,
    testTag: String,
) {
    ThreadRow(
        title = title,
        meta = meta.ifBlank { null },
        trailing = {
            androidx.compose.foundation.text.BasicText(
                text = value,
                style = ThreadTheme.typography.tabular(ThreadTheme.typography.body).copy(color = ThreadTheme.colors.inkSecondary),
            )
        },
        modifier = Modifier.testTag(testTag),
    )
}

@Composable
private fun StorageActionRow(
    title: String,
    summary: String,
    enabled: Boolean,
    running: Boolean,
    destructive: Boolean,
    testTag: String,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(
                horizontal = ThreadTheme.spacing.s4,
                vertical = ThreadTheme.spacing.s8,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SettingsLabel(title = title, summary = summary, enabled = enabled || running)
        }
        ThreadButton(
            text = "清空",
            onClick = onClear,
            variant = if (destructive) ThreadButtonVariant.Danger else ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
            enabled = enabled,
            loading = running,
            contentDescription = title,
            modifier = Modifier.testTag(testTag),
        )
    }
}
