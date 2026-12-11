package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.block.BlockedRowsBanner
import ai.saniou.thread.feature.block.ProvideBlockReveal
import ai.saniou.thread.feature.block.rememberBlockReveal
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.design.primitives.rememberThreadTextInputFocusTracker
import kotlinx.coroutines.flow.distinctUntilChanged

private const val THREAD_PAGE_TAG = "thread-thread-page"
internal const val THREAD_STREAM_TAG = "thread-thread-stream"
private const val READING_MEASURE_MAX = 720

/**
 * T4 / Thread reader.
 *
 * Reading header 56 → sticky filter bar 44 → centered 720dp reading column
 * (title block, OP, replies, paging footer) → one composer dock. The floor rail
 * appears only on desktop; the dock appears only when the dialect supports
 * replies and the thread is not locked.
 *
 * The list scrolls through [ThreadState.scrollRequest], not through a raw focus id, so
 * prepending an earlier window can restore the reader's anchor even when the anchor post did
 * not change. A loading or failed window never unmounts the loaded header/posts.
 */
@Composable
fun ThreadPage(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onAuthorClick: ((String) -> Unit)? = null,
    /** Non-null only for PM topics on a source that can manage recipients. */
    onOpenParticipants: (() -> Unit)? = null,
    /**
     * Opens a 相关话题. The host owns the route grammar, so the page only reports the topic id
     * the footer row carried; null keeps the footer rows inert rather than guessing a route.
     */
    onOpenTopic: ((String) -> Unit)? = null,
    /**
     * Opens the topic's channel page (Tieba 吧 / Discourse 分类 / board). The host owns the route
     * grammar, so a page without this callback keeps the breadcrumb as plain text; the header
     * never renders a channel control that could only send the reader nowhere.
     */
    onOpenChannel: ((sourceId: String, channelId: String) -> Unit)? = null,
    /**
     * The thread port the reading tools call (AI summary, edit history, live channel, nested
     * answers). `null` keeps the tools hidden: a page without a port must not show a control
     * that could only fail.
     */
    dependencies: ThreadDependencies? = null,
    /**
     * The reading-scoped body size. `null` creates the page's own persisted control; a test
     * may inject an in-memory one so a click never writes the reader's home directory.
     */
    readingTypeScale: ThreadReadingTypeScaleState? = null,
) {
    val colors = ThreadTheme.colors
    val window = ThreadTheme.window
    val listState = rememberLazyListState()
    // The reading pane owns G / ⇧3 (jump) and Shift+L, the chords its own menu advertises.
    // Focus is requested on entry, and an unconsumed key still bubbles to the shell,
    // so ⌘K / Esc / F5 keep working while the pane sits under the pointer.
    val pageFocus = remember { FocusRequester() }
    val textInputFocus = rememberThreadTextInputFocusTracker()
    LaunchedEffect(Unit) { runCatching { pageFocus.requestFocus() } }
    // A sheet takes focus when it opens, so closing it leaves focus nowhere: without
    // this the reader's `G` / `Shift+L` / arrow keys stop working after the first
    // dialog. Re-arm the page as soon as the last overlay is gone.
    val overlayOpen = state.jumpDialogOpen ||
        state.reference.open ||
        state.watchSheetOpen ||
        state.deleteTargetPostId != null ||
        state.boostComposer.open ||
        state.boostDeleteTarget != null ||
        state.boostFlagTarget != null
    LaunchedEffect(overlayOpen) {
        if (!overlayOpen) runCatching { pageFocus.requestFocus() }
    }
    val headerItems = streamHeaderItemCount(state)
    // One reveal state for the whole page: the banner's reveal-all and a single floor's
    // 显示 button drive the same holder, so the count and the rows can never disagree.
    val blockReveal = rememberBlockReveal()
    // Reading tools (TOC, AI summary, edit history, nested sheet, live channel) own their own
    // state; they never change what a page request returns.
    val readingScope = rememberCoroutineScope()
    // The store observes the page state through a flow: the reducer state is the single
    // source of truth for posts/floors, and the reading tools never copy it.
    val readingStateFlow = remember { kotlinx.coroutines.flow.MutableStateFlow(state) }
    LaunchedEffect(state) { readingStateFlow.value = state }
    val readingStore = remember(dependencies, state.header?.topicId) {
        dependencies?.let { port ->
            ThreadReadingStore(
                dependencies = port,
                scope = readingScope,
                mainState = readingStateFlow,
                onEvent = onEvent,
            )
        }
    }
    DisposableEffect(readingStore) {
        readingStore?.start()
        onDispose { readingStore?.stop() }
    }
    val reading = readingStore?.state?.collectAsState()?.value ?: ThreadReadingState()
    val rememberedTypeScale = rememberThreadReadingTypeScale()
    val typeScale = readingTypeScale ?: rememberedTypeScale
    val currentFloor by remember(state.posts.size, headerItems) {
        derivedStateOf {
            state.posts.getOrNull(listState.firstVisibleItemIndex - headerItems)?.floor
        }
    }
    // Immersive reading keeps the OP only: the mode's own promise, applied to the loaded
    // window without a second request.
    val displayedState = if (reading.immersive) {
        state.copy(posts = state.posts.filter { it.kind == PostKind.Original })
    } else {
        state
    }

    LaunchedEffect(state.scrollRequest?.nonce) {
        val request = state.scrollRequest ?: return@LaunchedEffect
        val index = state.posts.indexOfFirst { it.id == request.postId }
        if (index >= 0) listState.animateScrollToItem(index + headerItems)
    }
    LaunchedEffect(listState, state.posts.size, state.viewMode, state.topicSearch.active) {
        // The flat stream is not mounted in 树形 or result mode; indexing its rows from this
        // list would mark posts the reader cannot see.
        if (state.viewMode != ThreadViewMode.Flat || state.topicSearch.active) {
            return@LaunchedEffect
        }
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { index ->
                val post = state.posts.getOrNull(index - headerItems) ?: return@collect
                onEvent(ThreadEvent.AnchorChanged(post.id))
                if (post.id !in state.readPostIds) {
                    onEvent(ThreadEvent.MarkRead(setOf(post.id)))
                }
            }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .focusRequester(pageFocus)
            .focusable()
            .onKeyEvent { event ->
                threadShortcuts(
                    state = state,
                    event = event,
                    onEvent = onEvent,
                    textInputFocused = textInputFocus.isFocused,
                    onOpenSummary = readingStore?.let { store -> { store.openSummary() } },
                )
            }
            .testTag(THREAD_PAGE_TAG),
    ) {
        ThreadReadingHost(
            state = state,
            reading = reading,
            store = readingStore,
            listState = listState,
            headerItems = headerItems,
            currentFloor = currentFloor,
            onEvent = onEvent,
            bodyScale = typeScale.scale,
        ) {
        Column(Modifier.fillMaxSize()) {
            ThreadReadingHeader(
                state = state,
                onEvent = onEvent,
                onBack = onBack,
                onOpenParticipants = onOpenParticipants,
                onOpenChannel = onOpenChannel?.let { open ->
                    { channelId -> open(state.header?.sourceId.orEmpty(), channelId) }
                },
                onOpenSummary = readingStore?.let { store -> { store.openSummary() } },
            )
            if (state.sourceMode) ThreadSourceEditorTab(state = state, onEvent = onEvent)
            if (state.variant == ThreadVariant.Article) {
                ReadingProgress(state)
            }
            ThreadFilterBar(
                state = state,
                onEvent = onEvent,
                immersive = reading.immersive,
                immersiveAvailable = readingStore != null,
                onToggleImmersive = { readingStore?.toggleImmersive() },
                readingTypeScale = typeScale,
            )
            state.bookmarkUpdate?.let { offer ->
                ThreadBookmarkUpdateStrip(offer = offer, onEvent = onEvent)
            }
            state.bannerMessage?.let { message ->
                ThreadBanner(
                    message = message,
                    actionLabel = "重试",
                    onAction = { onEvent(ThreadEvent.Refresh) },
                )
            }
            BlockedRowsBanner(
                hidden = state.blockedCount,
                revealedAll = blockReveal.revealAll,
                onToggle = blockReveal::toggleAll,
            )
            Row(Modifier.weight(1f).fillMaxWidth()) {
                if (state.sourceMode) {
                    ThreadSourceActivityBar(state = state, onEvent = onEvent)
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    ProvideBlockReveal(blockReveal) {
                        ThreadStream(
                            state = displayedState,
                            listState = listState,
                            onEvent = onEvent,
                            onAuthorClick = onAuthorClick,
                            onOpenTopic = onOpenTopic,
                        )
                    }
                }
                if (window.isDesktop || window.isStudio) {
                    ThreadFloorRail(state = state, onEvent = onEvent)
                }
            }
            if (state.sourceMode) ThreadSourceStatusBar(state)
            // A source without a live channel still knows how many floors the server has:
            // the gap between the declared highest floor and the newest one in memory is the
            // explicit "new replies" affordance (never a fabricated count).
            val unloadedGap = if (state.serverWindows && state.hasNext) {
                (state.highestFloor - (state.posts.maxOfOrNull { it.floor ?: 0L } ?: 0L))
                    .coerceAtLeast(0L)
            } else {
                0L
            }
            if (reading.live.newReplies == 0) {
                ThreadGapPill(
                    count = unloadedGap,
                    onJump = { onEvent(ThreadEvent.JumpToFloor(state.highestFloor.toString())) },
                )
            }
            if (readingStore != null) {
                ThreadLiveStrip(
                    live = reading.live,
                    typingLabel = reading.typingLabel,
                    onJumpToNewest = readingStore::jumpToNewest,
                    onRefresh = readingStore::refreshFromLiveNotice,
                    onDismissNotice = readingStore::dismissLiveNotice,
                )
            }
            when {
                state.isLocked -> ThreadLockedBanner()
                state.variant != ThreadVariant.Article &&
                    state.dialect.supportsComposer &&
                    state.header != null -> ComposerDock(state = state, onEvent = onEvent)
            }
        }
        }
        ThreadPageOverlays(state = state, onEvent = onEvent, onOpenTopic = onOpenTopic)
    }
}

/** Centers the reading column and caps it at 720dp (42em). */
@Composable
internal fun ReadingColumn(
    state: ThreadState,
    content: @Composable () -> Unit,
) {
    val gutter = if (ThreadTheme.window.isPhone) {
        ThreadTheme.spacing.gutterPagePhone
    } else {
        ThreadTheme.spacing.s8
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = READING_MEASURE_MAX.dp)
                .fillMaxWidth()
                .padding(horizontal = gutter),
        ) {
            content()
        }
    }
}

/** Title + divider + optional reverse marker + optional previous-window row. */
private fun streamHeaderItemCount(state: ThreadState): Int {
    var count = 2
    if (state.reverseMarker != null) count += 1
    if (state.hasPrevious) count += 1
    return count
}


/**
 * Reading-pane chords.
 *
 * [ThreadPageHeader] advertises `G` (跳转楼层) and `Shift+L` (跳到首条未读) in its
 * overflow menu; before this handler existed the labels named keys nothing
 * listened for. The reading pane also owns the reference's `Shift+3` alias for `G`
 * (both open the same jump dialog). Only unmodified (or shift-only) chords are taken, and never while
 * a text field is focused, so typing in the composer or the in-topic search field
 * is untouched. Everything else returns false and bubbles to the shell.
 */
private fun threadShortcuts(
    state: ThreadState,
    event: KeyEvent,
    onEvent: (ThreadEvent) -> Unit,
    textInputFocused: Boolean,
    onOpenSummary: (() -> Unit)? = null,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (textInputFocused) return false
    if (event.isCtrlPressed || event.isMetaPressed) {
        // Ctrl/Cmd+L is the one modified chord the reading pane owns. It is advertised only
        // where the source really ships a summary connector, and the sheet reports the
        // port's own failure when the connector is missing anyway.
        val openSummary = onOpenSummary
        val summaryChord = event.key == Key.L &&
            !event.isShiftPressed &&
            !event.isAltPressed
        return if (summaryChord && openSummary != null && state.dialect.supportsTopicSummary) {
            openSummary()
            true
        } else {
            false
        }
    }
    return when {
        event.key == Key.J || event.key == Key.DirectionDown -> {
            onEvent(ThreadEvent.FocusAdjacentPost(delta = 1))
            true
        }

        event.key == Key.K || event.key == Key.DirectionUp -> {
            onEvent(ThreadEvent.FocusAdjacentPost(delta = -1))
            true
        }

        event.key == Key.MoveHome -> {
            onEvent(ThreadEvent.FocusFirstPost)
            true
        }

        event.key == Key.MoveEnd -> {
            onEvent(ThreadEvent.FocusLastPost)
            true
        }

        // Enter opens the focused floor's body (the spec's "focus/expand" on T).
        (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
            state.focusPostId != null -> {
            onEvent(ThreadEvent.ToggleBodyExpanded(state.focusPostId))
            true
        }

        // 跳转楼层. `G` is the documented chord and `⇧3` is the alias the reference
        // advertises (§4.2 row 16); both open the same dialog, and a dialect without
        // jump support leaves the key bubbling instead of opening nothing.
        (event.key == Key.G && !event.isShiftPressed) ||
            (event.key == Key.Three && event.isShiftPressed) -> {
            if (!state.dialect.supportsJump) return false
            onEvent(ThreadEvent.OpenJumpDialog)
            true
        }

        event.key == Key.L && event.isShiftPressed -> {
            if (state.firstUnreadPostId == null) return false
            onEvent(ThreadEvent.JumpToFirstUnread)
            true
        }

        // 在浏览器打开: the canonical topic URL the source delivered, never a guessed one.
        event.key == Key.O && !event.isShiftPressed && !event.isAltPressed -> {
            val link = state.header?.link?.takeIf { it.isNotBlank() } ?: return false
            onEvent(OpenExternalUrl(link))
            true
        }

        else -> {
            // Floor actions on the focused row (R/Q/L/S/B/E/Shift+1/D, F/Shift+R/Shift+S).
            // A chord whose action is unavailable returns null and stays inert.
            val chord = threadFloorChord(
                state = state,
                key = event.key,
                shift = event.isShiftPressed,
                ctrl = event.isCtrlPressed,
                alt = event.isAltPressed,
            ) ?: return false
            onEvent(chord)
            true
        }
    }
}
