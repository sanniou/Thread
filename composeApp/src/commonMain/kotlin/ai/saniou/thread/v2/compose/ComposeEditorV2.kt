package ai.saniou.thread.v2.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadProgressBar
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2

@Composable
internal fun ComposeTitleFieldV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    ThreadTextField(
        value = state.title,
        onValueChange = { onEvent(ComposeEventV2.TitleChanged(it)) },
        label = "标题",
        placeholder = "给主题起一个标题",
        error = state.validation.title,
        enabled = !state.submitting,
        maxLength = ComposeLimitsV2.TITLE_MAX_LENGTH,
        fieldModifier = Modifier.testTag(COMPOSE_TITLE_FIELD_TAG),
    )
}

@Composable
internal fun ComposeBodyEditorV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
        ThreadTextField(
            value = state.body,
            onValueChange = { onEvent(ComposeEventV2.BodyChanged(it)) },
            label = "正文",
            placeholder = "写点什么…",
            error = state.validation.body,
            enabled = !state.submitting,
            singleLine = false,
            appearance = ThreadTextFieldAppearanceV2.Boxed,
            fieldModifier = Modifier.testTag(COMPOSE_BODY_FIELD_TAG),
        )
        state.attachment?.let { attachment ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(COMPOSE_ATTACHMENT_TAG),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadTag(
                    text = state.attachmentLabel ?: attachment.fileName,
                )
                ThreadIconButton(
                    contentDescription = "移除附件",
                    onClick = { onEvent(ComposeEventV2.AttachmentRemoved) },
                    enabled = !state.submitting,
                    size = ThreadIconButtonSizeV2.Compact,
                ) { Text("×", style = typography.label, color = colors.inkMuted) }
            }
        }
        if (state.showsUploadProgress) {
            ComposeUploadProgressV2(state = state)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.draftStatusLabel.isNotBlank()) {
                Text(
                    text = state.draftStatusLabel,
                    style = typography.meta,
                    color = if (state.draftStatus == ComposeDraftStatusV2.Error) {
                        colors.danger
                    } else {
                        colors.inkMuted
                    },
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Text(
                text = state.characterCountLabel,
                style = typography.numeric,
                color = if (state.characterCount > ComposeLimitsV2.BODY_MAX_LENGTH) {
                    colors.danger
                } else {
                    colors.inkMuted
                },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            if (state.selectedSource?.supportsAttachments == true) {
                ThreadButton(
                    onClick = { onEvent(ComposeEventV2.PickAttachment) },
                    text = if (state.attachment == null) "添加附件" else "更换附件",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = !state.submitting,
                )
            }
            if (state.hasDraftContent && !state.submitting) {
                ThreadButton(
                    onClick = { onEvent(ComposeEventV2.ClearDraft) },
                    text = "清除草稿",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
    }
}

/**
 * Honest upload state: a determinate bar only when the transport reported a byte
 * length, otherwise the indeterminate bar with the same "上传中" label. Submit stays
 * disabled for both because [ComposeStateV2.uploading] gates [ComposeStateV2.canSubmit].
 */
@Composable
private fun ComposeUploadProgressV2(state: ComposeStateV2) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(COMPOSE_UPLOAD_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.uploadLabel,
                style = typography.meta,
                color = colors.inkMuted,
                modifier = Modifier.weight(1f),
            )
            state.uploadTotalBytes?.takeIf { it > 0 }?.let { total ->
                Text(
                    text = "${attachmentSizeLabelV2((state.uploadedBytes ?: 0).toInt())} / " +
                        attachmentSizeLabelV2(total.toInt()),
                    style = typography.numeric,
                    color = colors.inkMuted,
                )
            }
        }
        ThreadProgressBar(fraction = state.uploadFraction)
    }
}
