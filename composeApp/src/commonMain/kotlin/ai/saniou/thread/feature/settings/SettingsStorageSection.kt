package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Settings -> 存储.
 *
 * Two measured rows (database files, image cache), then the three clears the app can
 * really perform. Nothing is estimated: a `null` measurement renders 无法读取 with an
 * explanation, and every action's banner states the bytes/rows the operation reported.
 * History and drafts are danger rows and go through the confirm sheet in
 * [SettingsPage]; the image cache is rebuildable, so it clears immediately.
 */
private val ClearOnExitOptions = listOf(false, true)

@Composable
internal fun SettingsStorageSection(
    storage: SettingsStorage,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = !storage.busy && !storage.loading
    Column(modifier = modifier.fillMaxWidth()) {
        when {
            storage.snapshot == null && storage.loadError != null -> StorageNote(
                "存储占用读取失败：${storage.loadError}",
                error = true,
            )

            storage.snapshot == null -> StorageNote("正在读取存储占用…")
            else -> {
                storage.loadError?.let { StorageNote("存储占用读取失败：$it", error = true) }
                SettingsStorageSizeRow(
                    title = "数据库文件",
                    meta = storage.snapshot?.databasePath.orEmpty(),
                    value = StorageFormat.bytes(storage.snapshot?.databaseBytes),
                    testTag = "settings-storage-database",
                )
                ThreadDivider(inset = ThreadDividerInset.Start16)
                SettingsStorageSizeRow(
                    title = "图片缓存",
                    meta = storage.snapshot?.imageCachePath.orEmpty(),
                    value = StorageFormat.bytes(storage.snapshot?.imageCacheBytes),
                    testTag = "settings-storage-image-cache",
                )
            }
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
        StorageActionRow(
            title = StorageAction.ClearImageCache.label,
            summary = "删除图片加载器已下载与已解码的缓存；下次打开图片会重新下载",
            enabled = enabled,
            running = storage.running == StorageAction.ClearImageCache,
            destructive = false,
            testTag = "settings-storage-clear-images",
            onClear = { onEvent(SettingsStorageEvent.ClearRequested(StorageAction.ClearImageCache)) },
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        StorageActionRow(
            title = StorageAction.ClearHistory.label,
            summary = "删除全部浏览历史；数据库文件是否缩小取决于 SQLite 是否归还空间",
            enabled = enabled,
            running = storage.running == StorageAction.ClearHistory,
            destructive = true,
            testTag = "settings-storage-clear-history",
            onClear = { onEvent(SettingsStorageEvent.ClearRequested(StorageAction.ClearHistory)) },
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        StorageActionRow(
            title = StorageAction.ClearDrafts.label,
            summary = "丢弃尚未发布的草稿；已发布的内容不受影响",
            enabled = enabled,
            running = storage.running == StorageAction.ClearDrafts,
            destructive = true,
            testTag = "settings-storage-clear-drafts",
            onClear = { onEvent(SettingsStorageEvent.ClearRequested(StorageAction.ClearDrafts)) },
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRow(
            title = "退出时清空图片缓存",
            summary = "关闭应用时删除已下载的图片；下次打开会重新下载。默认关闭，以免离线阅读失效。",
            options = ClearOnExitOptions,
            selected = storage.prefs.clearImageCacheOnExit,
            label = { enabled -> if (enabled) "开启" else "关闭" },
            onSelect = { onEvent(SettingsStorageEvent.ClearOnExitToggled(it)) },
            enabled = !storage.prefsSaving,
            testTag = "settings-storage-clear-on-exit",
        )
        storage.prefError?.let { message ->
            StorageNote("存储偏好未保存：$message", error = true)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThreadTheme.spacing.s5, vertical = ThreadTheme.spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            ThreadButton(
                onClick = { onEvent(SettingsStorageEvent.StorageRequested) },
                text = "重新测量",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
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
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = spacing.s5, vertical = spacing.s3)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = typography.uiBody, color = colors.ink, maxLines = 1)
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(text = value, style = typography.numeric, color = colors.inkSecondary, maxLines = 1)
    }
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
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = typography.uiBody,
                color = if (enabled || running) colors.ink else colors.inkDisabled,
                maxLines = 1,
            )
            Text(
                text = summary,
                style = typography.meta,
                color = if (enabled || running) colors.inkMuted else colors.inkDisabled,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ThreadButton(
            onClick = onClear,
            text = "清空",
            variant = if (destructive) ThreadButtonVariant.Destructive else ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Compact,
            enabled = enabled,
            loading = running,
            contentDescription = title,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun StorageNote(text: String, error: Boolean = false) {
    val colors = ThreadTheme.colors
    Text(
        text = text,
        style = ThreadTheme.typography.meta,
        color = if (error) colors.danger else colors.inkMuted,
        modifier = Modifier.padding(
            horizontal = ThreadTheme.spacing.s5,
            vertical = ThreadTheme.spacing.s4,
        ),
    )
}
