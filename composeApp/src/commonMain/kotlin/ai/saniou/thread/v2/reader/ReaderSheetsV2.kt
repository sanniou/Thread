package ai.saniou.thread.v2.reader

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

@Composable
internal fun ReaderSourceSheetV2(
    dialog: ReaderSourceDialogV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadSheetScaffold(
        title = if (dialog.isEdit) "编辑订阅源" else "添加订阅源",
        subtitle = if (dialog.isEdit) {
            dialog.url
        } else {
            "支持 RSS、JSON 与 HTML；JSON/HTML 需填写选择器"
        },
        onDismiss = { onEvent(ReaderEventV2.DismissSourceDialog) },
        dismissContentDescription = "关闭订阅源表单",
        actions = {
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.DismissSourceDialog) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !dialog.saving,
            )
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.SaveSource) },
                text = if (dialog.isEdit) "保存" else "添加",
                size = ThreadButtonSize.Compact,
                loading = dialog.saving,
                enabled = dialog.supportsSubmit && !dialog.saving,
            )
        },
    ) {
        ThreadTextField(
            value = dialog.name,
            onValueChange = { onEvent(ReaderEventV2.DialogNameChanged(it)) },
            label = "名称",
            placeholder = "例如：少数派",
            enabled = !dialog.saving,
            contentDescription = "订阅源名称",
        )
        Spacer(Modifier.height(spacing.s4))
        ThreadTextField(
            value = dialog.url,
            onValueChange = { onEvent(ReaderEventV2.DialogUrlChanged(it)) },
            label = "订阅地址",
            placeholder = "https://example.com/feed.xml",
            enabled = !dialog.saving,
            contentDescription = "订阅地址",
        )
        Spacer(Modifier.height(spacing.s4))
        Text(
            text = "类型",
            style = typography.meta,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(spacing.s2))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            ReaderFeedTypeV2.entries.forEach { type ->
                ThreadChip(
                    label = type.label,
                    selected = dialog.type == type,
                    onClick = { onEvent(ReaderEventV2.DialogTypeChanged(type)) },
                )
            }
        }
        if (dialog.type.usesSelectors) {
            Spacer(Modifier.height(spacing.s4))
            ReaderSelectorEditorV2(dialog = dialog, onEvent = onEvent)
        }
        Spacer(Modifier.height(spacing.s4))
        ThreadTextField(
            value = dialog.description,
            onValueChange = { onEvent(ReaderEventV2.DialogDescriptionChanged(it)) },
            label = "描述（可选）",
            placeholder = "给这个订阅一句说明",
            enabled = !dialog.saving,
            contentDescription = "订阅描述",
        )
        dialog.error?.let { error ->
            Spacer(Modifier.height(spacing.s3))
            Text(
                text = error,
                style = typography.uiBody,
                color = colors.danger,
            )
        }
    }
}

/**
 * Ordered key/value selector editor. A blank or half-filled row is deliberately
 * kept in state until save so a mistyped pair is rejected, never dropped.
 */
@Composable
private fun ReaderSelectorEditorV2(
    dialog: ReaderSourceDialogV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Text(
        text = "选择器（${dialog.type.label}）",
        style = typography.meta,
        color = colors.inkSecondary,
    )
    Spacer(Modifier.height(spacing.s1))
    Text(
        text = "常用键：${dialog.type.selectorHintKeys.joinToString("、")}",
        style = typography.micro,
        color = colors.inkMuted,
    )
    Spacer(Modifier.height(spacing.s3))
    val keyHint = dialog.type.selectorHintKeys.firstOrNull().orEmpty()
    val valueHint = if (dialog.type == ReaderFeedTypeV2.Json) "$.items" else ".item"
    dialog.selectors.forEachIndexed { index, row ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadTextField(
                value = row.key,
                onValueChange = { onEvent(ReaderEventV2.DialogSelectorKeyChanged(index, it)) },
                label = if (index == 0) "键" else null,
                placeholder = keyHint,
                enabled = !dialog.saving,
                modifier = Modifier.weight(0.42f),
                contentDescription = "第 ${index + 1} 行选择器键",
            )
            ThreadTextField(
                value = row.value,
                onValueChange = { onEvent(ReaderEventV2.DialogSelectorValueChanged(index, it)) },
                label = if (index == 0) "值" else null,
                placeholder = valueHint,
                enabled = !dialog.saving,
                modifier = Modifier.weight(0.58f),
                contentDescription = "第 ${index + 1} 行选择器值",
            )
            ThreadIconButton(
                contentDescription = "删除第 ${index + 1} 行选择器",
                onClick = { onEvent(ReaderEventV2.RemoveSelectorRow(index)) },
                enabled = !dialog.saving,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text("×", style = typography.label)
            }
        }
        Spacer(Modifier.height(spacing.s2))
    }
    ThreadButton(
        onClick = { onEvent(ReaderEventV2.AddSelectorRow) },
        text = "添加选择器",
        variant = ThreadButtonVariant.Secondary,
        size = ThreadButtonSize.Compact,
        enabled = !dialog.saving,
    )
    if (dialog.error == null) {
        dialog.selectorError()?.let { message ->
            Spacer(Modifier.height(spacing.s2))
            Text(text = message, style = typography.meta, color = colors.warn)
        }
    }
}

@Composable
internal fun ReaderDeleteSheetV2(
    source: ReaderSourceV2,
    deleting: Boolean,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadSheetScaffold(
        title = "删除订阅源？",
        subtitle = source.name,
        onDismiss = { onEvent(ReaderEventV2.CancelDeleteSource) },
        dismissContentDescription = "取消删除",
        scrollable = false,
        actions = {
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.CancelDeleteSource) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !deleting,
            )
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.ConfirmDeleteSource) },
                text = "删除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                loading = deleting,
                enabled = !deleting,
            )
        },
    ) {
        Text(
            text = "删除后该订阅源及其已抓取的文章会从本机移除，此操作不可撤销。",
            style = typography.uiBody,
            color = colors.inkSecondary,
            modifier = Modifier.padding(
                horizontal = spacing.s1,
                vertical = spacing.s3,
            ),
        )
    }
}

@Composable
internal fun ReaderTransferSheetV2(
    transfer: ReaderTransferV2,
    busy: Boolean,
    message: String?,
    error: String?,
    onEvent: (ReaderEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadSheetScaffold(
        title = transfer.title,
        subtitle = if (transfer.isImport) {
            "粘贴 OPML 2.0 或 Thread JSON 订阅文件"
        } else {
            "生成后可复制保存"
        },
        onDismiss = { onEvent(ReaderEventV2.TransferDismiss) },
        dismissContentDescription = "关闭订阅传输",
        actions = {
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.TransferDismiss) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !busy,
            )
        },
    ) {
        Text(
            text = "格式",
            style = typography.meta,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(spacing.s2))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            ReaderTransferFormatV2.entries.forEach { format ->
                ThreadChip(
                    label = format.label,
                    selected = transfer.format == format,
                    onClick = {
                        onEvent(ReaderEventV2.TransferFormatChanged(format))
                    },
                )
            }
        }
        Spacer(Modifier.height(spacing.s4))
        ThreadTextField(
            value = transfer.payload,
            onValueChange = { onEvent(ReaderEventV2.TransferPayloadChanged(it)) },
            label = if (transfer.isImport) "订阅文件内容" else "导出内容",
            placeholder = if (transfer.isImport) "粘贴内容…" else "点「生成」后显示",
            readOnly = !transfer.isImport,
            singleLine = false,
            loading = busy,
            enabled = !busy,
        )
        Spacer(Modifier.height(spacing.s3))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
            ThreadButton(
                onClick = { onEvent(ReaderEventV2.TransferSubmit) },
                text = transfer.submitLabel,
                size = ThreadButtonSize.Compact,
                loading = busy,
                enabled = !busy,
            )
            if (!transfer.isImport && transfer.payload.isNotBlank()) {
                ThreadButton(
                    onClick = { onEvent(ReaderEventV2.TransferCopy) },
                    text = "复制",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = !busy,
                )
            }
        }
        message?.let {
            Spacer(Modifier.height(spacing.s3))
            Text(text = it, style = typography.uiBody, color = colors.ok)
        }
        error?.let {
            Spacer(Modifier.height(spacing.s3))
            Text(text = it, style = typography.uiBody, color = colors.danger)
        }
    }
}

