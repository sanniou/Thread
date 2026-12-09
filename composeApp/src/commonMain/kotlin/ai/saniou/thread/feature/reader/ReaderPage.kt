package ai.saniou.thread.feature.reader

import ai.saniou.thread.feature.shell.WorkbenchRefreshEffect
import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.rememberThreadTextInputFocusTracker
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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

internal const val READER_PAGE_TAG = "thread-reader-page"
internal const val READER_SOURCE_COLUMN_TAG = "thread-reader-sources"
internal const val READER_ARTICLE_LIST_TAG = "thread-reader-articles"

/**
 * Stateful Reader entry point. The page stays stateless; this holder owns the
 * store and its source/scheduler/page subscription lifetime.
 */
@Composable
fun ReaderScreen(
    dependencies: ReaderDependencies,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies) {
        ReaderStore(dependencies = dependencies, scope = scope)
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    WorkbenchRefreshEffect(store) { store.dispatch(ReaderEvent.RefreshAll) }
    val state by store.state.collectAsState()

    ReaderPage(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier,
        onBack = onBack,
    )
}

/**
 * T2 / Reader. Subscriptions plus the database-filtered article page window.
 *
 * Layout: a 260–320dp source column and an article list above 600dp of pane
 * width; below that the sources become a chip row and the filter becomes a
 * segmented control. The page owns its 56dp back header because the shell hides
 * its reading header for this route.
 */
@Composable
fun ReaderPage(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val pageFocus = remember { FocusRequester() }
    val textInputFocus = rememberThreadTextInputFocusTracker()
    LaunchedEffect(Unit) { runCatching { pageFocus.requestFocus() } }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .focusRequester(pageFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (textInputFocus.isFocused) return@onPreviewKeyEvent false
                val command = event.isCtrlPressed || event.isMetaPressed
                when (event.key) {
                    Key.J, Key.DirectionDown -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(ReaderEvent.FocusNext)
                        true
                    }

                    Key.K, Key.DirectionUp -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(ReaderEvent.FocusPrevious)
                        true
                    }

                    Key.MoveHome -> {
                        onEvent(ReaderEvent.FocusFirst)
                        true
                    }

                    Key.MoveEnd -> {
                        onEvent(ReaderEvent.FocusLast)
                        true
                    }

                    Key.Enter, Key.NumPadEnter, Key.O -> {
                        if (command) return@onPreviewKeyEvent false
                        onEvent(ReaderEvent.OpenFocused)
                        true
                    }

                    else -> false
                }
            }
            .testTag(READER_PAGE_TAG),
    ) {
        Column(Modifier.fillMaxSize()) {
            ReaderHeader(state = state, onEvent = onEvent, onBack = onBack)
            state.bannerMessage?.let { message ->
                ReaderBanner(
                    message = message,
                    isError = state.bannerIsError,
                    onDismiss = { onEvent(ReaderEvent.DismissBanner) },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.noSources -> ReaderNoSources(onEvent)
                    state.sourcesError != null &&
                        !state.sourcesLoaded &&
                        state.articles.isEmpty() -> ThreadErrorState(
                        title = "加载订阅失败",
                        message = state.sourcesError,
                        onRetry = { onEvent(ReaderEvent.Retry) },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )

                    else -> ReaderBody(state = state, onEvent = onEvent)
                }
            }
        }

        state.sourceDialog?.let { dialog ->
            ReaderSourceSheet(dialog = dialog, onEvent = onEvent)
        }
        state.pendingDeleteSource?.let { source ->
            ReaderDeleteSheet(
                source = source,
                deleting = state.deleting,
                onEvent = onEvent,
            )
        }
        state.transfer?.let { transfer ->
            ReaderTransferSheet(
                transfer = transfer,
                busy = state.transferBusy,
                message = state.transferMessage,
                error = state.transferError,
                onEvent = onEvent,
            )
        }
        if (state.schedulerSheetVisible) {
            ReaderSchedulerSheet(state = state, onEvent = onEvent)
        }
    }
}

@Composable
internal fun ReaderSourceColumn(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    var menuSourceId by remember { mutableStateOf<String?>(null) }

    Column(modifier.background(colors.surface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = spacing.s5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = "订阅源",
                style = typography.sectionTitle,
                color = colors.ink,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = state.sources.size.toString(),
                style = typography.meta,
                color = colors.inkMuted,
            )
            ThreadIconButton(
                contentDescription = "添加订阅源",
                onClick = { onEvent(ReaderEvent.ShowAddSource) },
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
            }
        }
        ThreadDivider()
        LazyColumn(Modifier.weight(1f)) {
            item(key = "all-sources") {
                ThreadListRow(
                    title = "全部文章",
                    meta = "${state.allArticleCount} 篇文章",
                    onClick = { onEvent(ReaderEvent.SelectSource(null)) },
                    selected = state.selectedSourceId == null,
                    avatarName = "订阅",
                    avatarSource = state.sources.firstOrNull()?.accent,
                    unread = state.allUnreadCount > 0,
                    badges = if (state.allUnreadCount > 0) {
                        {
                            ThreadBadge(
                                text = "${state.allUnreadCount} 未读",
                                tone = ThreadBadgeTone.Accent,
                            )
                        }
                    } else {
                        null
                    },
                    minHeight = 56.dp,
                    contentDescription = "全部文章",
                )
            }
            items(state.sources, key = { it.id }) { source ->
                ThreadPopoverMenu(
                    expanded = menuSourceId == source.id,
                    onDismissRequest = { menuSourceId = null },
                    items = sourceMenuItems(source, state, onEvent) {
                        menuSourceId = null
                    },
                    anchor = {
                        ReaderSourceRow(
                            source = source,
                            selected = state.selectedSourceId == source.id,
                            refreshing = source.id in state.refreshingSourceIds,
                            onClick = { onEvent(ReaderEvent.SelectSource(source.id)) },
                            onMenu = { menuSourceId = source.id },
                        )
                    },
                )
            }
            item(key = "source-footer") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.s3, vertical = spacing.s3),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    ThreadButton(
                        onClick = { onEvent(ReaderEvent.ShowImport) },
                        text = "导入",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                    ThreadButton(
                        onClick = { onEvent(ReaderEvent.ShowExport) },
                        text = "导出",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderSourceRow(
    source: ReaderSource,
    selected: Boolean,
    refreshing: Boolean,
    onClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    ThreadListRow(
        title = source.name,
        meta = listOf(source.type.label, "${source.articleCount} 篇", source.lastUpdateLabel)
            .filter { it.isNotBlank() }
            .joinToString(" · "),
        onClick = onClick,
        selected = selected,
        avatarName = source.name,
        avatarSource = source.accent,
        unread = source.unreadCount > 0,
        badges = {
            ThreadBadge(text = source.type.label, tone = ThreadBadgeTone.Neutral)
        },
        trailing = {
            if (refreshing) {
                ThreadSpinner(size = 14.dp, color = colors.accent)
            }
            ThreadIconButton(
                contentDescription = "订阅源操作",
                onClick = onMenu,
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("⋯", style = typography.label, color = colors.inkSecondary)
            }
        },
        minHeight = 56.dp,
        contentDescription = "订阅源：${source.name}，${source.urlHost}",
    )
}

internal fun sourceMenuItems(
    source: ReaderSource,
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
    close: () -> Unit,
): List<ThreadPopoverEntry> = listOf(
    ThreadPopoverEntry.Item(
        label = if (source.id in state.refreshingSourceIds) "刷新中…" else "刷新",
        onClick = {
            close()
            onEvent(ReaderEvent.RefreshSource(source.id))
        },
        enabled = source.id !in state.refreshingSourceIds,
    ),
    ThreadPopoverEntry.Item(
        label = "自动刷新设置",
        onClick = {
            close()
            onEvent(ReaderEvent.ShowScheduler)
        },
    ),
    ThreadPopoverEntry.Item(
        label = "编辑",
        onClick = {
            close()
            onEvent(ReaderEvent.ShowEditSource(source.id))
        },
    ),
    ThreadPopoverEntry.Divider,
    ThreadPopoverEntry.Item(
        label = "删除",
        onClick = {
            close()
            onEvent(ReaderEvent.RequestDeleteSource(source.id))
        },
        destructive = true,
    ),
)

@Composable
internal fun ReaderPhoneSourceRow(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = ThreadTheme.spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s3),
    ) {
        ThreadChip(
            label = "全部",
            selected = state.selectedSourceId == null,
            onClick = { onEvent(ReaderEvent.SelectSource(null)) },
            count = state.allArticleCount,
        )
        state.sources.forEach { source ->
            ThreadChip(
                label = source.name,
                selected = state.selectedSourceId == source.id,
                onClick = { onEvent(ReaderEvent.SelectSource(source.id)) },
                count = source.articleCount,
            )
        }
    }
}

@Composable
internal fun ReaderPhoneFilterRow(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    var menuOpen by remember { mutableStateOf(false) }
    val selected = state.selectedSource

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadSegmentedTabs(
            options = ReaderFilter.entries,
            selected = state.filter,
            onSelect = { onEvent(ReaderEvent.SelectFilter(it)) },
            label = { it.label },
            modifier = Modifier.weight(1f),
        )
        if (selected != null) {
            ThreadPopoverMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                items = sourceMenuItems(selected, state, onEvent) { menuOpen = false },
                anchor = {
                    ThreadIconButton(
                        contentDescription = "订阅源操作",
                        onClick = { menuOpen = true },
                        size = ThreadIconButtonSize.Compact,
                        loading = selected.id in state.refreshingSourceIds,
                    ) {
                        Text("⋯", style = ThreadTheme.typography.label)
                    }
                },
            )
        }
    }
}
