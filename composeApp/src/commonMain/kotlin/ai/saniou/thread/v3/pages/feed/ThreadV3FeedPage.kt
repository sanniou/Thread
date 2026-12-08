package ai.saniou.thread.v3.pages.feed

import ai.saniou.coreui.v3.primitives.V3Empty
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedEventV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.feed.FeedStoreV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v3.pages.channels.ReaderToolbar
import ai.saniou.thread.v3.pages.channels.ThreadV3ReaderHost
import ai.saniou.thread.v3.shell.ThreadV3PaneCount
import ai.saniou.thread.v3.shell.ThreadV3ShellClass
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
object V3FeedTestTags {
    const val Page: String = "v3-feed-page"
    const val List: String = "v3-feed-list"
    const val Reader: String = "v3-feed-reader"
    const val Toolbar: String = "v3-feed-toolbar"
    const val Filters: String = "v3-feed-filters"
    const val Rows: String = "v3-feed-rows"
    const val Skeleton: String = "v3-feed-skeleton"
    const val Footer: String = "v3-feed-footer"
    const val SourceFailures: String = "v3-feed-source-failures"

    fun row(itemId: String): String = "v3-feed-row-$itemId"
}

/** Share of the content width the list asks for on a multi-pane window, before the 720 cap. */
private const val FEED_LIST_WIDTH_FRACTION = 0.45f

/**
 * The Feed destination of contract §7.1: a real feed list and the shared thread reader.
 *
 * Data comes from the v2 feed store (`FeedStoreV2` over `FeedDependenciesV2`), so source
 * scoping, filters, paging, per-source retry and read bookkeeping are the behaviour the v2
 * page already ships. This file only decides geometry and which row is open; the reader is
 * `ThreadV3ReaderHost`, the same one the Channels destination composes.
 *
 * Wide windows are two panes (list + reader, 1dp hairline). The narrow class is a single
 * column: the list, then the reader as a drill-down with a back button. J/K move a local list
 * cursor, Enter opens, Esc returns from the reader; the cursor is page state, not a global
 * registry.
 */
@Composable
fun ThreadV3FeedPage(
    feedDependencies: FeedDependenciesV2,
    threadDependencies: ThreadDependenciesV2,
    shellClass: ThreadV3ShellClass,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val store = remember(feedDependencies) {
        FeedStoreV2(dependencies = feedDependencies, scope = scope)
    }
    LaunchedEffect(store) { store.start() }
    val state by store.state.collectAsState()
    val selection = remember { ThreadV3FeedSelection() }
    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val motion = ThreadV3Theme.motion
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

    val openRow: (FeedItemV2) -> Unit = { item ->
        val index = state.items.indexOfFirst { row -> row.id == item.id }
        if (index >= 0) cursor = index
        selection.open(item, state.sources.firstOrNull { source -> source.id == item.sourceId })
        // `ToggleRead` is the only per-row read event the v2 reducer exposes. Dispatching it
        // only for an unread row means it can never flip a read row back; the store turns it
        // into `FeedDependenciesV2.setRead(item, true)`.
        if (item.unread) store.dispatch(FeedEventV2.ToggleRead(item.id))
    }
    val closeReader: (() -> Unit)? = if (shellClass.panes == ThreadV3PaneCount.One) {
        { selection.close() }
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(V3FeedTestTags.Page)
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                feedShortcutsV3(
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
            ThreadV3PaneCount.One -> {
                val target = selection.target
                if (selection.stage == ThreadV3FeedStage.Reader && target != null) {
                    FeedReaderSlot(
                        target = target,
                        threadDependencies = threadDependencies,
                        modifier = Modifier.fillMaxSize(),
                        onBack = closeReader,
                    )
                } else {
                    V3FeedListPane(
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

            else -> BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val listWidth = (maxWidth * FEED_LIST_WIDTH_FRACTION).coerceIn(
                    minimumValue = ThreadV3Layout.feedListMinWidth,
                    maximumValue = ThreadV3Layout.feedListMaxWidth,
                )
                Row(modifier = Modifier.fillMaxSize()) {
                    V3FeedListPane(
                        state = state,
                        onEvent = store::dispatch,
                        openItemId = selection.target?.itemId,
                        cursor = cursor,
                        onOpenRow = openRow,
                        listState = listState,
                        modifier = Modifier.width(listWidth),
                    )
                    FeedPaneDivider()
                    FeedReaderSlot(
                        target = selection.target,
                        threadDependencies = threadDependencies,
                        modifier = Modifier.weight(1f),
                        onBack = null,
                    )
                }
            }
        }
    }
}

/** Sentinels are cheaper than a nullable index and keep `coerceIn` readable. */
private const val NO_CURSOR = -1

/**
 * J/K (and the arrow keys) move the list cursor, Enter opens it, Esc leaves the narrow reader.
 *
 * The cursor is an index into the rows the page is showing, so a merged retry page makes the
 * list shorter/longer under the same cursor instead of holding a stale id.
 */
private fun feedShortcutsV3(
    event: KeyEvent,
    items: List<FeedItemV2>,
    cursor: Int,
    onMoveCursor: (Int) -> Unit,
    onOpen: (FeedItemV2) -> Unit,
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
    target: ThreadV3FeedTarget?,
    threadDependencies: ThreadDependenciesV2,
    modifier: Modifier,
    onBack: (() -> Unit)?,
) {
    if (target == null) {
        Column(
            modifier = modifier
                .fillMaxHeight()
                .background(ThreadV3Theme.colors.surface)
                .testTag(V3FeedTestTags.Reader),
        ) {
            ReaderToolbar(title = "阅读", subtitle = null, onBack = null, onRefresh = null)
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                V3Empty(
                    title = "没有打开的主题",
                    message = "在信息流里选一条，内容会在这里打开。",
                )
            }
        }
        return
    }
    ThreadV3ReaderHost(
        topicId = target.topicId,
        sourceId = target.sourceId,
        sourceName = target.sourceName,
        accent = target.accent,
        capabilities = target.capabilities,
        channelName = target.channelName,
        dependencies = threadDependencies,
        modifier = modifier,
        onBack = onBack,
        testTag = V3FeedTestTags.Reader,
        backContentDescription = "返回信息流",
    )
}

/** 1dp hairline between panes; never a shadow (contract §1). */
@Composable
private fun FeedPaneDivider() {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(ThreadV3Theme.colors.hairline),
    )
}
