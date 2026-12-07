package ai.saniou.thread.v2.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.theme.ThreadThemeV2

internal const val COMPOSE_PAGE_TAG = "v2-compose-page"
internal const val COMPOSE_CHANNELS_TAG = "v2-compose-channels"
internal const val COMPOSE_TITLE_FIELD_TAG = "v2-compose-title-field"
internal const val COMPOSE_BODY_FIELD_TAG = "v2-compose-body-field"
internal const val COMPOSE_ATTACHMENT_TAG = "v2-compose-attachment"
internal const val COMPOSE_DRAFT_PROMPT_TAG = "v2-compose-draft-prompt"
internal const val COMPOSE_PREVIEW_TAG = "v2-compose-preview"
internal const val COMPOSE_UPLOAD_TAG = "v2-compose-upload"
internal const val COMPOSE_POLL_TAG = "v2-compose-poll"
internal const val COMPOSE_POLL_QUESTION_TAG = "v2-compose-poll-question"
internal const val COMPOSE_POLL_DURATION_TAG = "v2-compose-poll-duration"

/** Stable row tag for tests and for hosts that need to address a channel. */
internal fun composeChannelTagV2(channelId: String): String = "v2-compose-channel-$channelId"

/** Stable tag for one poll option row. */
internal fun composePollOptionTagV2(index: Int): String = "v2-compose-poll-option-$index"

/** Which modal tool editor the page currently shows. */
internal enum class ComposeSheetV2 { Emoji, Phrases, Dice, Date }

/**
 * Host bridge for shell-owned back intents (phone header back, Esc, platform back).
 *
 * The shell dispatches [ai.saniou.thread.v2.shell.WorkbenchAction.Back] without
 * knowing about the page. The Compose route binds a handler here; when it returns
 * `true` the host must not pop, because the page opened its unsaved-changes confirm.
 */
@Stable
class ComposeBackGuardV2 {
    private var handler: (() -> Boolean)? = null

    internal fun bind(handler: () -> Boolean) {
        this.handler = handler
    }

    internal fun unbind() {
        handler = null
    }

    fun intercept(): Boolean = handler?.invoke() == true
}

/**
 * Stateful Compose entry point. Owns the store and translates its terminal effects
 * into host navigation: [onClose] receives the created result (or null on cancel).
 */
@Composable
fun ComposeScreenV2(
    dependencies: ComposeDependenciesV2,
    modifier: Modifier = Modifier,
    initialSourceId: String? = null,
    initialChannelId: String? = null,
    backGuard: ComposeBackGuardV2? = null,
    onClose: (ComposeResultV2?) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, initialSourceId, initialChannelId) {
        ComposeStoreV2(
            dependencies = dependencies,
            scope = scope,
            initialState = ComposeStateV2(selectedSourceId = initialSourceId),
            initialChannelId = initialChannelId,
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()
    val latestOnClose by rememberUpdatedState(onClose)

    // Back/cancel always asks the page first: the host pops only when it says so.
    DisposableEffect(store, backGuard) {
        backGuard?.bind {
            val current = store.state.value
            when {
                current.confirmDiscard -> {
                    store.dispatch(ComposeEventV2.DiscardDismissed)
                    true
                }

                current.submitting || current.hasUnsavedInput -> {
                    store.dispatch(ComposeEventV2.CancelRequested)
                    true
                }

                else -> false
            }
        }
        onDispose { backGuard?.unbind() }
    }

    LaunchedEffect(store) {
        var closed = false
        store.effects.collect { effect ->
            when (effect) {
                is ComposeEffectV2.Finished -> if (!closed) {
                    closed = true
                    latestOnClose(effect.result)
                }

                ComposeEffectV2.Cancelled -> if (!closed) {
                    closed = true
                    latestOnClose(null)
                }

                else -> Unit
            }
        }
    }

    ComposePageV2(state = state, onEvent = store::dispatch, modifier = modifier)
}

/**
 * T2 / Compose: a create-topic form for the selected source.
 *
 * The shell's 56dp reading header already supplies the page title and back action,
 * so this page starts with form sections and never renders a second title.
 *
 * Real behaviour only: sources and channels come from the port, the capability gate
 * hides non-posting sources, and a failed submit keeps every character on screen
 * with the error inline. Preview is a rendered pass over the same draft (title,
 * markup body, attachment, poll) and never re-submits: the submit action is absent
 * and the reducer ignores `Submit` while previewing. Drafts are persisted through
 * the port (restored only while the form is blank, autosaved while typing, flushed
 * on back) and attachments use the platform picker when the host supplies one.
 */
@Composable
fun ComposePageV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
    modifier: Modifier = Modifier,
    /** Clipboard the 剪切/复制/粘贴 row writes and reads; tests inject a refusing fake. */
    clipboard: ComposerClipboardV2 = rememberComposerClipboardV2(),
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val focusRequester = remember { FocusRequester() }
    val textState = rememberComposerTextStateV2(state.body)
    var sheet by remember { mutableStateOf<ComposeSheetV2?>(null) }
    var quickNonce by remember { mutableIntStateOf(0) }
    /** The platform's own reason when the clipboard refused; cleared by the next attempt. */
    var clipboardError by remember { mutableStateOf<String?>(null) }
    val availability = state.toolAvailability
    val editControls = rememberComposerEditControlsV2(
        textState = textState,
        clipboard = clipboard,
        onTextChange = { onEvent(ComposeEventV2.BodyChanged(it)) },
        onClipboardFeedback = { clipboardError = it },
    )

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    fun applyEdit(edit: ComposerTextEditV2?) {
        if (edit == null) return
        textState.apply(edit)
        onEvent(ComposeEventV2.BodyChanged(edit.text))
    }

    fun applyTool(tool: ComposerToolV2) {
        when (tool) {
            ComposerToolV2.Emoji, ComposerToolV2.Phrase, ComposerToolV2.Dice ->
                sheet = when (tool) {
                    ComposerToolV2.Emoji -> ComposeSheetV2.Emoji
                    ComposerToolV2.Phrase -> ComposeSheetV2.Phrases
                    else -> ComposeSheetV2.Dice
                }

            ComposerToolV2.LocalDate -> sheet = ComposeSheetV2.Date
            ComposerToolV2.Attachment -> onEvent(ComposeEventV2.PickAttachment)
            ComposerToolV2.Media -> onEvent(ComposeEventV2.PickMedia)
            ComposerToolV2.Poll -> onEvent(ComposeEventV2.TogglePoll)
            ComposerToolV2.Preview -> onEvent(ComposeEventV2.TogglePreview)
            ComposerToolV2.Fullscreen -> onEvent(ComposeEventV2.ToggleFullscreen)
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(COMPOSE_PAGE_TAG)
            .focusRequester(focusRequester)
            .focusable()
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
                    chord != null && availability.markdown -> {
                        applyEdit(composerApplyShortcutV2(chord, textState.text, textState.selection))
                        true
                    }

                    command && event.isShiftPressed && event.key == Key.P -> {
                        quickNonce += 1
                        true
                    }

                    command && (event.key == Key.Enter || event.key == Key.NumPadEnter) -> {
                        if (!state.previewMode) onEvent(ComposeEventV2.Submit)
                        true
                    }

                    event.key == Key.Escape -> {
                        when {
                            sheet != null -> sheet = null
                            state.fullscreen -> onEvent(ComposeEventV2.ToggleFullscreen)
                            state.confirmDiscard -> onEvent(ComposeEventV2.DiscardDismissed)
                            else -> onEvent(ComposeEventV2.CancelRequested)
                        }
                        true
                    }

                    else -> false
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = ThreadThemeV2.window.panes.readingContentMax)
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s6, vertical = spacing.s6),
                verticalArrangement = Arrangement.spacedBy(spacing.s4),
            ) {
                if (state.previewMode) {
                    ComposePreviewV2(state = state, onEvent = onEvent)
                } else {
                    SourceSectionV2(state = state, onEvent = onEvent)
                    ChannelSectionV2(state = state, onEvent = onEvent)
                    ComposeDraftPromptV2(state = state, onEvent = onEvent)
                    if (state.showsTitleField) {
                        ComposeTitleFieldV2(state = state, onEvent = onEvent)
                    }
                    ComposeBodySectionV2(
                        state = state,
                        onEvent = onEvent,
                        textState = textState,
                        onTool = ::applyTool,
                        quickPanelNonce = quickNonce,
                        editControls = editControls,
                        clipboardError = clipboardError,
                    )
                    ComposeOptionsSectionV2(state = state, onEvent = onEvent)
                    ComposePollSectionV2(state = state, onEvent = onEvent)
                }

                if (state.error != null) {
                    Text(
                        text = state.error,
                        style = typography.uiBody,
                        color = colors.danger,
                    )
                }

                ThreadDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ThreadButton(
                        onClick = { onEvent(ComposeEventV2.OpenDraftList) },
                        text = "草稿",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Large,
                        enabled = !state.submitting,
                    )
                    ThreadButton(
                        onClick = { onEvent(ComposeEventV2.CancelRequested) },
                        text = "取消",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Large,
                        enabled = !state.submitting,
                    )
                    ThreadButton(
                        onClick = { onEvent(ComposeEventV2.TogglePreview) },
                        text = if (state.previewMode) "返回编辑" else "预览",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Large,
                        enabled = !state.submitting,
                    )
                    if (!state.previewMode) {
                        ThreadButton(
                            onClick = { onEvent(ComposeEventV2.Submit) },
                            text = "发布",
                            size = ThreadButtonSize.Large,
                            enabled = state.canSubmit,
                            loading = state.submitting,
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

                Text(
                    text = if (state.previewMode) {
                        "预览模式 · 不会发布 · Esc 取消"
                    } else {
                        "Ctrl/⌘ + Enter 发布 · Ctrl/⌘ + Shift + P 工具面板 · " +
                            "Ctrl/⌘ + Shift + 7/8/9 列表/引用 · Ctrl/⌘ + Alt + 1-4 标题 · Esc 取消"
                    },
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
        ComposePageSheetsV2(
            sheet = sheet,
            state = state,
            textState = textState,
            onEvent = onEvent,
            onSheetDismiss = { sheet = null },
            onInsert = { snippet ->
                applyEdit(composerInsertV2(textState.text, textState.selection, snippet))
            },
            onInsertDate = { date ->
                applyEdit(
                    composerApplyToolV2(
                        ComposerToolV2.LocalDate,
                        textState.text,
                        textState.selection,
                        date,
                    ),
                )
                sheet = null
            },
            onTool = ::applyTool,
        )
    }
}

/**
 * One composer chord: the tool it aliases, plus the heading level for `Ctrl/Cmd+Alt+1..4`.
 *
 * A value type instead of an enum so the level rides along without inventing a second
 * "heading" tool — the registry stays the only tool list.
 */
internal data class ComposerShortcutV2(
    val tool: ComposerToolV2,
    val headingLevel: Int? = null,
)

/**
 * Ctrl/⌘ shortcuts the Markdown toolbar honours (CFluxDo's editor shortcuts).
 *
 * Every chord is an alias onto [ComposerToolV2] — the same registry the rail and the palette
 * read — never a private formatting path:
 * - `Ctrl/Cmd+B/I/E/K/Q`, `Shift+X/D`: the historical rich-text chords;
 * - `Ctrl/Cmd+Shift+7/8/9`: 无序列表 / 有序列表 / 引用 (`CFluxDo`'s list/quote chords);
 * - `Ctrl/Cmd+Alt+1..4`: 标题 1–4, carried as [ComposerShortcutV2.headingLevel].
 */
internal fun composerShortcutV2(
    key: Key,
    command: Boolean,
    shift: Boolean,
    alt: Boolean = false,
): ComposerShortcutV2? {
    if (!command) return null
    if (alt) {
        return when (key) {
            Key.One -> ComposerShortcutV2(ComposerToolV2.Heading, headingLevel = 1)
            Key.Two -> ComposerShortcutV2(ComposerToolV2.Heading, headingLevel = 2)
            Key.Three -> ComposerShortcutV2(ComposerToolV2.Heading, headingLevel = 3)
            Key.Four -> ComposerShortcutV2(ComposerToolV2.Heading, headingLevel = 4)
            else -> null
        }
    }
    if (shift) {
        return when (key) {
            Key.X -> ComposerShortcutV2(ComposerToolV2.Strike)
            Key.D -> ComposerShortcutV2(ComposerToolV2.Details)
            Key.Seven -> ComposerShortcutV2(ComposerToolV2.BulletList)
            Key.Eight -> ComposerShortcutV2(ComposerToolV2.OrderedList)
            Key.Nine -> ComposerShortcutV2(ComposerToolV2.Quote)
            else -> null
        }
    }
    return when (key) {
        Key.B -> ComposerShortcutV2(ComposerToolV2.Bold)
        Key.I -> ComposerShortcutV2(ComposerToolV2.Italic)
        Key.E -> ComposerShortcutV2(ComposerToolV2.InlineCode)
        Key.K -> ComposerShortcutV2(ComposerToolV2.Link)
        Key.Q -> ComposerShortcutV2(ComposerToolV2.Quote)
        else -> null
    }
}

@Composable
private fun DiscardConfirmV2(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    ThreadSheetScaffold(
        title = "放弃未发布的内容？",
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "继续编辑",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = onConfirm,
                text = "放弃",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = "已输入的内容会保存为本机草稿（若本机提供草稿存储），下次打开这个版块可以继续编辑。",
            style = typography.uiBody,
            color = colors.inkSecondary,
            modifier = Modifier.padding(bottom = spacing.s4),
        )
        Spacer(Modifier.height(spacing.s2))
    }
}
