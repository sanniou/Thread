package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.patterns.ThreadBreadcrumb
import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadPaneHeader
import ai.saniou.coreui.components.patterns.ThreadFilmstripPane
import ai.saniou.coreui.components.patterns.ThreadFilmstrip
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.patterns.ThreadSplitPane
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadChipRow
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerTone
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSearchField
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The pane bodies the shell places: the list/reading split (or the phone filmstrip),
 * the reading header, the honest reading-empty state and the in-pane search overlay.
 * [PaneRow] only decides geometry; the content still arrives through the slots.
 */

@Composable
internal fun PaneRow(
    availableWidth: Dp,
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    onRefresh: () -> Unit,
    onCompose: () -> Unit,
    onSearchSubmit: (String) -> Unit,
    onAccount: (WorkbenchAccountCommand) -> Unit,
    listHeaderActions: (@Composable RowScope.() -> Unit)?,
    readingActions: (@Composable RowScope.() -> Unit)?,
    showListHeader: Boolean,
    showReadingHeader: Boolean,
    diagnostics: ShellDiagnosticsMenu?,
    list: @Composable () -> Unit,
    reading: @Composable () -> Unit,
) {
    val window = ThreadTheme.window
    val panes = window.panes
    if (window.isPhone) {
        // Projection is a filmstrip (spec §4.4): opening a detail slides the pane in
        // over the list instead of swapping the whole viewport with no motion.
        val pane = when {
            state.canGoBack -> ThreadFilmstripPane.Detail
            else -> ThreadFilmstripPane.List
        }
        if (state.search != null) {
            SearchOverlay(
                state = state.search,
                chrome = chrome,
                strings = strings,
                onAction = onAction,
                onSearchSubmit = onSearchSubmit,
            )
        } else {
            ThreadFilmstrip(
                pane = pane,
                modifier = Modifier.fillMaxSize(),
            ) { target ->
                when (target) {
                    ThreadFilmstripPane.Detail -> ReadingPane(
                        state = state,
                        chrome = chrome,
                        strings = strings,
                        onAction = onAction,
                        readingActions = readingActions,
                        showHeader = showReadingHeader,
                        reading = reading,
                    )

                    ThreadFilmstripPane.List -> ListPane(
                        state = state,
                        chrome = chrome,
                        strings = strings,
                        onAction = onAction,
                        onRefresh = onRefresh,
                        onAccount = onAccount,
                        listHeaderActions = listHeaderActions,
                        showHeader = showListHeader,
                        diagnostics = diagnostics,
                        list = list,
                    )
                }
            }
        }
        return
    }

    val showSourceColumn = window.showsSourceColumn && state.panes.sourceColumnVisible
    val sourceColumnBounds = workbenchSourceColumnBounds(
        availableWidth = availableWidth,
        min = panes.sourceColumnMin,
        max = panes.sourceColumnMax,
        minSplitWidth = panes.listMin + panes.readingMin + panes.splitterHit,
        handleWidth = panes.splitterHit,
    )
    val sourceColumnWidth = state.panes.sourceColumnWidthFor(window.widthClass)
        .coerceIn(sourceColumnBounds)
    // The handle is part of the row, so the nested split gets what is left after
    // the column *and* the handle; otherwise dragging the column would push the
    // reading pane past the row width.
    val splitWidth = if (showSourceColumn) {
        (availableWidth - sourceColumnWidth - panes.splitterHit).coerceAtLeast(1.dp)
    } else {
        availableWidth.coerceAtLeast(1.dp)
    }
    Row(modifier = Modifier.fillMaxSize()) {
        if (showSourceColumn) {
            WorkbenchSourceColumn(
                width = sourceColumnWidth,
                state = state,
                chrome = chrome,
                strings = strings,
                onAction = onAction,
            )
            SourceColumnResizeHandle(
                width = sourceColumnWidth,
                bounds = sourceColumnBounds,
                testTag = "workbench-source-column-handle",
                contentDescription = strings.resizeSourceColumn,
                onWidthChange = { width ->
                    onAction(
                        WorkbenchAction.SetSourceColumnWidth(
                            widthClass = window.widthClass,
                            width = width,
                        ),
                    )
                },
                onReset = {
                    onAction(WorkbenchAction.ResetSourceColumnWidth(window.widthClass))
                },
            )
        }
        val listSlot: @Composable () -> Unit = {
            if (state.search != null) {
                SearchOverlay(
                    state = state.search,
                    chrome = chrome,
                    strings = strings,
                    onAction = onAction,
                    onSearchSubmit = onSearchSubmit,
                )
            } else {
                ListPane(
                    state = state,
                    chrome = chrome,
                    strings = strings,
                    onAction = onAction,
                    onRefresh = onRefresh,
                    onAccount = onAccount,
                    listHeaderActions = listHeaderActions,
                    showHeader = showListHeader,
                    diagnostics = diagnostics,
                    list = list,
                )
            }
        }
        if (state.panes.readingVisible) {
            ThreadSplitPane(
                // Both slots are wrapped in the pane-focus frame: it owns the `` ` ``
                // indicator and keeps Tab inside the pane the shell named.
                first = {
                    WorkbenchPaneFocusFrame(
                        pane = WorkbenchPaneFocus.List,
                        focused = state.focusedPane == WorkbenchPaneFocus.List,
                        requestToken = state.paneFocusRequest,
                        // A click or a page's own request also renames the owner, so the
                        // indicator never claims the keyboard is in the other pane.
                        onFocusEntered = {
                            if (state.focusedPane != WorkbenchPaneFocus.List) {
                                onAction(WorkbenchAction.ObservePaneFocus(WorkbenchPaneFocus.List))
                            }
                        },
                    ) { listSlot() }
                },
                second = {
                    WorkbenchPaneFocusFrame(
                        pane = WorkbenchPaneFocus.Reading,
                        focused = state.focusedPane == WorkbenchPaneFocus.Reading,
                        requestToken = state.paneFocusRequest,
                        onFocusEntered = {
                            if (state.focusedPane != WorkbenchPaneFocus.Reading) {
                                onAction(WorkbenchAction.ObservePaneFocus(WorkbenchPaneFocus.Reading))
                            }
                        },
                    ) {
                        ReadingPane(
                            state = state,
                            chrome = chrome,
                            strings = strings,
                            onAction = onAction,
                            readingActions = readingActions,
                            showHeader = showReadingHeader,
                            reading = reading,
                        )
                    }
                },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                initialRatio = state.panes.listRatioFor(window.widthClass, splitWidth),
                minFirst = panes.listMin,
                minSecond = panes.readingMin,
                splitterTestTag = "workbench-splitter",
                resizeContentDescription = strings.paneList + " / " + strings.paneReading,
                onRatioChange = { ratio ->
                    onAction(
                        WorkbenchAction.SetListWidth(
                            widthClass = window.widthClass,
                            width = (splitWidth.value * ratio).dp,
                        ),
                    )
                },
            )
        } else {
            // `Alt+1`: list-only on desktop geometry. The reading slot is not
            // composed, so no page underneath keeps polling for a pane nobody sees.
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) { listSlot() }
        }
    }
}

@Composable
internal fun ReadingPane(
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    readingActions: (@Composable RowScope.() -> Unit)?,
    showHeader: Boolean,
    reading: @Composable () -> Unit,
) {
    val colors = ThreadTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.readingSurface)
            .testTag("workbench-reading-pane"),
    ) {
        if (!showHeader) {
            // The page owns its chrome (thread reading header, settings sections).
        } else if (ThreadTheme.window.isPhone) {
            ThreadPaneHeader(
                title = chrome.breadcrumb.lastOrNull()?.label ?: strings.readingEmptyTitle,
                showDivider = true,
                onBack = if (state.canGoBack) {
                    { onAction(WorkbenchAction.Back) }
                } else {
                    null
                },
                backContentDescription = strings.back,
                actions = readingActions,
            )
        } else {
            ReadingBreadcrumbHeader(
                chrome = chrome,
                strings = strings,
                onAction = onAction,
                readingActions = readingActions,
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.canGoBack) {
                reading()
            } else {
                ReadingEmpty(strings = strings)
            }
        }
    }
}

@Composable
private fun ReadingBreadcrumbHeader(
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    readingActions: (@Composable RowScope.() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadTheme.window.panes.headerHeight)
                .padding(horizontal = spacing.s5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            if (chrome.breadcrumb.isNotEmpty()) {
                ThreadBreadcrumb(
                    segments = chrome.breadcrumb,
                    onNavigate = { index -> onAction(WorkbenchAction.NavigateBreadcrumb(index)) },
                    modifier = Modifier.weight(1f),
                )
            } else {
                Text(
                    text = strings.readingEmptyTitle,
                    style = typography.sectionTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (readingActions != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s1),
                    content = readingActions,
                )
            }
        }
        ThreadDivider(tone = ThreadDividerTone.Hairline)
    }
}

@Composable
private fun ReadingEmpty(strings: WorkbenchStrings) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        ThreadEmptyState(
            reason = ThreadEmptyReason.NoContent,
            title = strings.readingEmptyTitle,
            body = strings.readingEmptyBody,
        )
    }
}

@Composable
internal fun SearchOverlay(
    state: WorkbenchSearchState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    onSearchSubmit: (String) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag("workbench-search-overlay"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadTheme.window.panes.headerHeight)
                .padding(horizontal = spacing.s5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadIconButton(
                contentDescription = strings.close,
                onClick = { onAction(WorkbenchAction.CloseSearch) },
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = null,
                    tint = colors.inkSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            ThreadSearchField(
                value = state.query,
                onValueChange = { onAction(WorkbenchAction.UpdateSearchQuery(it)) },
                modifier = Modifier.weight(1f),
                placeholder = strings.searchPlaceholder,
                onSearch = { onSearchSubmit(state.query) },
                clearContentDescription = strings.close,
                focusRequester = focusRequester,
            )
        }
        ThreadDivider()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.s5, vertical = spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            ThreadChipRow {
                ThreadChip(
                    label = strings.searchScopeSource,
                    onClick = { onAction(WorkbenchAction.SetSearchAllSources(false)) },
                    selected = !state.allSources,
                )
                ThreadChip(
                    label = strings.searchScopeAll,
                    onClick = { onAction(WorkbenchAction.SetSearchAllSources(true)) },
                    selected = state.allSources,
                )
            }
            Text(
                text = strings.searchSubmit(chrome.sourceName),
                style = typography.meta,
                color = colors.inkMuted,
            )
            if (chrome.searchRecents.isNotEmpty()) {
                ThreadSectionHeader(title = strings.searchRecent)
                chrome.searchRecents.forEach { recent ->
                    ThreadListRow(
                        title = recent,
                        meta = strings.searchRecent,
                        onClick = { onSearchSubmit(recent) },
                        minHeight = 56.dp,
                    )
                }
            } else if (state.query.isEmpty()) {
                Text(
                    text = strings.searchEmpty,
                    style = typography.uiBody,
                    color = colors.inkMuted,
                )
            }
        }
    }
}
