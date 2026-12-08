package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.v2.thread.ThreadEventV2
import ai.saniou.thread.v2.thread.ThreadStateV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/**
 * The one composer dock of the reader template (contract §7.2).
 *
 * It edits the v2 store's own composer buffer and sends through `ThreadEventV2.SendReply`,
 * which is the same `sendReply` port (`TopicRepository`/`PostActionConnector`) the v2 dock
 * uses. The send button's enabled state is the store's own `canSend` rule (blank draft,
 * over-limit draft, failed attachment, locked topic, in-flight send), so it is never a
 * decorative disabled button. The character count appears only when the source declares a
 * `maxPostLength`; `Ctrl+Enter` sends from inside the field.
 *
 * The field draws its own 2dp focus ring (`ThreadField` → `threadFocusRing`); the dock's only chrome
 * is the hairline on top, because the reader body scrolls under it.
 */
@Composable
internal fun ComposerDock(state: ThreadStateV2, onEvent: (ThreadEventV2) -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val composer = state.composer
    val dialect = state.dialect
    val canSend = composer.canSend(dialect, state.isLocked)
    val limit = dialect.maxPostLength
    val overLimit = composer.isOverLimit(dialect)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised)
            .testTag(ThreadChannelsTestTags.ComposerDock)
            .onPreviewKeyEvent { event ->
                val sends = event.type == KeyEventType.KeyDown &&
                    event.isCtrlPressed &&
                    event.key == Key.Enter
                if (!sends) {
                    false
                } else {
                    if (canSend) onEvent(ThreadEventV2.SendReply)
                    true
                }
            },
    ) {
        ThreadHairline()
        Column(
            modifier = Modifier.fillMaxWidth().padding(spacing.s16),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (composer.replyToName != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    BasicText(
                        text = "回复 @${composer.replyToName}",
                        style = typography.meta.copy(color = colors.accent),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ThreadIconButton(
                        contentDescription = "取消回复目标",
                        onClick = { onEvent(ThreadEventV2.ClearComposerTarget) },
                        variant = ThreadIconButtonVariant.Plain,
                        size = ThreadIconButtonSize.Small,
                    ) {
                        ThreadIcon(name = ThreadIconName.Close)
                    }
                }
            }
            // One dock row, exactly like the board: icon group · white pill field · blue send.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                // Only the tools the dialect really accepts: a glyph that opens nothing is
                // the kind of decoration the board never shows.
                if (dialect.supportsMediaAttachments || dialect.supportsComposer) {
                    DockIcon(
                        icon = ThreadIconName.Image,
                        description = "附件与图片",
                        enabled = !composer.sending,
                        onClick = { onEvent(ThreadEventV2.OpenAttachments) },
                    )
                }
                if (dialect.supportsEmoticonTokens) {
                    DockIcon(
                        icon = ThreadIconName.Emoji,
                        description = "表情",
                        enabled = !composer.sending,
                        onClick = { onEvent(ThreadEventV2.ToggleEmojiPicker) },
                    )
                }
                if (dialect.supportsMentions) {
                    DockIcon(
                        icon = ThreadIconName.Mention,
                        description = "提及成员",
                        enabled = !composer.sending,
                        onClick = { onEvent(ThreadEventV2.DraftChanged(insertMentionThread(composer.text))) },
                    )
                }
                if (dialect.supportsComposer) {
                    DockIcon(
                        icon = ThreadIconName.Preview,
                        description = "预览",
                        enabled = !composer.sending,
                        onClick = { onEvent(ThreadEventV2.ToggleComposerPreview) },
                    )
                }
                ThreadField(
                    value = composer.text,
                    onValueChange = { text -> onEvent(ThreadEventV2.DraftChanged(text)) },
                    modifier = Modifier.weight(1f),
                    type = ThreadFieldType.Multiline,
                    placeholder = "写一条回复…",
                    errorMessage = composer.error,
                    enabled = !composer.sending,
                    fieldContentDescription = "回复内容",
                )
                if (limit != null) {
                    BasicText(
                        text = "${composer.text.length}/$limit",
                        style = typography.meta.copy(
                            color = if (overLimit) colors.danger else colors.inkMuted,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                }
                SendButton(
                    enabled = canSend,
                    sending = composer.sending,
                    onClick = { onEvent(ThreadEventV2.SendReply) },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                if (composer.attachments.isNotEmpty()) {
                    BasicText(
                        text = "${composer.attachments.size} 个附件",
                        style = typography.meta.copy(color = colors.inkSecondary),
                        maxLines = 1,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                BasicText(
                    text = "Ctrl+Enter 发送",
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Appends the `@` token the source's own autocomplete watches for. */
private fun insertMentionThread(text: String): String =
    if (text.isEmpty() || text.last().isWhitespace()) "$text@" else "$text @"

/** Board dock glyph: 32dp square, ink-muted, no chrome until hover. */
@Composable
private fun DockIcon(
    icon: ThreadIconName,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(ThreadLayout.iconTouch)
            .clip(RoundedCornerShape(radii.sm))
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        ThreadIcon(
            name = icon,
            tint = if (enabled) colors.inkSecondary else colors.inkDisabled,
        )
    }
}

/**
 * Blue rounded-square send key. Disabled keeps the shape but drops to `accentMuted`, so the
 * dock never changes height when the draft becomes sendable.
 */
@Composable
private fun SendButton(enabled: Boolean, sending: Boolean, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    val background = when {
        sending -> colors.accent.copy(alpha = 0.65f)
        enabled -> colors.accent
        else -> colors.accent.copy(alpha = 0.35f)
    }
    Box(
        modifier = Modifier
            .size(ThreadLayout.sendButton)
            .clip(RoundedCornerShape(radii.md))
            .background(background)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = if (sending) "发送中" else "发送" },
        contentAlignment = Alignment.Center,
    ) {
        if (sending) {
            BasicText(
                text = "···",
                style = typography.heading.copy(color = colors.onAccent),
            )
        } else {
            ThreadIcon(name = ThreadIconName.Send, tint = colors.onAccent)
        }
    }
}

@Composable
internal fun LockedNotice() {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(modifier = Modifier.fillMaxWidth().background(colors.surfaceRaised)) {
        ThreadHairline()
        BasicText(
            text = "主题已锁定，不能回复。",
            style = ThreadTheme.typography.meta.copy(color = colors.inkMuted),
            modifier = Modifier.padding(horizontal = spacing.s16, vertical = spacing.s12),
        )
    }
}
