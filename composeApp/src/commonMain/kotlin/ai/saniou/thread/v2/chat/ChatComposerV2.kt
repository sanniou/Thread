package ai.saniou.thread.v2.chat

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonEmphasisV2
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadSearchGlyphV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/* ------------------------------------------------------------------------- */
/* Composer                                                                   */
/* ------------------------------------------------------------------------- */

@Composable
internal fun ChatComposerBarV2(
    state: ChatConversationStateV2,
    onEvent: (ChatConversationEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val composer = state.composer
    val failed = composer.failed

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .imePadding()
            .onPreviewKeyEvent { event ->
                val sendCombo = event.type == KeyEventType.KeyDown &&
                    event.key == Key.Enter &&
                    (event.isCtrlPressed || event.isMetaPressed)
                if (sendCombo) {
                    onEvent(ChatConversationEventV2.Send)
                    true
                } else {
                    false
                }
            },
    ) {
        ThreadDivider()
        if (failed != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.dangerSoft)
                    .padding(start = spacing.s5, end = spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = if (failed.threadId != null) {
                        "线程回复发送失败"
                    } else {
                        "消息发送失败"
                    },
                    style = typography.meta,
                    color = colors.danger,
                    modifier = Modifier.weight(1f),
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEventV2.RetryFailedSend) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEventV2.DiscardFailedSend) },
                    text = "丢弃",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
        state.typingLabel?.let { label ->
            Text(
                text = label,
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s5, vertical = spacing.s1)
                    .testTag(TYPING_LABEL_TAG),
            )
        }
        if (composer.attachments.isNotEmpty()) {
            ChatComposerAttachmentsV2(
                attachments = composer.attachments,
                onRemove = { onEvent(ChatConversationEventV2.RemoveAttachment(it)) },
            )
        }
        if (composer.isEditing) {
            ChatComposerTargetV2(
                label = "正在编辑消息",
                onClear = { onEvent(ChatConversationEventV2.CancelEdit) },
                clearDescription = "取消编辑",
            )
        }
        composer.threadTitle?.let { title ->
            ChatComposerTargetV2(
                label = "线程：$title",
                onClear = { onEvent(ChatConversationEventV2.ClearThreadTarget) },
                clearDescription = "取消线程回复",
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s5, vertical = spacing.s2),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadAvatar(
                name = "我",
                size = ThreadAvatarSizeV2.Sm,
                contentDescription = null,
            )
            if (state.attachmentsSupported) {
                ThreadIconButton(
                    contentDescription = "添加附件",
                    onClick = { onEvent(ChatConversationEventV2.PickAttachment) },
                    enabled = !composer.sending,
                    size = ThreadIconButtonSizeV2.Compact,
                    modifier = Modifier.testTag(ATTACH_BUTTON_TAG),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AttachFile,
                        contentDescription = null,
                        tint = colors.inkSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                ThreadTextField(
                    value = composer.text,
                    onValueChange = { onEvent(ChatConversationEventV2.ComposerChanged(it)) },
                    modifier = Modifier.fillMaxWidth().testTag(COMPOSER_FIELD_TAG),
                    placeholder = when {
                        composer.isEditing -> "编辑消息…"
                        composer.threadId != null -> "回复线程…"
                        else -> "发消息…（Enter 换行，Ctrl/⌘+Enter 发送）"
                    },
                    appearance = ThreadTextFieldAppearanceV2.Composer,
                    singleLine = false,
                    readOnly = composer.sending,
                    contentDescription = "消息内容",
                    fieldModifier = Modifier.heightIn(min = 44.dp, max = 140.dp),
                )
                Text(
                    text = if (composer.isEditing) {
                        "Enter 换行 · Ctrl/⌘+Enter 保存"
                    } else {
                        "Enter 换行 · Ctrl/⌘+Enter 发送"
                    },
                    style = typography.micro,
                    color = colors.inkMuted,
                )
            }
            ThreadIconButton(
                contentDescription = when {
                    composer.isEditing -> "保存修改"
                    composer.sending -> "正在发送"
                    else -> "发送消息"
                },
                onClick = { onEvent(ChatConversationEventV2.Send) },
                enabled = composer.canSend,
                loading = composer.sending,
                emphasis = ThreadIconButtonEmphasisV2.Solid,
                size = ThreadIconButtonSizeV2.Large,
                modifier = Modifier.testTag(SEND_BUTTON_TAG),
            ) {
                Text(
                    text = "➤",
                    style = typography.sectionTitle,
                    color = if (composer.canSend) colors.onAccent else colors.inkDisabled,
                )
            }
        }
    }
}

@Composable
internal fun ChatComposerAttachmentsV2(
    attachments: List<ChatPendingAttachmentV2>,
    onRemove: (String) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s1),
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        attachments.forEach { attachment ->
            Row(
                modifier = Modifier
                    .background(
                        color = if (attachment.failed != null) {
                            colors.dangerSoft
                        } else {
                            colors.surfaceSunken
                        },
                        shape = RoundedCornerShape(ThreadThemeV2.radii.sm),
                    )
                    .padding(start = spacing.s3, end = spacing.s1, top = 4.dp, bottom = 4.dp)
                    .testTag("chat-attachment-${attachment.localId}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                Text(
                    text = buildString {
                        append(attachment.fileName)
                        attachment.sizeLabel.takeIf { it.isNotBlank() }?.let {
                            append(" · ").append(it)
                        }
                        append(" · ").append(
                            when {
                                attachment.failed != null -> "上传失败"
                                attachment.uploading && attachment.progressFraction != null ->
                                    "${(attachment.progressFraction * 100).toInt()}%"
                                attachment.uploading -> "上传中…"
                                else -> "已就绪"
                            },
                        )
                    },
                    style = ThreadThemeV2.typography.micro,
                    color = if (attachment.failed != null) {
                        colors.danger
                    } else {
                        colors.inkSecondary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                ThreadIconButton(
                    contentDescription = "移除附件 ${attachment.fileName}",
                    onClick = { onRemove(attachment.localId) },
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Text("×", style = ThreadThemeV2.typography.label, color = colors.inkMuted)
                }
            }
        }
    }
}

@Composable
internal fun ChatComposerTargetV2(
    label: String,
    onClear: () -> Unit,
    clearDescription: String,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Text(
            text = label,
            style = ThreadThemeV2.typography.micro,
            color = colors.onAccentSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .background(
                    colors.accentSoft,
                    RoundedCornerShape(ThreadThemeV2.radii.xs),
                )
                .padding(horizontal = spacing.s2, vertical = 3.dp),
        )
        ThreadIconButton(
            contentDescription = clearDescription,
            onClick = onClear,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text("×", style = ThreadThemeV2.typography.label, color = colors.inkMuted)
        }
    }
}

