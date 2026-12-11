package ai.saniou.thread.ui.pages.feed

import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.components.primitives.ThreadToastHostState
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.feed.FeedEvent
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.feed.FeedStore
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.ui.pages.channels.ReaderToolbar
import ai.saniou.thread.ui.pages.channels.ThreadReaderHost
import ai.saniou.thread.ui.shell.ThreadPaneCount
import ai.saniou.thread.ui.shell.ThreadShellClass
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Test tags of the Feed destination; assertions never look at pixels. */
object ThreadFeedTestTags {
    const val Page: String = "thread-feed-page"
    const val List: String = "thread-feed-list"
    const val Reader: String = "thread-feed-reader"
    const val Toolbar: String = "thread-feed-toolbar"
    const val Filters: String = "thread-feed-filters"
    const val Rows: String = "thread-feed-rows"
    const val Skeleton: String = "thread-feed-skeleton"
    const val Footer: String = "thread-feed-footer"
    const val SourceFailures: String = "thread-feed-source-failures"

    fun row(itemId: String): String = "thread-feed-row-$itemId"
}

/**
 * The Feed destination of contract §7.1: a real feed list and the shared thread reader.
 *
 * Data comes from the feed store (`FeedStore` over `FeedDependencies`), so source
 * scoping, filters, paging, per-source retry and read bookkeeping are the behaviour the
 * page already ships. This file only decides geometry and which row is open; the reader is
 * `ThreadReaderHost`, the same one the Channels destination composes.
 *
 * Wide windows are two continuous columns of the one workspace window (fixed 360dp list +
 * reader, 1dp hairline between). The narrow class is a single column: the list, then the
 * reader as a drill-down with a back button. J/K move a local list
 * cursor, Enter opens, Esc returns from the reader; the cursor is page state, not a global
 * registry.
 */
@Composable
fun ThreadFeedPage(
    feedDependencies: FeedDependencies,
    threadDependencies: ThreadDependencies,
    shellClass: ThreadShellClass,
    /** Workspace toast host, so the reader's 已复制 / 举报失败 effects are painted. */
    toastHost: ThreadToastHostState? = null,
    modifier: Modifier = Modifier,
    /** ⌘R / F5 from the workspace key handler: re-read this page, not some other one. */
    refreshRequest: Int = 0,
) {
    val scope = rememberCoroutineScope()
    val store = remember(feedDependencies) {
        FeedStore(dependencies = feedDependencies, scope = scope)
    }
    LaunchedEffect(store) { store.start() }
    LaunchedEffect(refreshRequest) {
        if (refreshRequest != 0) store.dispatch(FeedEvent.Refresh)
    }
    val state by store.state.collectAsState()
    val selection = remember { ThreadFeedSelection() }
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val motion = ThreadTheme.motion
    var cursor by remember { mutableIntStateOf(NO_CURSOR) }

    // The list owns the keyboard while nothing else has focus; a reply field consumes its own
    // characters first, so J/K inside the reader's composer never moves the list cursor.
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    // A reload that shrinks the list must not keep the cursor past the last row.
    LaunchedEffect(state.items.size) {
        if (cursor > state.items.lastIndex) cursor = state.items.lastIndex
    }
    LaunchedEffect(cursor) {
        if (cursor < 0) return@LaunchedEffect
        if (motion.reducedMotion) listState.scrollToItem(cursor)
        else listState.animateScrollToItem(cursor)
    }

    val openRow: (FeedItem) -> Unit = { item ->
        val index = state.items.indexOfFirst { row -> row.id == item.id }
        if (index >= 0) cursor = index
        selection.open(item, state.sources.firstOrNull { source -> source.id == item.sourceId })
        // `ToggleRead` is the only per-row read event the reducer exposes. Dispatching it
        // only for an unread row means it can never flip a read row back; the store turns it
        // into `FeedDependencies.setRead(item, true)`.
        if (item.unread) store.dispatch(FeedEvent.ToggleRead(item.id))
    }
    val closeReader: (() -> Unit)? = if (shellClass.panes == ThreadPaneCount.One) {
        { selection.close() }
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(ThreadFeedTestTags.Page)
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                feedShortcutsThread(
                    event = event,
                    items = state.items,
                    cursor = cursor,
                    onMoveCursor = { next -> cursor = next },
                    onOpen = openRow,
                    onCloseReader = closeReader,
                )
            },
    ) {
        when (shellClass.panes) {
            ThreadPaneCount.One -> {
                val target = selection.target
                if (selection.stage == ThreadFeedStage.Reader && target != null) {
                    FeedReaderSlot(
                        target = target,
                        threadDependencies = threadDependencies,
                        toastHost = toastHost,
                        modifier = Modifier.fillMaxSize(),
                        onBack = closeReader,
                        onOpenTopic = { sourceId, topicId ->
                            selection.openTopic(
                                topicId = topicId,
                                sourceId = sourceId,
                                sourceName = sourceId,
                                source = state.sources.firstOrNull { it.id == sourceId },
                            )
                        },
                    )
                } else {
                    ThreadFeedListPane(
                        state = state,
                        onEvent = store::dispatch,
                        openItemId = target?.itemId,
                        cursor = cursor,
                        onOpenRow = openRow,
                        listState = listState,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            else -> Row(modifier = Modifier.fillMaxSize()) {
                ThreadFeedListPane(
                    state = state,
                    onEvent = store::dispatch,
                    openItemId = selection.target?.itemId,
                    cursor = cursor,
                    onOpenRow = openRow,
                    listState = listState,
                    modifier = Modifier.width(ThreadLayout.feedListWidth).fillMaxHeight(),
                )
                FeedPaneDivider()
                FeedReaderSlot(
                    target = selection.target,
                    threadDependencies = threadDependencies,
                    toastHost = toastHost,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onBack = null,
                    onOpenTopic = { sourceId, topicId ->
                        selection.openTopic(
                            topicId = topicId,
                            sourceId = sourceId,
                            sourceName = sourceId,
                            source = state.sources.firstOrNull { it.id == sourceId },
                        )
                    },
                )
            }
        }
    }
}

/** Sentinels are cheaper than a nullable index and keep `coerceIn` readable. */
private const val NO_CURSOR = -1

/** 1dp hairline between the feed list and the reader column. */
@Composable
private fun FeedPaneDivider() {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(ThreadTheme.colors.hairline),
    )
}

/**
 * J/K (and the arrow keys) move the list cursor, Enter opens it, Esc leaves the narrow reader.
 *
 * The cursor is an index into the rows the page is showing, so a merged retry page makes the
 * list shorter/longer under the same cursor instead of holding a stale id.
 */
private fun feedShortcutsThread(
    event: KeyEvent,
    items: List<FeedItem>,
    cursor: Int,
    onMoveCursor: (Int) -> Unit,
    onOpen: (FeedItem) -> Unit,
    onCloseReader: (() -> Unit)?,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val modifier = event.isCtrlPressed || event.isMetaPressed
    fun move(delta: Int): Boolean {
        onMoveCursor(
            if (items.isEmpty()) NO_CURSOR else (cursor + delta).coerceIn(0, items.lastIndex),
        )
        return true
    }
    return when {
        (event.key == Key.J || event.key == Key.DirectionDown) && !modifier -> move(1)
        (event.key == Key.K || event.key == Key.DirectionUp) && !modifier -> move(-1)
        event.key == Key.Enter || event.key == Key.NumPadEnter -> {
            val item = items.getOrNull(cursor) ?: items.firstOrNull()
            if (item == null) false else {
                onOpen(item)
                true
            }
        }
        event.key == Key.Escape && onCloseReader != null -> {
            onCloseReader()
            true
        }
        else -> false
    }
}

@Composable
private fun FeedReaderSlot(
    target: ThreadFeedTarget?,
    threadDependencies: ThreadDependencies,
    toastHost: ThreadToastHostState?,
    modifier: Modifier,
    onBack: (() -> Unit)?,
    onOpenTopic: ((String, String) -> Unit)? = null,
) {
    if (target == null) {
        Column(
            modifier = modifier
                .fillMaxHeight()
                .testTag(ThreadFeedTestTags.Reader),
        ) {
            ReaderToolbar(title = "阅读", subtitle = null, onBack = null, onRefresh = null)
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ThreadEmpty(
                    title = "没有打开的主题",
                    message = "在信息流里选一条，内容会在这里打开。",
                )
            }
        }
        return
    }
    ThreadReaderHost(
        topicId = target.topicId,
        sourceId = target.sourceId,
        sourceName = target.sourceName,
        accent = target.accent,
        capabilities = target.capabilities,
        channelName = target.channelName,
        dependencies = threadDependencies,
        toastHost = toastHost,
        modifier = modifier,
        onBack = onBack,
        onOpenTopic = onOpenTopic,
        testTag = ThreadFeedTestTags.Reader,
        backContentDescription = "返回信息流",
    )
}
