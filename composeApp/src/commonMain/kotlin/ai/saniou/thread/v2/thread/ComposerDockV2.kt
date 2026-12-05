package ai.saniou.thread.v2.thread

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonEmphasisV2
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/**
 * C36 ComposerDock: 64 collapsed / 220 expanded.
 *
 * Send is always visible and inside the IME-safe area (`imePadding()` on this
 * dock, never on the page). Enter inserts a newline; Ctrl/⌘+Enter sends. The
 * draft text survives collapse because it lives in [ThreadStateV2.composer].
 */
@Composable
internal fun ComposerDockV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window
    val composer = state.composer
    val dialect = state.dialect
    val sendLabel = when {
        composer.sending -> "正在保存"
        composer.isEditing -> "保存修改"
        else -> "发送回复"
    }
    val height by animateDpAsState(
        targetValue = if (composer.expanded) {
            window.panes.composerExpanded
        } else {
            window.panes.composerCollapsed
        },
        animationSpec = ThreadThemeV2.motion.tweenSpec(ThreadThemeV2.motion.paneMs),
        label = "composer-dock-height",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
            .imePadding()
            .onPreviewKeyEvent { event ->
                val sendCombo = event.type == KeyEventType.KeyDown &&
                    event.key == Key.Enter &&
                    (event.isCtrlPressed || event.isMetaPressed)
                if (sendCombo) {
                    onEvent(ThreadEventV2.SendReply)
                    true
                } else {
                    false
                }
            },
    ) {
        ai.saniou.coreui.v2.primitives.ThreadDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = height)
                .padding(horizontal = spacing.s5, vertical = spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            if (composer.isEditing) {
                Row(
                    modifier = Modifier.heightIn(min = 28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    val target = composer.editingPostId.orEmpty()
                    val label = state.post(target)?.let { state.identityLabel(it) } ?: "帖子"
                    ThreadTag(text = "正在编辑 $label")
                    ThreadIconButton(
                        contentDescription = "取消编辑",
                        onClick = { onEvent(ThreadEventV2.CancelEdit) },
                        enabled = !composer.sending,
                        size = ThreadIconButtonSizeV2.Compact,
                    ) { Text("×", style = typography.label, color = colors.inkMuted) }
                }
            }
            if (composer.quotePostId != null || composer.replyToPostId != null) {
                Row(
                    modifier = Modifier.heightIn(min = 28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    val target = composer.quoteLabel
                        ?: composer.replyToName?.let { "回复 @$it" }
                        ?: "回复"
                    ThreadTag(text = target)
                    ThreadIconButton(
                        contentDescription = "移除回复目标",
                        onClick = { onEvent(ThreadEventV2.ClearComposerTarget) },
                        size = ThreadIconButtonSizeV2.Compact,
                    ) { Text("×", style = typography.label, color = colors.inkMuted) }
                }
            }
            composer.attachment?.let { attachment ->
                Row(
                    modifier = Modifier.heightIn(min = 28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    ThreadTag(text = composer.attachmentLabel ?: attachment.fileName)
                    ThreadIconButton(
                        contentDescription = "移除附件",
                        onClick = { onEvent(ThreadEventV2.AttachmentRemoved) },
                        enabled = !composer.sending,
                        size = ThreadIconButtonSizeV2.Compact,
                    ) { Text("×", style = typography.label, color = colors.inkMuted) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadAvatar(
                    name = composer.replyToName ?: "我",
                    size = ThreadAvatarSizeV2.Sm,
                    contentDescription = null,
                )
                ThreadTextField(
                    value = composer.text,
                    onValueChange = { text ->
                        if (!composer.expanded) onEvent(ThreadEventV2.ExpandComposer)
                        onEvent(ThreadEventV2.DraftChanged(text))
                    },
                    modifier = Modifier.weight(1f),
                    placeholder = when {
                        composer.isEditing -> "编辑帖子内容…"
                        composer.replyToName != null -> "回复 @${composer.replyToName}…"
                        else -> "回复主题…"
                    },
                    appearance = ThreadTextFieldAppearanceV2.Composer,
                    singleLine = !composer.expanded,
                    error = composer.error,
                    contentDescription = "回复内容",
                    fieldModifier = Modifier.heightIn(min = 44.dp, max = 120.dp),
                )
                val submitEnabled = composer.canSubmit(dialect, state.isLocked)
                ThreadIconButton(
                    contentDescription = sendLabel,
                    onClick = { onEvent(ThreadEventV2.SendReply) },
                    enabled = submitEnabled,
                    loading = composer.sending,
                    emphasis = ThreadIconButtonEmphasisV2.Solid,
                    size = ThreadIconButtonSizeV2.Large,
                ) {
                    Text(
                        text = if (composer.isEditing) "保存" else "➤",
                        style = if (composer.isEditing) {
                            typography.label
                        } else {
                            typography.sectionTitle
                        },
                        color = if (submitEnabled) colors.onAccent else colors.inkDisabled,
                    )
                }
            }
            if (composer.expanded) {
                if (composer.emojiOpen) {
                    ComposerEmojiPanelV2(state = state, onEvent = onEvent)
                }
                ComposerToolbarV2(state = state, onEvent = onEvent)
            }
        }
    }
}

@Composable
private fun ComposerToolbarV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val composer = state.composer
    val dialect = state.dialect
    val limit = dialect.maxPostLength
    val overLimit = composer.isOverLimit(dialect)

    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        if (dialect.maxAttachments > 0) {
            ThreadIconButton(
                contentDescription = "添加附件",
                onClick = { onEvent(ThreadEventV2.OpenAttachments) },
                size = ThreadIconButtonSizeV2.Compact,
            ) { Text("🖼", style = typography.label) }
        }
        // The picker is not gated on `supportsEmoticonTokens`: the 颜文字 tab is plain text
        // and works on every source. Only the Tieba `#(name)` tab inside is gated.
        ThreadIconButton(
            contentDescription = if (composer.emojiOpen) "收起表情" else "表情",
            onClick = { onEvent(ThreadEventV2.ToggleEmojiPicker) },
            selected = composer.emojiOpen,
            size = ThreadIconButtonSizeV2.Compact,
        ) { Text("😀", style = typography.label) }
        Spacer(Modifier.weight(1f))
        Text(
            text = draftStatusLabel(composer.draftStatus),
            style = typography.micro,
            color = colors.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (limit != null) {
            Spacer(Modifier.width(spacing.s3))
            Text(
                text = "${composer.text.length}/$limit",
                style = typography.numeric,
                color = if (overLimit) colors.danger else colors.inkMuted,
            )
        }
    }
}

private fun draftStatusLabel(status: DraftStatusV2): String = when (status) {
    DraftStatusV2.Idle -> ""
    DraftStatusV2.Saving -> "保存中…"
    DraftStatusV2.Saved -> "已保存 · 刚刚"
    DraftStatusV2.Failed -> "草稿保存失败"
}
