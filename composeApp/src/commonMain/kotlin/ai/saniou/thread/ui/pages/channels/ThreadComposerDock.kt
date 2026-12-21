package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.thread.ComposerState
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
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
import androidx.compose.ui.unit.dp

/**
 * The one composer dock of the reader template (contract §7.2).
 *
 * It edits the shell store's own composer buffer and sends through `ThreadEvent.SendReply`,
 * which is the same `sendReply` port (`TopicRepository`/`PostActionConnector`) the shell dock
 * uses. The send button's enabled state is the store's own `canSend` rule (blank draft,
 * over-limit draft, failed attachment, locked topic, in-flight send), so it is never a
 * decorative disabled button. The character count appears only when the source declares a
 * `maxPostLength` and the draft is within 20 characters of it; `Ctrl+Enter` sends from inside
 * the field.
 *
 * The field draws its own 2dp focus ring (`ThreadField` → `threadFocusRing`). The dock floats
 * as a raised 12dp pill inset 16dp from the reader edges, so it has no flush top hairline. The
 * emoji glyph sits in the field's trailing slot (it inserts text, it is not a dock key), and
 * the send key is the board's 40dp accent circle with a paper-plane glyph.
 */
@Composable
internal fun ComposerDock(state: ThreadState, onEvent: (ThreadEvent) -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val composer = state.composer
    val dialect = state.dialect
    val canSend = composer.canSubmit(dialect, state.isLocked) && !composer.previewOpen
    val limit = dialect.maxPostLength
    val overLimit = composer.isOverLimit(dialect)
    var phrasesOpen by remember(state.header?.topicId) { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(spacing.s16)
            .testTag(ThreadChannelsTestTags.ComposerDock)
            .onPreviewKeyEvent { event ->
                val sends = event.type == KeyEventType.KeyDown &&
                    event.isCtrlPressed &&
                    event.key == Key.Enter
                if (!sends) {
                    false
                } else {
                    if (canSend) onEvent(ThreadEvent.SendReply)
                    true
                }
            },
    ) {
        ThreadSurface(
            modifier = Modifier.fillMaxWidth(),
            level = ThreadSurfaceLevel.Raised,
            shapeRadius = 12.dp,
            showHairline = true,
            contentPadding = spacing.s12,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.s6),
            ) {
                // An in-place edit replaces the reply targets: one buffer, one mode.
                if (composer.isEditing) {
                    ComposerEditingChip(state = state, composer = composer, onEvent = onEvent)
                }
                // A reference dialect (NMB) quotes with `>>No.<id>` in the body: its chip names
                // that reference instead of an `@name` the source never addresses.
                val targetChip = composer.replyToName?.let { "回复 @$it" }
                    ?: composer.quoteLabel?.takeIf { dialect.quotesByReference }
                if (targetChip != null && !composer.isEditing) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                    ) {
                        BasicText(
                            text = targetChip,
                            style = typography.meta.copy(color = colors.accent),
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ThreadIconButton(
                            contentDescription = "取消回复目标",
                            onClick = { onEvent(ThreadEvent.ClearComposerTarget) },
                            variant = ThreadIconButtonVariant.Plain,
                            size = ThreadIconButtonSize.Small,
                        ) {
                            ThreadIcon(name = ThreadIconName.Close)
                        }
                    }
                }
                // 悄悄话只在该账号被服务端确认为员工时才出现；静态能力不参与判断。
                if (dialect.supportsWhisper) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                    ) {
                        ThreadChip(
                            label = "悄悄话",
                            variant = ThreadChipVariant.Filter,
                            selected = composer.whisper,
                            enabled = !composer.sending,
                            onClick = {
                                onEvent(ThreadEvent.ComposerWhisperChanged(!composer.whisper))
                            },
                        )
                        BasicText(
                            text = "仅版主与管理员可见",
                            style = typography.label.copy(color = colors.inkMuted),
                            maxLines = 1,
                        )
                    }
                }
                // One dock row, exactly like the board: icon group · white pill field · blue send.
                ComposerAttachmentChips(composer = composer, onEvent = onEvent)
                if (composer.poll != null) {
                    ComposerPollSection(composer = composer, state = state, onEvent = onEvent)
                }
                if (composer.expanded) {
                    ComposerOptionsRow(composer = composer, state = state, onEvent = onEvent)
                    ComposerSuggestions(composer = composer, state = state, onEvent = onEvent)
                    if (phrasesOpen) {
                        ComposerPhrasesRow(composer = composer, onEvent = onEvent)
                    }
                }
                if (composer.error != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                    ) {
                        BasicText(
                            text = composer.error,
                            style = typography.meta.copy(color = colors.danger),
                            modifier = Modifier.weight(1f),
                        )
                        ThreadIconButton(
                            contentDescription = "关闭错误提示",
                            onClick = { onEvent(ThreadEvent.DismissComposerError) },
                            variant = ThreadIconButtonVariant.Plain,
                            size = ThreadIconButtonSize.Small,
                        ) {
                            ThreadIcon(name = ThreadIconName.Close)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    // Only the tools the dialect really accepts: a glyph that opens nothing is
                    // the kind of decoration the board never shows.
                    if (dialect.maxAttachments > 0) {
                        DockIcon(
                            icon = ThreadIconName.Attachment,
                            description = "添加附件",
                            enabled = !composer.sending && composer.canAddAttachment(dialect),
                            onClick = { onEvent(ThreadEvent.OpenAttachments) },
                        )
                    }
                    if (dialect.supportsMediaAttachments) {
                        DockIcon(
                            icon = ThreadIconName.Image,
                            description = "添加图片或视频",
                            enabled = !composer.sending && composer.canAddAttachment(dialect),
                            onClick = { onEvent(ThreadEvent.OpenMedia) },
                        )
                    }
                    if (dialect.supportsMentions) {
                        DockIcon(
                            icon = ThreadIconName.Mention,
                            description = "提及成员",
                            enabled = !composer.sending,
                            onClick = { onEvent(ThreadEvent.DraftChanged(insertMentionThread(composer.text))) },
                        )
                    }
                    if (dialect.supportsComposer) {
                        DockIcon(
                            icon = ThreadIconName.Preview,
                            description = "预览",
                            enabled = !composer.sending,
                            onClick = { onEvent(ThreadEvent.ToggleComposerPreview) },
                        )
                    }
                    if (composer.expanded) {
                        DockIcon(
                            icon = ThreadIconName.Toc,
                            description = "常用语",
                            enabled = !composer.sending,
                            onClick = { phrasesOpen = !phrasesOpen },
                        )
                        DockIcon(
                            icon = ThreadIconName.OpenInNew,
                            description = "全屏编辑",
                            enabled = !composer.sending,
                            onClick = { onEvent(ThreadEvent.ToggleComposerFullscreen) },
                        )
                        DockIcon(
                            icon = ThreadIconName.ChevronLeft,
                            description = "收起编辑区",
                            enabled = !composer.sending,
                            onClick = { onEvent(ThreadEvent.CollapseComposer) },
                        )
                    }
                    if (composer.previewOpen) {
                        ComposerPreview(composer = composer, modifier = Modifier.weight(1f))
                    } else {
                        ThreadField(
                            value = composer.text,
                            onValueChange = { text ->
                                if (!composer.expanded) onEvent(ThreadEvent.ExpandComposer)
                                onEvent(ThreadEvent.DraftChanged(text))
                                onComposerTextQueries(text, dialect.supportsMentions, dialect.supportsHashtags, onEvent)
                            },
                            modifier = Modifier.weight(1f),
                            type = if (composer.expanded) {
                                ThreadFieldType.Multiline
                            } else {
                                ThreadFieldType.SingleLine
                            },
                            placeholder = when {
                                composer.isEditing -> "编辑帖子内容…"
                                composer.replyToName != null -> "回复 @${composer.replyToName}…"
                                else -> "说点什么…"
                            },
                            errorMessage = composer.error,
                            enabled = !composer.sending,
                            fieldContentDescription = "回复内容",
                            trailing = if (dialect.supportsEmoticonTokens) {
                                {
                                    FieldEmojiGlyph(
                                        enabled = !composer.sending,
                                        onClick = { onEvent(ThreadEvent.ToggleEmojiPicker) },
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                    // The counter is a warning, not a readout: it appears only near the ceiling.
                    if (limit != null && limit - composer.text.length <= 20) {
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
                        onClick = { onEvent(ThreadEvent.SendReply) },
                    )
                }
                if (composer.expanded) {
                    if (composer.emojiOpen) {
                        ComposerEmojiPanel(composer = composer, onEvent = onEvent)
                    }
                    ComposerDraftStatusLabel(composer = composer)
                }
            }
        }
    }
    if (composer.warningOpen) {
        ComposerWarningDialog(
            onDismiss = { onEvent(ThreadEvent.ComposerWarningDismissed) },
            onConfirm = { onEvent(ThreadEvent.ComposerWarningConfirmed) },
        )
    }
    if (composer.fullscreen) {
        ComposerFullscreenDialog(state = state, onEvent = onEvent)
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
 * Emoji glyph inside the field's trailing slot. It is the same `ToggleEmojiPicker` event as
 * before, just placed where the board puts it: inside the pill, after the draft.
 */
@Composable
private fun FieldEmojiGlyph(enabled: Boolean, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(radii.sm))
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "表情" },
        contentAlignment = Alignment.Center,
    ) {
        ThreadIcon(
            name = ThreadIconName.Emoji,
            tint = if (enabled) colors.inkMuted else colors.inkDisabled,
        )
    }
}

/**
 * 40dp accent circle with a paper-plane glyph. Disabled keeps the shape but drops to a
 * translucent accent, so the dock never changes height when the draft becomes sendable.
 */
@Composable
private fun SendButton(enabled: Boolean, sending: Boolean, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val background = when {
        sending -> colors.accent.copy(alpha = 0.65f)
        enabled -> colors.accent
        else -> colors.accent.copy(alpha = 0.35f)
    }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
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
            Canvas(modifier = Modifier.size(18.dp)) {
                val unit = size.minDimension / 24f
                val plane = Path().apply {
                    moveTo(2f * unit, 21f * unit)
                    lineTo(23f * unit, 12f * unit)
                    lineTo(2f * unit, 3f * unit)
                    lineTo(2f * unit, 10f * unit)
                    lineTo(17f * unit, 12f * unit)
                    lineTo(2f * unit, 14f * unit)
                    close()
                }
                drawPath(path = plane, color = colors.onAccent)
            }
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
