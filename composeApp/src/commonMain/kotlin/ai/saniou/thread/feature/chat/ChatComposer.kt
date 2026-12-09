package ai.saniou.thread.feature.chat

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonEmphasis
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.primitives.ThreadSearchGlyph
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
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
internal fun ChatComposerBar(
    state: ChatConversationState,
    onEvent: (ChatConversationEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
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
                    onEvent(ChatConversationEvent.Send)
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
                    onClick = { onEvent(ChatConversationEvent.RetryFailedSend) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                ThreadButton(
                    onClick = { onEvent(ChatConversationEvent.DiscardFailedSend) },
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
            ChatComposerAttachments(
                attachments = composer.attachments,
                onRemove = { onEvent(ChatConversationEvent.RemoveAttachment(it)) },
            )
        }
        if (composer.isEditing) {
            ChatComposerTarget(
                label = "正在编辑消息",
                onClear = { onEvent(ChatConversationEvent.CancelEdit) },
                clearDescription = "取消编辑",
            )
        }
        composer.threadTitle?.let { title ->
            ChatComposerTarget(
                label = "线程：$title",
                onClear = { onEvent(ChatConversationEvent.ClearThreadTarget) },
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
                size = ThreadAvatarSize.Sm,
                contentDescription = null,
            )
            if (state.attachmentsSupported) {
                ThreadIconButton(
                    contentDescription = "添加附件",
                    onClick = { onEvent(ChatConversationEvent.PickAttachment) },
                    enabled = !composer.sending,
                    size = ThreadIconButtonSize.Compact,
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
                    onValueChange = { onEvent(ChatConversationEvent.ComposerChanged(it)) },
                    modifier = Modifier.fillMaxWidth().testTag(COMPOSER_FIELD_TAG),
                    placeholder = when {
                        composer.isEditing -> "编辑消息…"
                        composer.threadId != null -> "回复线程…"
                        else -> "发消息…（Enter 换行，Ctrl/⌘+Enter 发送）"
                    },
                    appearance = ThreadTextFieldAppearance.Composer,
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
                onClick = { onEvent(ChatConversationEvent.Send) },
                enabled = composer.canSend,
                loading = composer.sending,
                emphasis = ThreadIconButtonEmphasis.Solid,
                size = ThreadIconButtonSize.Large,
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
internal fun ChatComposerAttachments(
    attachments: List<ChatPendingAttachment>,
    onRemove: (String) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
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
                        shape = RoundedCornerShape(ThreadTheme.radii.sm),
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
                    style = ThreadTheme.typography.micro,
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
                    size = ThreadIconButtonSize.Compact,
                ) {
                    Text("×", style = ThreadTheme.typography.label, color = colors.inkMuted)
                }
            }
        }
    }
}

@Composable
internal fun ChatComposerTarget(
    label: String,
    onClear: () -> Unit,
    clearDescription: String,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Text(
            text = label,
            style = ThreadTheme.typography.micro,
            color = colors.onAccentSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .background(
                    colors.accentSoft,
                    RoundedCornerShape(ThreadTheme.radii.xs),
                )
                .padding(horizontal = spacing.s2, vertical = 3.dp),
        )
        ThreadIconButton(
            contentDescription = clearDescription,
            onClick = onClear,
            size = ThreadIconButtonSize.Compact,
        ) {
            Text("×", style = ThreadTheme.typography.label, color = colors.inkMuted)
        }
    }
}

