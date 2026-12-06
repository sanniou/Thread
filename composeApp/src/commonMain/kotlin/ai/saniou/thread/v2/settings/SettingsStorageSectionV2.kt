package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
 * [SettingsPageV2]; the image cache is rebuildable, so it clears immediately.
 */
private val ClearOnExitOptionsV2 = listOf(false, true)

@Composable
internal fun SettingsStorageSectionV2(
    storage: SettingsStorageV2,
    onEvent: (SettingsEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = !storage.busy && !storage.loading
    Column(modifier = modifier.fillMaxWidth()) {
        when {
            storage.snapshot == null && storage.loadError != null -> StorageNoteV2(
                "存储占用读取失败：${storage.loadError}",
                error = true,
            )

            storage.snapshot == null -> StorageNoteV2("正在读取存储占用…")
            else -> {
                storage.loadError?.let { StorageNoteV2("存储占用读取失败：$it", error = true) }
                SettingsStorageSizeRowV2(
                    title = "数据库文件",
                    meta = storage.snapshot?.databasePath.orEmpty(),
                    value = StorageFormatV2.bytes(storage.snapshot?.databaseBytes),
                    testTag = "settings-storage-database",
                )
                ThreadDivider(inset = ThreadDividerInset.Start16)
                SettingsStorageSizeRowV2(
                    title = "图片缓存",
                    meta = storage.snapshot?.imageCachePath.orEmpty(),
                    value = StorageFormatV2.bytes(storage.snapshot?.imageCacheBytes),
                    testTag = "settings-storage-image-cache",
                )
            }
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
        StorageActionRowV2(
            title = StorageActionV2.ClearImageCache.label,
            summary = "删除图片加载器已下载与已解码的缓存；下次打开图片会重新下载",
            enabled = enabled,
            running = storage.running == StorageActionV2.ClearImageCache,
            destructive = false,
            testTag = "settings-storage-clear-images",
            onClear = { onEvent(SettingsStorageEventV2.ClearRequested(StorageActionV2.ClearImageCache)) },
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        StorageActionRowV2(
            title = StorageActionV2.ClearHistory.label,
            summary = "删除全部浏览历史；数据库文件是否缩小取决于 SQLite 是否归还空间",
            enabled = enabled,
            running = storage.running == StorageActionV2.ClearHistory,
            destructive = true,
            testTag = "settings-storage-clear-history",
            onClear = { onEvent(SettingsStorageEventV2.ClearRequested(StorageActionV2.ClearHistory)) },
        )
        ThreadDivider(inset = ThreadDividerInset.Start16)
        StorageActionRowV2(
            title = StorageActionV2.ClearDrafts.label,
            summary = "丢弃尚未发布的草稿；已发布的内容不受影响",
            enabled = enabled,
            running = storage.running == StorageActionV2.ClearDrafts,
            destructive = true,
            testTag = "settings-storage-clear-drafts",
            onClear = { onEvent(SettingsStorageEventV2.ClearRequested(StorageActionV2.ClearDrafts)) },
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsChoiceRowV2(
            title = "退出时清空图片缓存",
            summary = "关闭应用时删除已下载的图片；下次打开会重新下载。默认关闭，以免离线阅读失效。",
            options = ClearOnExitOptionsV2,
            selected = storage.prefs.clearImageCacheOnExit,
            label = { enabled -> if (enabled) "开启" else "关闭" },
            onSelect = { onEvent(SettingsStorageEventV2.ClearOnExitToggled(it)) },
            enabled = !storage.prefsSaving,
            testTag = "settings-storage-clear-on-exit",
        )
        storage.prefError?.let { message ->
            StorageNoteV2("存储偏好未保存：$message", error = true)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ThreadThemeV2.spacing.s5, vertical = ThreadThemeV2.spacing.s3),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            ThreadButton(
                onClick = { onEvent(SettingsStorageEventV2.StorageRequested) },
                text = "重新测量",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !storage.busy,
                loading = storage.loading,
                modifier = Modifier.testTag("settings-storage-refresh"),
            )
        }

        storage.feedback?.let { feedback ->
            SettingsInlineBannerV2(
                message = feedback.message,
                isError = feedback.isError,
                onDismiss = { onEvent(SettingsStorageEventV2.DismissStorageFeedback) },
                modifier = Modifier.testTag("settings-storage-feedback"),
            )
        }
    }
}

@Composable
private fun SettingsStorageSizeRowV2(
    title: String,
    meta: String,
    value: String,
    testTag: String,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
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
private fun StorageActionRowV2(
    title: String,
    summary: String,
    enabled: Boolean,
    running: Boolean,
    destructive: Boolean,
    testTag: String,
    onClear: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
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
private fun StorageNoteV2(text: String, error: Boolean = false) {
    val colors = ThreadThemeV2.colors
    Text(
        text = text,
        style = ThreadThemeV2.typography.meta,
        color = if (error) colors.danger else colors.inkMuted,
        modifier = Modifier.padding(
            horizontal = ThreadThemeV2.spacing.s5,
            vertical = ThreadThemeV2.spacing.s4,
        ),
    )
}
