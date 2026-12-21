package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadDialog
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.compose.ComposePoll
import ai.saniou.thread.feature.thread.ComposerState
import ai.saniou.thread.feature.thread.DraftStatus
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.ui.pages.compose.ComposeEmojiRow
import ai.saniou.thread.ui.pages.compose.ThreadComposePollEditor
import ai.saniou.thread.ui.pages.compose.composePollIssue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Tag of the risk notice shown before the first send on a source that requires one. */
const val ComposeWarningTag: String = "thread-composer-warning"

/** Tag of the reply dock's attachment chips. */
const val ComposerAttachmentsTag: String = "thread-composer-attachments"

/** Tag of the reply dock's inline preview body. */
const val ComposerPreviewTag: String = "thread-composer-preview"

/**
 * The risk notice shown before the first send on a source that requires it (Tieba).
 *
 * It is a gate, not a banner: the reducer holds the submit until 继续发送, and 取消 keeps the
 * whole draft. The copy names the real consequence instead of a vague warning.
 */
@Composable
internal fun ComposerWarningDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    ThreadDialog(
        visible = true,
        onDismiss = onDismiss,
        title = "第三方客户端提示",
        dismissContentDescription = "关闭提示",
        actions = {
            ThreadButton(
                text = "取消",
                onClick = onDismiss,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
            ThreadButton(
                text = "继续发送",
                onClick = onConfirm,
                size = ThreadButtonSize.Small,
            )
        },
    ) {
        BasicText(
            text = "当前内容通过第三方客户端发送。使用第三方客户端发帖可能违反站点的用户协议，" +
                "并可能被风控限制。继续即表示你了解这一风险；也可以改用官方客户端发布。",
            style = typography.body.copy(color = colors.inkSecondary),
            modifier = Modifier.fillMaxWidth().testTag(ComposeWarningTag),
        )
    }
}

/**
 * 编辑中的楼层: the dock turned into an in-place editor.
 *
 * The reducer owns the mode; this chip names the floor and offers the one escape (取消编辑),
 * which keeps the text so an accidental tap never loses typed work.
 */
@Composable
internal fun ComposerEditingChip(
    state: ThreadState,
    composer: ComposerState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val target = composer.editingPostId.orEmpty()
    val label = state.post(target)?.let { state.identityLabel(it) } ?: "帖子"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        BasicText(
            text = "正在编辑 $label",
            style = typography.meta.copy(color = colors.accent),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        ThreadIconButton(
            contentDescription = "取消编辑",
            onClick = { onEvent(ThreadEvent.CancelEdit) },
            variant = ThreadIconButtonVariant.Plain,
            size = ThreadIconButtonSize.Small,
            enabled = !composer.sending,
        ) {
            ThreadIcon(name = ThreadIconName.Close)
        }
    }
}

/**
 * 附件: every picked file with its real name and size, a failure note plus 重试 when its
 * upload failed, and one remove key. A failed chip blocks submit in the reducer; the row
 * never hides it, because a silently dropped file is the worst possible outcome.
 */
@Composable
internal fun ComposerAttachmentChips(
    composer: ComposerState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    if (composer.attachments.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ComposerAttachmentsTag),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        composer.attachments.forEachIndexed { index, chip ->
            Row(
                modifier = Modifier.heightIn(min = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                BasicText(
                    text = chip.label,
                    style = typography.meta.copy(color = colors.ink),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (chip.failed) {
                    BasicText(
                        text = "上传失败",
                        style = typography.label.copy(color = colors.danger),
                        maxLines = 1,
                    )
                    ThreadButton(
                        text = "重试",
                        onClick = { onEvent(ThreadEvent.AttachmentRetried(index)) },
                        variant = ThreadButtonVariant.Ghost,
                        size = ThreadButtonSize.Small,
                        enabled = !composer.sending,
                    )
                }
                ThreadIconButton(
                    contentDescription = "移除附件 ${chip.attachment.fileName}",
                    onClick = { onEvent(ThreadEvent.AttachmentRemoved(index)) },
                    variant = ThreadIconButtonVariant.Plain,
                    size = ThreadIconButtonSize.Small,
                    enabled = !composer.sending,
                ) {
                    ThreadIcon(name = ThreadIconName.Close)
                }
            }
        }
    }
}

/**
 * Per-post options of a source that declares them: 水印 / 原图 / 作者.
 *
 * Each chip only exists where the dialect carries the field, so a source that ignores the
 * option never shows a control whose value would be dropped at submit time.
 */
@Composable
internal fun ComposerOptionsRow(
    composer: ComposerState,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val dialect = state.dialect
    if (!dialect.supportsWatermark && !dialect.supportsOriginalImage &&
        !dialect.supportsAnonymousAuthor
    ) {
        return
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s6),
        ) {
            if (dialect.supportsWatermark) {
                ThreadChip(
                    label = "添加水印",
                    selected = composer.water,
                    enabled = !composer.sending,
                    onClick = { onEvent(ThreadEvent.ComposerWaterChanged(!composer.water)) },
                )
            }
            if (dialect.supportsOriginalImage) {
                ThreadChip(
                    label = "原图",
                    selected = composer.original,
                    enabled = !composer.sending,
                    onClick = { onEvent(ThreadEvent.ComposerOriginalChanged(!composer.original)) },
                )
            }
        }
        if (dialect.supportsAnonymousAuthor) {
            ThreadField(
                value = composer.authorName,
                onValueChange = { onEvent(ThreadEvent.ComposerAuthorChanged(it)) },
                type = ThreadFieldType.SingleLine,
                placeholder = "作者（可选）",
                helper = "留空用当前账号",
                enabled = !composer.sending,
                fieldContentDescription = "作者名称",
            )
        }
    }
}

/**
 * Inline poll builder of a reply.
 *
 * A source without poll creation gets no entry at all; an active poll gets the same builder
 * the new-topic page uses, so the two surfaces validate identically.
 */
@Composable
internal fun ComposerPollSection(
    composer: ComposerState,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    if (!state.dialect.supportsPoll) return
    val poll = composer.poll
    if (poll == null) {
        ThreadButton(
            text = "添加投票",
            onClick = { onEvent(ThreadEvent.ComposerPollChanged(ComposePoll())) },
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
            enabled = !composer.sending,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s4)) {
        ThreadComposePollEditor(
            poll = poll.toDraft(),
            enabled = !composer.sending,
            onQuestionChange = { question ->
                onEvent(ThreadEvent.ComposerPollChanged(poll.copy(question = question)))
            },
            onOptionChange = { index, text ->
                val options = poll.options.toMutableList().apply {
                    if (index in indices) set(index, text)
                }
                onEvent(ThreadEvent.ComposerPollChanged(poll.copy(options = options)))
            },
            onOptionAdd = {
                if (poll.canAddOption) {
                    onEvent(ThreadEvent.ComposerPollChanged(poll.copy(options = poll.options + "")))
                }
            },
            onOptionRemove = { index ->
                if (poll.canRemoveOption) {
                    onEvent(
                        ThreadEvent.ComposerPollChanged(
                            poll.copy(
                                options = poll.options.filterIndexed { position, _ ->
                                    position != index
                                },
                            ),
                        ),
                    )
                }
            },
            onMultipleChange = { multiple ->
                onEvent(ThreadEvent.ComposerPollChanged(poll.copy(multiple = multiple)))
            },
            onRemove = { onEvent(ThreadEvent.ComposerPollChanged(null)) },
            modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
        )
        composePollIssue(poll.toDraft())?.let { issue ->
            val colors = ThreadTheme.colors
            BasicText(
                text = issue,
                style = ThreadTheme.typography.meta.copy(color = colors.danger),
            )
        }
    }
}

/**
 * Read-only render of the draft, the way the reader will see it.
 *
 * Send is refused while preview is open (the reducer refuses the keyboard path too), so the
 * dock's send key is disabled in this mode.
 */
@Composable
internal fun ComposerPreview(composer: ComposerState, modifier: Modifier = Modifier) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp, max = 160.dp)
            .verticalScroll(rememberScrollState())
            .testTag(ComposerPreviewTag),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s4),
    ) {
        BasicText(
            text = "预览 · 不会发送",
            style = typography.label.copy(color = colors.inkMuted),
        )
        ThreadRichBody(source = composer.text.ifBlank { "（还没有内容）" })
    }
}

/**
 * 全屏编辑: the same buffer in a taller field, for a long reply.
 *
 * It edits the shell store's own draft through `DraftChanged`, so closing the overlay never
 * loses a character and the dock stays in sync.
 */
@Composable
internal fun ComposerFullscreenDialog(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val composer = state.composer
    val dialect = state.dialect
    val canSend = composer.canSubmit(dialect, state.isLocked) && !composer.previewOpen
    ThreadDialog(
        visible = true,
        onDismiss = { onEvent(ThreadEvent.ToggleComposerFullscreen) },
        title = if (composer.isEditing) "编辑回复" else "写回复",
        dismissContentDescription = "关闭全屏编辑",
        actions = {
            ThreadButton(
                text = "关闭",
                onClick = { onEvent(ThreadEvent.ToggleComposerFullscreen) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
            ThreadButton(
                text = if (composer.isEditing) "保存修改" else "发送回复",
                onClick = { onEvent(ThreadEvent.SendReply) },
                size = ThreadButtonSize.Small,
                enabled = canSend,
                loading = composer.sending,
            )
        },
    ) {
        ThreadField(
            value = composer.text,
            onValueChange = { onEvent(ThreadEvent.DraftChanged(it)) },
            modifier = Modifier.fillMaxWidth(),
            type = ThreadFieldType.Multiline,
            placeholder = "说点什么…",
            errorMessage = composer.error,
            enabled = !composer.sending,
            fieldContentDescription = "回复内容",
        )
    }
}

/**
 * Emoji strip under an expanded dock.
 *
 * Only a source with emoticon tokens offers it; insertion appends to the draft, which is the
 * same buffer the field edits.
 */
@Composable
internal fun ComposerEmojiPanel(
    composer: ComposerState,
    onEvent: (ThreadEvent) -> Unit,
) {
    ComposeEmojiRow(
        enabled = !composer.sending,
        onInsert = { token -> onEvent(ThreadEvent.DraftChanged(composer.text + token)) },
    )
}

/** Draft lifecycle line: 保存中… / 已保存 / 草稿保存失败. */
@Composable
internal fun ComposerDraftStatusLabel(composer: ComposerState) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val text = when (composer.draftStatus) {
        DraftStatus.Idle -> return
        DraftStatus.Saving -> "保存中…"
        DraftStatus.Saved -> "已保存 · 刚刚"
        DraftStatus.Failed -> "草稿保存失败"
    }
    val color = if (composer.draftStatus == DraftStatus.Failed) colors.danger else colors.inkMuted
    BasicText(
        text = text,
        style = typography.label.copy(color = color),
        maxLines = 1,
    )
}

/** One surface the dock's expanded controls sit on; keeps the pill's raised grammar. */
@Composable
internal fun ComposerDockPanel(
    content: @Composable () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    ThreadSurface(
        modifier = Modifier.fillMaxWidth(),
        level = ThreadSurfaceLevel.Raised,
        contentPadding = spacing.s12,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
            content()
        }
    }
}

/**
 * Dispatch the `@` / `#` token queries as the draft changes.
 *
 * The field is a plain text buffer, so the dock derives the token from the trailing run
 * instead of asking an editor for its cursor. Empty means "close the suggestion row"; the
 * reducer keeps the previous result until a non-empty query replaces it.
 */
internal fun onComposerTextQueries(
    text: String,
    supportsMentions: Boolean,
    supportsHashtags: Boolean,
    onEvent: (ThreadEvent) -> Unit,
) {
    if (supportsMentions) {
        val mention = TRAILING_MENTION.find(text)?.groupValues?.get(1).orEmpty()
        onEvent(ThreadEvent.ComposerPeopleQueryChanged(mention))
    }
    if (supportsHashtags) {
        val tag = TRAILING_HASHTAG.find(text)?.groupValues?.get(1).orEmpty()
        onEvent(ThreadEvent.ComposerTagQueryChanged(tag))
    }
}

private val TRAILING_MENTION = Regex("(?:^|\\s)@([^\\s@]+)$")
private val TRAILING_HASHTAG = Regex("(?:^|\\s)#([^\\s#]+)$")

/** `@` / `#` autocomplete results under the expanded dock. */
@Composable
internal fun ComposerSuggestions(
    composer: ComposerState,
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    if (composer.people.isNotEmpty() && state.dialect.supportsMentions) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s6),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "成员",
                style = typography.label.copy(color = colors.inkMuted),
            )
            composer.people.forEach { person ->
                ThreadChip(
                    label = person.label,
                    variant = ThreadChipVariant.Tag,
                    onClick = {
                        val next = replaceTrailingToken(composer.text, '@', person.username)
                        onEvent(ThreadEvent.DraftChanged(next))
                        onEvent(ThreadEvent.ComposerPeopleQueryChanged(""))
                    },
                )
            }
        }
    }
    if (composer.tagSuggestions.isNotEmpty() && state.dialect.supportsHashtags) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s6),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = "标签",
                style = typography.label.copy(color = colors.inkMuted),
            )
            composer.tagSuggestions.forEach { tag ->
                ThreadChip(
                    label = "#$tag",
                    variant = ThreadChipVariant.Tag,
                    onClick = {
                        val next = replaceTrailingToken(composer.text, '#', tag)
                        onEvent(ThreadEvent.DraftChanged(next))
                        onEvent(ThreadEvent.ComposerTagQueryChanged(""))
                    },
                )
            }
        }
    }
}

/** 常用语 strip: taps append the phrase text to the draft. */
@Composable
internal fun ComposerPhrasesRow(
    composer: ComposerState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val phrases = composer.phrases.phrases
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        BasicText(
            text = "常用语",
            style = typography.label.copy(color = colors.inkMuted),
        )
        if (phrases.isEmpty()) {
            BasicText(
                text = "还没有常用语。",
                style = typography.meta.copy(color = colors.inkMuted),
            )
            return@Column
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s6),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            phrases.take(8).forEach { phrase ->
                ThreadChip(
                    label = phrase.text,
                    variant = ThreadChipVariant.Tag,
                    enabled = !composer.sending,
                    onClick = {
                        val separator = if (composer.text.isBlank()) "" else " "
                        onEvent(ThreadEvent.DraftChanged(composer.text + separator + phrase.text))
                    },
                )
            }
        }
    }
}

private fun replaceTrailingToken(text: String, marker: Char, value: String): String {
    val pattern = Regex("(^|\\s)" + Regex.escape(marker.toString()) + "([^\\s" +
        Regex.escape(marker.toString()) + "]*)$")
    val replaced = pattern.replace(text) { match ->
        match.groupValues[1] + marker + value + " "
    }
    return if (replaced == text) "$text" else replaced
}
