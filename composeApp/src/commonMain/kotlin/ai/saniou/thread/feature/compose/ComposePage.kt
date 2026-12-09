package ai.saniou.thread.feature.compose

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
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.theme.ThreadTheme

internal const val COMPOSE_PAGE_TAG = "feature-thread-compose-page"
internal const val COMPOSE_CHANNELS_TAG = "thread-compose-channels"
internal const val COMPOSE_TITLE_FIELD_TAG = "thread-compose-title-field"
internal const val COMPOSE_BODY_FIELD_TAG = "thread-compose-body-field"
internal const val COMPOSE_ATTACHMENT_TAG = "thread-compose-attachment"
internal const val COMPOSE_DRAFT_PROMPT_TAG = "thread-compose-draft-prompt"
internal const val COMPOSE_PREVIEW_TAG = "thread-compose-preview"
internal const val COMPOSE_UPLOAD_TAG = "thread-compose-upload"
internal const val COMPOSE_POLL_TAG = "feature-thread-compose-poll"
internal const val COMPOSE_POLL_QUESTION_TAG = "feature-thread-compose-poll-question"
internal const val COMPOSE_POLL_DURATION_TAG = "thread-compose-poll-duration"

/** Stable row tag for tests and for hosts that need to address a channel. */
internal fun composeChannelTag(channelId: String): String = "thread-compose-channel-$channelId"

/** Stable tag for one poll option row. */
internal fun composePollOptionTag(index: Int): String = "thread-compose-poll-option-$index"

/** Which modal tool editor the page currently shows. */
internal enum class ComposeSheet { Emoji, Phrases, Dice, Date }

/**
 * Host bridge for shell-owned back intents (phone header back, Esc, platform back).
 *
 * The shell dispatches [ai.saniou.thread.feature.shell.WorkbenchAction.Back] without
 * knowing about the page. The Compose route binds a handler here; when it returns
 * `true` the host must not pop, because the page opened its unsaved-changes confirm.
 */
@Stable
class ComposeBackGuard {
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
fun ComposeScreen(
    dependencies: ComposeDependencies,
    modifier: Modifier = Modifier,
    initialSourceId: String? = null,
    initialChannelId: String? = null,
    backGuard: ComposeBackGuard? = null,
    onClose: (ComposeResult?) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, initialSourceId, initialChannelId) {
        ComposeStore(
            dependencies = dependencies,
            scope = scope,
            initialState = ComposeState(selectedSourceId = initialSourceId),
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
                    store.dispatch(ComposeEvent.DiscardDismissed)
                    true
                }

                current.submitting || current.hasUnsavedInput -> {
                    store.dispatch(ComposeEvent.CancelRequested)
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
                is ComposeEffect.Finished -> if (!closed) {
                    closed = true
                    latestOnClose(effect.result)
                }

                ComposeEffect.Cancelled -> if (!closed) {
                    closed = true
                    latestOnClose(null)
                }

                else -> Unit
            }
        }
    }

    ComposePage(state = state, onEvent = store::dispatch, modifier = modifier)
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
fun ComposePage(
    state: ComposeState,
    onEvent: (ComposeEvent) -> Unit,
    modifier: Modifier = Modifier,
    /** Clipboard the 剪切/复制/粘贴 row writes and reads; tests inject a refusing fake. */
    clipboard: ComposerClipboard = rememberComposerClipboard(),
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val focusRequester = remember { FocusRequester() }
    val textState = rememberComposerTextState(state.body)
    var sheet by remember { mutableStateOf<ComposeSheet?>(null) }
    var quickNonce by remember { mutableIntStateOf(0) }
    /** The platform's own reason when the clipboard refused; cleared by the next attempt. */
    var clipboardError by remember { mutableStateOf<String?>(null) }
    val availability = state.toolAvailability
    val editControls = rememberComposerEditControls(
        textState = textState,
        clipboard = clipboard,
        onTextChange = { onEvent(ComposeEvent.BodyChanged(it)) },
        onClipboardFeedback = { clipboardError = it },
    )

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    fun applyEdit(edit: ComposerTextEdit?) {
        if (edit == null) return
        textState.apply(edit)
        onEvent(ComposeEvent.BodyChanged(edit.text))
    }

    fun applyTool(tool: ComposerTool) {
        when (tool) {
            ComposerTool.Emoji, ComposerTool.Phrase, ComposerTool.Dice ->
                sheet = when (tool) {
                    ComposerTool.Emoji -> ComposeSheet.Emoji
                    ComposerTool.Phrase -> ComposeSheet.Phrases
                    else -> ComposeSheet.Dice
                }

            ComposerTool.LocalDate -> sheet = ComposeSheet.Date
            ComposerTool.Attachment -> onEvent(ComposeEvent.PickAttachment)
            ComposerTool.Media -> onEvent(ComposeEvent.PickMedia)
            ComposerTool.Poll -> onEvent(ComposeEvent.TogglePoll)
            ComposerTool.Preview -> onEvent(ComposeEvent.TogglePreview)
            ComposerTool.Fullscreen -> onEvent(ComposeEvent.ToggleFullscreen)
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
                val chord = composerShortcut(
                    key = event.key,
                    command = command,
                    shift = event.isShiftPressed,
                    alt = event.isAltPressed,
                )
                when {
                    chord != null && availability.markdown -> {
                        applyEdit(composerApplyShortcut(chord, textState.text, textState.selection))
                        true
                    }

                    command && event.isShiftPressed && event.key == Key.P -> {
                        quickNonce += 1
                        true
                    }

                    command && (event.key == Key.Enter || event.key == Key.NumPadEnter) -> {
                        if (!state.previewMode) onEvent(ComposeEvent.Submit)
                        true
                    }

                    event.key == Key.Escape -> {
                        when {
                            sheet != null -> sheet = null
                            state.fullscreen -> onEvent(ComposeEvent.ToggleFullscreen)
                            state.confirmDiscard -> onEvent(ComposeEvent.DiscardDismissed)
                            else -> onEvent(ComposeEvent.CancelRequested)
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
                    .widthIn(max = ThreadTheme.window.panes.readingContentMax)
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s6, vertical = spacing.s6),
                verticalArrangement = Arrangement.spacedBy(spacing.s4),
            ) {
                if (state.previewMode) {
                    ComposePreview(state = state, onEvent = onEvent)
                } else {
                    SourceSection(state = state, onEvent = onEvent)
                    ChannelSection(state = state, onEvent = onEvent)
                    ComposeDraftPrompt(state = state, onEvent = onEvent)
                    if (state.showsTitleField) {
                        ComposeTitleField(state = state, onEvent = onEvent)
                    }
                    ComposeBodySection(
                        state = state,
                        onEvent = onEvent,
                        textState = textState,
                        onTool = ::applyTool,
                        quickPanelNonce = quickNonce,
                        editControls = editControls,
                        clipboardError = clipboardError,
                    )
                    ComposeOptionsSection(state = state, onEvent = onEvent)
                    ComposePollSection(state = state, onEvent = onEvent)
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
                        onClick = { onEvent(ComposeEvent.OpenDraftList) },
                        text = "草稿",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Large,
                        enabled = !state.submitting,
                    )
                    ThreadButton(
                        onClick = { onEvent(ComposeEvent.CancelRequested) },
                        text = "取消",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Large,
                        enabled = !state.submitting,
                    )
                    ThreadButton(
                        onClick = { onEvent(ComposeEvent.TogglePreview) },
                        text = if (state.previewMode) "返回编辑" else "预览",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Large,
                        enabled = !state.submitting,
                    )
                    if (!state.previewMode) {
                        ThreadButton(
                            onClick = { onEvent(ComposeEvent.Submit) },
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
        ComposePageSheets(
            sheet = sheet,
            state = state,
            textState = textState,
            onEvent = onEvent,
            onSheetDismiss = { sheet = null },
            onInsert = { snippet ->
                applyEdit(composerInsert(textState.text, textState.selection, snippet))
            },
            onInsertDate = { date ->
                applyEdit(
                    composerApplyTool(
                        ComposerTool.LocalDate,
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
internal data class ComposerShortcut(
    val tool: ComposerTool,
    val headingLevel: Int? = null,
)

/**
 * Ctrl/⌘ shortcuts the Markdown toolbar honours (CFluxDo's editor shortcuts).
 *
 * Every chord is an alias onto [ComposerTool] — the same registry the rail and the palette
 * read — never a private formatting path:
 * - `Ctrl/Cmd+B/I/E/K/Q`, `Shift+X/D`: the historical rich-text chords;
 * - `Ctrl/Cmd+Shift+7/8/9`: 无序列表 / 有序列表 / 引用 (`CFluxDo`'s list/quote chords);
 * - `Ctrl/Cmd+Alt+1..4`: 标题 1–4, carried as [ComposerShortcut.headingLevel].
 */
internal fun composerShortcut(
    key: Key,
    command: Boolean,
    shift: Boolean,
    alt: Boolean = false,
): ComposerShortcut? {
    if (!command) return null
    if (alt) {
        return when (key) {
            Key.One -> ComposerShortcut(ComposerTool.Heading, headingLevel = 1)
            Key.Two -> ComposerShortcut(ComposerTool.Heading, headingLevel = 2)
            Key.Three -> ComposerShortcut(ComposerTool.Heading, headingLevel = 3)
            Key.Four -> ComposerShortcut(ComposerTool.Heading, headingLevel = 4)
            else -> null
        }
    }
    if (shift) {
        return when (key) {
            Key.X -> ComposerShortcut(ComposerTool.Strike)
            Key.D -> ComposerShortcut(ComposerTool.Details)
            Key.Seven -> ComposerShortcut(ComposerTool.BulletList)
            Key.Eight -> ComposerShortcut(ComposerTool.OrderedList)
            Key.Nine -> ComposerShortcut(ComposerTool.Quote)
            else -> null
        }
    }
    return when (key) {
        Key.B -> ComposerShortcut(ComposerTool.Bold)
        Key.I -> ComposerShortcut(ComposerTool.Italic)
        Key.E -> ComposerShortcut(ComposerTool.InlineCode)
        Key.K -> ComposerShortcut(ComposerTool.Link)
        Key.Q -> ComposerShortcut(ComposerTool.Quote)
        else -> null
    }
}

@Composable
private fun DiscardConfirm(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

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
