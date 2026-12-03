package ai.saniou.thread.v2.compose

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadMinTouchTargetV2
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

private const val COMPOSE_PAGE_TAG = "v2-compose-page"
private const val COMPOSE_CHANNELS_TAG = "v2-compose-channels"
private const val COMPOSE_TITLE_FIELD_TAG = "v2-compose-title-field"
private const val COMPOSE_BODY_FIELD_TAG = "v2-compose-body-field"
private const val COMPOSE_ATTACHMENT_TAG = "v2-compose-attachment"

/** Stable row tag for tests and for hosts that need to address a channel. */
internal fun composeChannelTagV2(channelId: String): String = "v2-compose-channel-$channelId"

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

                is ComposeEffectV2.LoadSources,
                is ComposeEffectV2.LoadChannels,
                is ComposeEffectV2.RefreshChannels,
                is ComposeEffectV2.Submit,
                is ComposeEffectV2.PersistDraft,
                is ComposeEffectV2.DiscardDraft,
                ComposeEffectV2.PickAttachment,
                -> Unit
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
 * with the error inline. Drafts are persisted through the port (restored only while
 * the form is blank, autosaved while typing, flushed on back) and attachments use the
 * platform picker when the host supplies one (the button is capability-gated; a host
 * without a picker simply returns null and nothing is attached).
 */
@Composable
fun ComposePageV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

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
                when {
                    command && (event.key == Key.Enter || event.key == Key.NumPadEnter) -> {
                        onEvent(ComposeEventV2.Submit)
                        true
                    }

                    event.key == Key.Escape -> {
                        onEvent(
                            if (state.confirmDiscard) {
                                ComposeEventV2.DiscardDismissed
                            } else {
                                ComposeEventV2.CancelRequested
                            },
                        )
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
                SourceSectionV2(state = state, onEvent = onEvent)
                ChannelSectionV2(state = state, onEvent = onEvent)

                if (state.showsTitleField) {
                    ThreadTextField(
                        value = state.title,
                        onValueChange = { onEvent(ComposeEventV2.TitleChanged(it)) },
                        label = "标题",
                        placeholder = "给主题起一个标题",
                        error = state.validation.title,
                        enabled = !state.submitting,
                        maxLength = ComposeLimitsV2.TITLE_MAX_LENGTH,
                        fieldModifier = Modifier.testTag(COMPOSE_TITLE_FIELD_TAG),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
                    ThreadTextField(
                        value = state.body,
                        onValueChange = { onEvent(ComposeEventV2.BodyChanged(it)) },
                        label = "正文",
                        placeholder = "写点什么…",
                        error = state.validation.body,
                        enabled = !state.submitting,
                        singleLine = false,
                        appearance = ThreadTextFieldAppearanceV2.Boxed,
                        fieldModifier = Modifier.testTag(COMPOSE_BODY_FIELD_TAG),
                    )
                    state.attachment?.let { attachment ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(COMPOSE_ATTACHMENT_TAG),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                        ) {
                            ThreadTag(
                                text = state.attachmentLabel ?: attachment.fileName,
                            )
                            ThreadIconButton(
                                contentDescription = "移除附件",
                                onClick = { onEvent(ComposeEventV2.AttachmentRemoved) },
                                enabled = !state.submitting,
                                size = ThreadIconButtonSizeV2.Compact,
                            ) { Text("×", style = typography.label, color = colors.inkMuted) }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.draftStatusLabel.isNotBlank()) {
                            Text(
                                text = state.draftStatusLabel,
                                style = typography.meta,
                                color = if (state.draftStatus == ComposeDraftStatusV2.Error) {
                                    colors.danger
                                } else {
                                    colors.inkMuted
                                },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        Text(
                            text = state.characterCountLabel,
                            style = typography.numeric,
                            color = if (state.characterCount > ComposeLimitsV2.BODY_MAX_LENGTH) {
                                colors.danger
                            } else {
                                colors.inkMuted
                            },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    ) {
                        if (state.selectedSource?.supportsAttachments == true) {
                            ThreadButton(
                                onClick = { onEvent(ComposeEventV2.PickAttachment) },
                                text = if (state.attachment == null) "添加附件" else "更换附件",
                                variant = ThreadButtonVariant.Secondary,
                                size = ThreadButtonSize.Compact,
                                enabled = !state.submitting,
                            )
                        }
                        if (state.hasDraftContent && !state.submitting) {
                            ThreadButton(
                                onClick = { onEvent(ComposeEventV2.ClearDraft) },
                                text = "清除草稿",
                                variant = ThreadButtonVariant.Quiet,
                                size = ThreadButtonSize.Compact,
                            )
                        }
                    }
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
                        onClick = { onEvent(ComposeEventV2.CancelRequested) },
                        text = "取消",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Large,
                        enabled = !state.submitting,
                    )
                    ThreadButton(
                        onClick = { onEvent(ComposeEventV2.Submit) },
                        text = "发布",
                        size = ThreadButtonSize.Large,
                        enabled = state.canSubmit,
                        loading = state.submitting,
                    )
                }

                Text(
                    text = "Ctrl/⌘ + Enter 发布 · Esc 取消",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }

        if (state.confirmDiscard) {
            DiscardConfirmV2(
                onDismiss = { onEvent(ComposeEventV2.DiscardDismissed) },
                onConfirm = { onEvent(ComposeEventV2.DiscardConfirmed) },
            )
        }
    }
}

@Composable
private fun SourceSectionV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        ThreadSectionHeader(title = "来源")
        when {
            state.sources.isEmpty() && state.error != null -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    Text(
                        text = state.error,
                        style = typography.uiBody,
                        color = colors.danger,
                        modifier = Modifier.weight(1f),
                    )
                    ThreadButton(
                        onClick = { onEvent(ComposeEventV2.Retry) },
                        text = "重试",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }

            state.sources.isEmpty() -> Row(
                modifier = Modifier.heightIn(min = ThreadMinTouchTargetV2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadSpinner(size = 16.dp)
                Text(
                    text = "正在读取可发帖的来源…",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }

            state.sources.size == 1 -> ThreadChip(
                label = state.sources.single().name,
                onClick = {},
                selected = true,
            )

            else -> {
                val selected = state.selectedSource ?: state.sources.first()
                ThreadSegmentedTabs(
                    options = state.sources,
                    selected = selected,
                    onSelect = { onEvent(ComposeEventV2.SelectSource(it.id)) },
                    label = { it.name },
                    enabled = !state.submitting,
                )
            }
        }
        if (state.validation.source != null) {
            Text(
                text = state.validation.source,
                style = typography.meta,
                color = colors.danger,
            )
        }
    }
}

@Composable
private fun ChannelSectionV2(
    state: ComposeStateV2,
    onEvent: (ComposeEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        ThreadSectionHeader(
            title = "版块",
            count = state.channels.takeIf { it.isNotEmpty() }?.size?.toString(),
            action = {
                ThreadIconButton(
                    contentDescription = "刷新版块",
                    onClick = { onEvent(ComposeEventV2.RefreshChannels) },
                    loading = state.channelsPhase == ComposeChannelsPhaseV2.Refreshing,
                    enabled = state.selectedSourceId != null && !state.submitting,
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Text("↻", style = typography.sectionTitle)
                }
            },
        )
        Box(modifier = Modifier.fillMaxWidth().testTag(COMPOSE_CHANNELS_TAG)) {
            when {
                state.channelsPhase == ComposeChannelsPhaseV2.Loading && !state.hasChannels -> Row(
                    modifier = Modifier.heightIn(min = ThreadMinTouchTargetV2),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    ThreadSpinner(size = 16.dp)
                    Text(
                        text = "正在读取版块…",
                        style = typography.meta,
                        color = colors.inkMuted,
                    )
                }

                state.channelsPhase == ComposeChannelsPhaseV2.Error && !state.hasChannels -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    Text(
                        text = state.channelsError ?: "版块读取失败",
                        style = typography.uiBody,
                        color = colors.danger,
                        modifier = Modifier.weight(1f),
                    )
                    ThreadButton(
                        onClick = { onEvent(ComposeEventV2.Retry) },
                        text = "重试",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                    )
                }

                !state.hasChannels -> Text(
                    text = "该来源没有可发帖的版块",
                    style = typography.meta,
                    color = colors.inkMuted,
                )

                else -> Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
                    if (state.channelsError != null) {
                        Text(
                            text = state.channelsError,
                            style = typography.meta,
                            color = colors.danger,
                        )
                    }
                    state.channelGroups.forEach { group ->
                        if (group.name.isNotBlank()) {
                            Text(
                                text = group.name,
                                style = typography.meta,
                                color = colors.inkMuted,
                                modifier = Modifier.padding(top = spacing.s2),
                            )
                        }
                        group.channels.forEach { channel ->
                            ThreadListRow(
                                title = channel.name,
                                meta = "",
                                onClick = { onEvent(ComposeEventV2.SelectChannel(channel.id)) },
                                selected = channel.id == state.selectedChannelId,
                                enabled = !state.submitting,
                                minHeight = ThreadMinTouchTargetV2,
                                modifier = Modifier.testTag(composeChannelTagV2(channel.id)),
                            )
                        }
                    }
                }
            }
        }
        if (state.validation.channel != null) {
            Text(
                text = state.validation.channel,
                style = typography.meta,
                color = colors.danger,
            )
        }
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
