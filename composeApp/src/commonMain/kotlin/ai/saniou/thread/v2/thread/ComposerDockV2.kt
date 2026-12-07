package ai.saniou.thread.v2.thread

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
import ai.saniou.coreui.v2.content.ThreadRichBodyV2
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonEmphasisV2
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.compose.ComposeAttachmentStatusV2
import ai.saniou.thread.v2.compose.ComposePollV2
import ai.saniou.thread.v2.compose.ComposeWarningSheetV2
import ai.saniou.thread.v2.compose.ComposerDiceSheetV2
import ai.saniou.thread.v2.compose.ComposerEmojiStripV2
import ai.saniou.thread.v2.compose.ComposerFieldAppearanceV2
import ai.saniou.thread.v2.compose.ComposerFieldV2
import ai.saniou.thread.v2.compose.ComposerFullscreenButtonV2
import ai.saniou.thread.v2.compose.ComposerPersonV2
import ai.saniou.thread.v2.compose.ComposerPhrasePanelV2
import ai.saniou.thread.v2.compose.ComposerPollEditorV2
import ai.saniou.thread.v2.compose.ComposerSuggestionBarV2
import ai.saniou.thread.v2.compose.ComposerToolRailV2
import ai.saniou.thread.v2.compose.ComposerToolV2
import ai.saniou.thread.v2.compose.ComposerClipboardV2
import ai.saniou.thread.v2.compose.ComposerTextEditV2
import ai.saniou.thread.v2.compose.labelV2
import ai.saniou.thread.v2.compose.ComposerTextStateV2
import ai.saniou.thread.v2.compose.composerApplyShortcutV2
import ai.saniou.thread.v2.compose.composerApplyToolV2
import ai.saniou.thread.v2.compose.composerShortcutV2
import ai.saniou.thread.v2.compose.composerInsertV2
import ai.saniou.thread.v2.compose.composerReplaceTriggerV2
import ai.saniou.thread.v2.compose.composerTriggerQueryV2
import ai.saniou.thread.v2.compose.rememberComposerClipboardV2
import ai.saniou.thread.v2.compose.rememberComposerEditControlsV2
import ai.saniou.thread.v2.compose.rememberComposerTextStateV2

internal const val COMPOSER_DOCK_TAG = "v2-composer-dock"
internal const val COMPOSER_PREVIEW_TAG = "v2-composer-preview"
internal const val COMPOSER_FULLSCREEN_TAG = "v2-composer-fullscreen"
internal const val COMPOSER_ATTACHMENTS_TAG = "v2-composer-attachments"

/** Local modal state of the dock; the buffer itself lives in the reducer. */
internal enum class ThreadComposerSheetV2 { Emoji, Phrases, Dice }

/**
 * C36 ComposerDock: 64 collapsed / 220 expanded, with a real caret-aware editor.
 *
 * Send is always visible and inside the IME-safe area (`imePadding()` on this
 * dock, never on the page). Enter inserts a newline; Ctrl/⌘+Enter sends. The
 * draft text survives collapse because it lives in [ThreadStateV2.composer].
 *
 * Every tool edits the live field through [ComposerTextStateV2], never a copy: the audit's
 * `composer.emoji` defect ("insertion appends to end") is what the selection-aware insertion
 * path replaces.
 */
@Composable
internal fun ComposerDockV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    modifier: Modifier = Modifier,
    /** Clipboard the 剪切/复制/粘贴 row writes and reads; tests inject a refusing fake. */
    clipboard: ComposerClipboardV2 = rememberComposerClipboardV2(),
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window
    val composer = state.composer
    val dialect = state.dialect
    val textState = rememberComposerTextStateV2(composer.text)
    var sheet by remember { mutableStateOf<ThreadComposerSheetV2?>(null) }
    var quickNonce by remember { mutableIntStateOf(0) }
    val availability = composer.toolAvailability(dialect)
    /** The platform's own reason when the clipboard refused; the next attempt clears it. */
    var clipboardError by remember { mutableStateOf<String?>(null) }
    val editControls = rememberComposerEditControlsV2(
        textState = textState,
        clipboard = clipboard,
        onTextChange = { onEvent(ThreadEventV2.DraftChanged(it)) },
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
        animationSpec = ThreadThemeV2.motion.tweenSpec(ThreadThemeV2.motion.paneMs),
        label = "composer-dock-height",
    )

    fun applyEdit(edit: ComposerTextEditV2?) {
        if (edit == null) return
        textState.apply(edit)
        onEvent(ThreadEventV2.DraftChanged(edit.text))
    }

    fun applyTool(tool: ComposerToolV2) {
        when (tool) {
            ComposerToolV2.Emoji -> onEvent(ThreadEventV2.ToggleEmojiPicker)
            ComposerToolV2.Phrase -> sheet = ThreadComposerSheetV2.Phrases
            ComposerToolV2.Dice -> sheet = ThreadComposerSheetV2.Dice
            ComposerToolV2.Attachment -> onEvent(ThreadEventV2.OpenAttachments)
            ComposerToolV2.Media -> onEvent(ThreadEventV2.OpenMedia)
            ComposerToolV2.Poll -> onEvent(
                ThreadEventV2.ComposerPollChanged(
                    if (composer.poll == null) ComposePollV2() else null,
                ),
            )

            ComposerToolV2.Preview -> onEvent(ThreadEventV2.ToggleComposerPreview)
            ComposerToolV2.Fullscreen -> onEvent(ThreadEventV2.ToggleComposerFullscreen)
            ComposerToolV2.Mention -> applyEdit(
                composerInsertV2(textState.text, textState.selection, "@"),
            )

            ComposerToolV2.Hashtag -> applyEdit(
                composerInsertV2(textState.text, textState.selection, "#"),
            )

            ComposerToolV2.QuickPanel -> quickNonce += 1
            else -> applyEdit(
                composerApplyToolV2(tool, textState.text, textState.selection),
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
                val chord = composerShortcutV2(
                    key = event.key,
                    command = command,
                    shift = event.isShiftPressed,
                    alt = event.isAltPressed,
                )
                when {
                    chord != null && availability.markdown && composer.expanded -> {
                        applyEdit(composerApplyShortcutV2(chord, textState.text, textState.selection))
                        true
                    }

                    command && event.isShiftPressed && event.key == Key.P -> {
                        quickNonce += 1
                        true
                    }

                    command && (event.key == Key.Enter || event.key == Key.NumPadEnter) -> {
                        onEvent(ThreadEventV2.SendReply)
                        true
                    }

                    event.key == Key.Escape && (sheet != null || composer.fullscreen) -> {
                        sheet = null
                        if (composer.fullscreen) onEvent(ThreadEventV2.ToggleComposerFullscreen)
                        true
                    }

                    else -> false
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
            ComposerAttachmentChipsV2(state = state, onEvent = onEvent)
            if (composer.poll != null) {
                ComposerDockPollV2(
                    composer = composer,
                    onEvent = onEvent,
                    enabled = !composer.sending,
                )
            }
            if (composer.expanded && (availability.watermark || availability.author)) {
                ComposerOptionsRowV2(composer = composer, onEvent = onEvent)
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
                        ThreadRichBodyV2(
                            source = composer.text.ifBlank { "（还没有内容）" },
                        )
                    }
                } else {
                    ComposerFieldV2(
                        state = textState,
                        onTextChange = {
                            if (!composer.expanded) onEvent(ThreadEventV2.ExpandComposer)
                            onEvent(ThreadEventV2.DraftChanged(it))
                        },
                        modifier = Modifier.weight(1f),
                        placeholder = when {
                            composer.isEditing -> "编辑帖子内容…"
                            composer.replyToName != null -> "回复 @${composer.replyToName}…"
                            else -> "回复主题…"
                        },
                        enabled = !composer.sending,
                        singleLine = !composer.expanded,
                        appearance = ComposerFieldAppearanceV2.Composer,
                        error = composer.error,
                        minHeight = 44,
                        maxHeight = 140,
                        contentDescription = "回复内容",
                        onValueChange = { typed ->
                            syncThreadComposerTriggerV2(typed, state, onEvent)
                        },
                    )
                }
                val submitEnabled = !composer.previewOpen &&
                    composer.canSubmit(dialect, state.isLocked)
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
                if (composer.people.isNotEmpty() || composer.tagSuggestions.isNotEmpty() ||
                    composer.peopleQuery.isNotBlank() || composer.tagQuery.isNotBlank()
                ) {
                    ComposerSuggestionBarV2(
                        people = composer.people,
                        tags = composer.tagSuggestions,
                        onPerson = { person -> pickThreadPerson(textState, person, state, onEvent) },
                        onTag = { tag -> pickThreadTag(textState, tag, state, onEvent) },
                    )
                }
                if (composer.emojiOpen) {
                    ComposerEmojiStripV2(
                        supportsTokens = dialect.supportsEmoticonTokens,
                        onInsert = { token ->
                            applyEdit(composerInsertV2(textState.text, textState.selection, token))
                        },
                    )
                }
                ComposerToolRailV2(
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
        ThreadComposerSheetV2.Emoji -> ai.saniou.thread.v2.compose.ComposerEmojiSheetV2(
            supportsTokens = dialect.supportsEmoticonTokens,
            onInsert = { token ->
                applyEdit(composerInsertV2(textState.text, textState.selection, token))
            },
            onDismiss = { sheet = null },
        )

        ThreadComposerSheetV2.Phrases -> ComposerPhrasePanelV2(
            library = composer.phrases,
            onLibraryChange = { onEvent(ThreadEventV2.ComposerPhrasesChanged(it)) },
            onInsert = { text ->
                applyEdit(composerInsertV2(textState.text, textState.selection, text))
                sheet = null
            },
            onDismiss = { sheet = null },
        )

        ThreadComposerSheetV2.Dice -> ComposerDiceSheetV2(
            onInsert = { snippet ->
                applyEdit(composerInsertV2(textState.text, textState.selection, snippet))
                sheet = null
            },
            onDismiss = { sheet = null },
        )

        null -> Unit
    }
    if (composer.warningOpen) {
        ComposeWarningSheetV2(
            onDismiss = { onEvent(ThreadEventV2.ComposerWarningDismissed) },
            onConfirm = { onEvent(ThreadEventV2.ComposerWarningConfirmed) },
        )
    }
    if (composer.fullscreen) {
        ThreadComposerFullscreenV2(
            state = state,
            textState = textState,
            availability = availability,
            quickNonce = quickNonce,
            editControls = editControls,
            clipboardError = clipboardError,
            onTool = ::applyTool,
            onEvent = onEvent,
            onDismiss = { onEvent(ThreadEventV2.ToggleComposerFullscreen) },
        )
    }
}
