package ai.saniou.thread.feature.thread

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.saniou.coreui.components.content.ThreadRichBody
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonEmphasis
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.compose.ComposeAttachmentStatus
import ai.saniou.thread.feature.compose.ComposePoll
import ai.saniou.thread.feature.compose.ComposeWarningSheet
import ai.saniou.thread.feature.compose.ComposerDiceSheet
import ai.saniou.thread.feature.compose.ComposerEmojiStrip
import ai.saniou.thread.feature.compose.ComposerFieldAppearance
import ai.saniou.thread.feature.compose.ComposerField
import ai.saniou.thread.feature.compose.ComposerFullscreenButton
import ai.saniou.thread.feature.compose.ComposerPerson
import ai.saniou.thread.feature.compose.ComposerPhrasePanel
import ai.saniou.thread.feature.compose.ComposerPollEditor
import ai.saniou.thread.feature.compose.ComposerSuggestionBar
import ai.saniou.thread.feature.compose.ComposerToolRail
import ai.saniou.thread.feature.compose.ComposerTool
import ai.saniou.thread.feature.compose.ComposerClipboard
import ai.saniou.thread.feature.compose.ComposerTextEdit
import ai.saniou.thread.feature.compose.label
import ai.saniou.thread.feature.compose.ComposerTextState
import ai.saniou.thread.feature.compose.composerApplyShortcut
import ai.saniou.thread.feature.compose.composerApplyTool
import ai.saniou.thread.feature.compose.composerShortcut
import ai.saniou.thread.feature.compose.composerInsert
import ai.saniou.thread.feature.compose.composerReplaceTrigger
import ai.saniou.thread.feature.compose.composerTriggerQuery
import ai.saniou.thread.feature.compose.rememberComposerClipboard
import ai.saniou.thread.feature.compose.rememberComposerEditControls
import ai.saniou.thread.feature.compose.rememberComposerTextState

internal const val COMPOSER_DOCK_TAG = "feature-thread-composer-dock"
internal const val COMPOSER_PREVIEW_TAG = "thread-composer-preview"
internal const val COMPOSER_FULLSCREEN_TAG = "thread-composer-fullscreen"
internal const val COMPOSER_ATTACHMENTS_TAG = "thread-composer-attachments"

/** Local modal state of the dock; the buffer itself lives in the reducer. */
internal enum class ThreadComposerSheet { Emoji, Phrases, Dice }

/**
 * C36 ComposerDock: 64 collapsed / 220 expanded, with a real caret-aware editor.
 *
 * Send is always visible and inside the IME-safe area (`imePadding()` on this
 * dock, never on the page). Enter inserts a newline; Ctrl/⌘+Enter sends. The
 * draft text survives collapse because it lives in [ThreadState.composer].
 *
 * Every tool edits the live field through [ComposerTextState], never a copy: the audit's
 * `composer.emoji` defect ("insertion appends to end") is what the selection-aware insertion
 * path replaces.
 */
@Composable
internal fun ComposerDock(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
    /** Clipboard the 剪切/复制/粘贴 row writes and reads; tests inject a refusing fake. */
    clipboard: ComposerClipboard = rememberComposerClipboard(),
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val window = ThreadTheme.window
    val composer = state.composer
    val dialect = state.dialect
    val textState = rememberComposerTextState(composer.text)
    var sheet by remember { mutableStateOf<ThreadComposerSheet?>(null) }
    var quickNonce by remember { mutableIntStateOf(0) }
    val availability = composer.toolAvailability(dialect)
    /** The platform's own reason when the clipboard refused; the next attempt clears it. */
    var clipboardError by remember { mutableStateOf<String?>(null) }
    val editControls = rememberComposerEditControls(
        textState = textState,
        clipboard = clipboard,
        onTextChange = { onEvent(ThreadEvent.DraftChanged(it)) },
        onClipboardFeedback = { clipboardError = it },
    )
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
        animationSpec = ThreadTheme.motion.tweenSpec(ThreadTheme.motion.paneMs),
        label = "composer-dock-height",
    )

    fun applyEdit(edit: ComposerTextEdit?) {
        if (edit == null) return
        textState.apply(edit)
        onEvent(ThreadEvent.DraftChanged(edit.text))
    }

    fun applyTool(tool: ComposerTool) {
        when (tool) {
            ComposerTool.Emoji -> onEvent(ThreadEvent.ToggleEmojiPicker)
            ComposerTool.Phrase -> sheet = ThreadComposerSheet.Phrases
            ComposerTool.Dice -> sheet = ThreadComposerSheet.Dice
            ComposerTool.Attachment -> onEvent(ThreadEvent.OpenAttachments)
            ComposerTool.Media -> onEvent(ThreadEvent.OpenMedia)
            ComposerTool.Poll -> onEvent(
                ThreadEvent.ComposerPollChanged(
                    if (composer.poll == null) ComposePoll() else null,
                ),
            )

            ComposerTool.Preview -> onEvent(ThreadEvent.ToggleComposerPreview)
            ComposerTool.Fullscreen -> onEvent(ThreadEvent.ToggleComposerFullscreen)
            ComposerTool.Mention -> applyEdit(
                composerInsert(textState.text, textState.selection, "@"),
            )

            ComposerTool.Hashtag -> applyEdit(
                composerInsert(textState.text, textState.selection, "#"),
            )

            ComposerTool.QuickPanel -> quickNonce += 1
            else -> applyEdit(
                composerApplyTool(tool, textState.text, textState.selection),
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
            .imePadding()
            .testTag(COMPOSER_DOCK_TAG)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val command = event.isCtrlPressed || event.isMetaPressed
                val chord = composerShortcut(
                    key = event.key,
                    command = command,
                    shift = event.isShiftPressed,
                    alt = event.isAltPressed,
                )
                when {
                    chord != null && availability.markdown && composer.expanded -> {
                        applyEdit(composerApplyShortcut(chord, textState.text, textState.selection))
                        true
                    }

                    command && event.isShiftPressed && event.key == Key.P -> {
                        quickNonce += 1
                        true
                    }

                    command && (event.key == Key.Enter || event.key == Key.NumPadEnter) -> {
                        onEvent(ThreadEvent.SendReply)
                        true
                    }

                    event.key == Key.Escape && (sheet != null || composer.fullscreen) -> {
                        sheet = null
                        if (composer.fullscreen) onEvent(ThreadEvent.ToggleComposerFullscreen)
                        true
                    }

                    else -> false
                }
            },
    ) {
        ai.saniou.coreui.components.primitives.ThreadDivider()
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
                        onClick = { onEvent(ThreadEvent.CancelEdit) },
                        enabled = !composer.sending,
                        size = ThreadIconButtonSize.Compact,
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
                        onClick = { onEvent(ThreadEvent.ClearComposerTarget) },
                        size = ThreadIconButtonSize.Compact,
                    ) { Text("×", style = typography.label, color = colors.inkMuted) }
                }
            }
            ComposerAttachmentChips(state = state, onEvent = onEvent)
            if (composer.poll != null) {
                ComposerDockPoll(
                    composer = composer,
                    onEvent = onEvent,
                    enabled = !composer.sending,
                )
            }
            if (composer.expanded && (availability.watermark || availability.originalImage || availability.whisper || availability.author)) {
                ComposerOptionsRow(composer = composer, availability = availability, onEvent = onEvent)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                // A source without portraits keeps the text column aligned where the disc
                // would have been; it must not paint an initials stand-in the source never sent.
                if (dialect.supportsAuthorAvatars) {
                    ThreadAvatar(
                        name = composer.replyToName ?: "我",
                        size = ThreadAvatarSize.Sm,
                        contentDescription = null,
                    )
                } else {
                    Spacer(Modifier.width(ThreadAvatarSize.Sm.size))
                }
                if (composer.previewOpen) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp, max = 160.dp)
                            .verticalScroll(rememberScrollState())
                            .testTag(COMPOSER_PREVIEW_TAG),
                    ) {
                        Text(
                            text = "预览 · 不会发送",
                            style = typography.micro,
                            color = colors.inkMuted,
                        )
                        ThreadRichBody(
                            source = composer.text.ifBlank { "（还没有内容）" },
                        )
                    }
                } else {
                    ComposerField(
                        state = textState,
                        onTextChange = {
                            if (!composer.expanded) onEvent(ThreadEvent.ExpandComposer)
                            onEvent(ThreadEvent.DraftChanged(it))
                        },
                        modifier = Modifier.weight(1f),
                        placeholder = when {
                            composer.isEditing -> "编辑帖子内容…"
                            composer.replyToName != null -> "回复 @${composer.replyToName}…"
                            else -> "回复主题…"
                        },
                        enabled = !composer.sending,
                        singleLine = !composer.expanded,
                        appearance = ComposerFieldAppearance.Composer,
                        error = composer.error,
                        minHeight = 44,
                        maxHeight = 140,
                        contentDescription = "回复内容",
                        onValueChange = { typed ->
                            syncThreadComposerTrigger(typed, state, onEvent)
                        },
                    )
                }
                val submitEnabled = !composer.previewOpen &&
                    composer.canSubmit(dialect, state.isLocked)
                ThreadIconButton(
                    contentDescription = sendLabel,
                    onClick = { onEvent(ThreadEvent.SendReply) },
                    enabled = submitEnabled,
                    loading = composer.sending,
                    emphasis = ThreadIconButtonEmphasis.Solid,
                    size = ThreadIconButtonSize.Large,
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
                if (composer.people.isNotEmpty() || composer.tagSuggestions.isNotEmpty() ||
                    composer.peopleQuery.isNotBlank() || composer.tagQuery.isNotBlank()
                ) {
                    ComposerSuggestionBar(
                        people = composer.people,
                        tags = composer.tagSuggestions,
                        onPerson = { person -> pickThreadPerson(textState, person, state, onEvent) },
                        onTag = { tag -> pickThreadTag(textState, tag, state, onEvent) },
                    )
                }
                if (composer.emojiOpen) {
                    ComposerEmojiStrip(
                        supportsTokens = dialect.supportsEmoticonTokens,
                        onInsert = { token ->
                            applyEdit(composerInsert(textState.text, textState.selection, token))
                        },
                    )
                }
                ComposerToolRail(
                    availability = availability,
                    onTool = ::applyTool,
                    quickPanelNonce = quickNonce,
                    emojiOpen = composer.emojiOpen,
                    editControls = editControls,
                ) {
                    Text(
                        text = draftStatusLabel(composer.draftStatus),
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    dialect.maxPostLength?.let { limit ->
                        Spacer(Modifier.width(spacing.s3))
                        Text(
                            text = "${composer.text.length}/$limit",
                            style = typography.numeric,
                            color = if (composer.isOverLimit(dialect)) {
                                colors.danger
                            } else {
                                colors.inkMuted
                            },
                        )
                    }
                }
                if (clipboardError != null) {
                    Text(
                        text = clipboardError.orEmpty(),
                        style = typography.meta,
                        color = colors.danger,
                    )
                }
            }
        }
    }

    when (sheet) {
        ThreadComposerSheet.Emoji -> ai.saniou.thread.feature.compose.ComposerEmojiSheet(
            supportsTokens = dialect.supportsEmoticonTokens,
            onInsert = { token ->
                applyEdit(composerInsert(textState.text, textState.selection, token))
            },
            onDismiss = { sheet = null },
        )

        ThreadComposerSheet.Phrases -> ComposerPhrasePanel(
            library = composer.phrases,
            onLibraryChange = { onEvent(ThreadEvent.ComposerPhrasesChanged(it)) },
            onInsert = { text ->
                applyEdit(composerInsert(textState.text, textState.selection, text))
                sheet = null
            },
            onDismiss = { sheet = null },
        )

        ThreadComposerSheet.Dice -> ComposerDiceSheet(
            onInsert = { snippet ->
                applyEdit(composerInsert(textState.text, textState.selection, snippet))
                sheet = null
            },
            onDismiss = { sheet = null },
        )

        null -> Unit
    }
    if (composer.warningOpen) {
        ComposeWarningSheet(
            onDismiss = { onEvent(ThreadEvent.ComposerWarningDismissed) },
            onConfirm = { onEvent(ThreadEvent.ComposerWarningConfirmed) },
        )
    }
    if (composer.fullscreen) {
        ThreadComposerFullscreen(
            state = state,
            textState = textState,
            availability = availability,
            quickNonce = quickNonce,
            editControls = editControls,
            clipboardError = clipboardError,
            onTool = ::applyTool,
            onEvent = onEvent,
            onDismiss = { onEvent(ThreadEvent.ToggleComposerFullscreen) },
        )
    }
}
