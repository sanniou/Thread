package ai.saniou.thread.v2.shell

import ai.saniou.coreui.v2.patterns.ThreadBreadcrumb
import ai.saniou.coreui.v2.patterns.ThreadBreadcrumbSegmentV2
import ai.saniou.coreui.v2.patterns.ThreadCommandItemV2
import ai.saniou.coreui.v2.patterns.ThreadCommandPaletteSurface
import ai.saniou.coreui.v2.patterns.ThreadCommandSectionV2
import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPaneHeader
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.LocalThreadBackActionV2
import ai.saniou.coreui.v2.patterns.ThreadFilmstripPaneV2
import ai.saniou.coreui.v2.patterns.ThreadFilmstripV2
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadSplitPane
import ai.saniou.coreui.v2.patterns.threadPointerActionsV2
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadChipRow
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerTone
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.LocalThreadTextInputFocusTrackerV2
import ai.saniou.coreui.v2.primitives.ThreadSearchField
import ai.saniou.coreui.v2.primitives.ThreadTextInputFocusTrackerV2
import ai.saniou.coreui.v2.primitives.ThreadSearchGlyphV2
import ai.saniou.coreui.v2.primitives.ThreadToastHost
import ai.saniou.coreui.v2.primitives.ThreadToastHostState
import ai.saniou.coreui.v2.primitives.threadFocusRingV2
import ai.saniou.coreui.v2.primitives.threadKeyboardFocusV2
import ai.saniou.coreui.v2.theme.LocalReadingMeasureV2
import ai.saniou.coreui.v2.theme.LocalThreadWindowGeometry
import ai.saniou.coreui.v2.theme.ReadingMeasureV2
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadNavLayoutV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.coreui.v2.theme.ThreadWidthClassV2
import ai.saniou.coreui.v2.theme.ThreadWindowGeometryV2
import ai.saniou.coreui.v2.theme.classifyThreadWindowV2
import ai.saniou.coreui.v2.theme.threadDefaultThemeModeV2
import ai.saniou.thread.v2.store.StoreEntryV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The Thread 2.0 workbench shell (spec §3–§4).
 *
 * Responsibilities:
 * 1. classify the window **before** theme installation and provide
 *    [LocalThreadWindowGeometry] once (fixes the old two-stage spacing bug);
 * 2. choose the navigation geometry: rail 236/68 on tablet+ or bottom bar on phone;
 * 3. own the 2/3/4-pane layout and the resizable list pane;
 * 4. render all shell chrome (source switcher, status pill, account menu, list and
 *    reading headers) plus search and command-palette overlays.
 *
 * The shell owns no content and no business data: [list] and [reading] are slots,
 * [chrome] is mapped by the caller, and every interaction is a [WorkbenchAction]
 * reduced by [reduceWorkbenchNav] (effects such as refresh/sign-out are callbacks).
 */
/**
 * Host-installed shell diagnostics switches.
 *
 * Only present when the host actually has a diagnostics store: the ⋯ menu then
 * shows one 帧诊断 item, and toggling it mounts or unmounts the real frame monitor.
 * A null value removes the item entirely rather than rendering a dead control.
 */
@Immutable
data class ShellDiagnosticsMenuV2(
    val enabled: Boolean,
    val onToggle: () -> Unit,
)

@Composable
fun WorkbenchShell(
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    onAction: (WorkbenchAction) -> Unit,
    list: @Composable () -> Unit,
    reading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    strings: WorkbenchStrings = WorkbenchStrings.Default,
    themeMode: ThreadThemeModeV2 = threadDefaultThemeModeV2(),
    density: ThreadDensityV2 = ThreadDensityV2.Comfortable,
    typeScale: Float = 1f,
    reducedMotion: Boolean = false,
    readingMeasure: ReadingMeasureV2 = ReadingMeasureV2.Default,
    onRefresh: () -> Unit = {},
    onCompose: () -> Unit = {},
    onSearchSubmit: (String) -> Unit = {},
    onAccount: (WorkbenchAccountCommand) -> Unit = {},
    listHeaderActions: (@Composable RowScope.() -> Unit)? = null,
    readingActions: (@Composable RowScope.() -> Unit)? = null,
    /** Shell-level toast queue (entry errors, page notices); null renders no host. */
    toastHost: ThreadToastHostState? = null,
    showListHeader: Boolean = true,
    showReadingHeader: Boolean = true,
    diagnostics: ShellDiagnosticsMenuV2? = null,
    /** Settings -> 导航: auto (width rule), rail or bottom bar. Never changes pane count. */
    navLayout: ThreadNavLayoutV2 = ThreadNavLayoutV2.Auto,
    /** Settings -> 导航 order, as persisted destination ids; empty = authored order. */
    navOrder: List<String> = emptyList(),
    /** Settings -> 快捷键: `action#slot -> chord spec`; empty = the table's defaults. */
    shortcutOverrides: Map<String, String> = emptyMap(),
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val geometry = classifyThreadWindowV2(maxWidth, maxHeight, navLayout)
        CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
            ThreadThemeV2(
                mode = themeMode,
                density = density,
                typeScale = typeScale,
                reducedMotion = reducedMotion,
            ) {
                CompositionLocalProvider(LocalReadingMeasureV2 provides readingMeasure) {
                    WorkbenchShellFrame(
                        state = state,
                        chrome = chrome,
                        strings = strings,
                        onAction = onAction,
                        onRefresh = onRefresh,
                        onCompose = onCompose,
                        onSearchSubmit = onSearchSubmit,
                        onAccount = onAccount,
                        listHeaderActions = listHeaderActions,
                        readingActions = readingActions,
                        toastHost = toastHost,
                        showListHeader = showListHeader,
                        showReadingHeader = showReadingHeader,
                        diagnostics = diagnostics,
                        navOrder = navOrder,
                        shortcutOverrides = shortcutOverrides,
                        list = list,
                        reading = reading,
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkbenchShellFrame(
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
    toastHost: ThreadToastHostState?,
    showListHeader: Boolean,
    showReadingHeader: Boolean,
    diagnostics: ShellDiagnosticsMenuV2?,
    navOrder: List<String>,
    shortcutOverrides: Map<String, String>,
    list: @Composable () -> Unit,
    reading: @Composable () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val window = ThreadThemeV2.window
    val rootFocus = remember { FocusRequester() }
    val textInputFocus = remember { ThreadTextInputFocusTrackerV2() }
    // F5 / Ctrl+R target whatever page is mounted (see [WorkbenchRefreshV2]).
    val refreshBus = remember { WorkbenchRefreshV2() }

    LaunchedEffect(Unit) {
        rootFocus.requestFocus()
    }

    CompositionLocalProvider(
        LocalThreadTextInputFocusTrackerV2 provides textInputFocus,
        LocalWorkbenchRefreshV2 provides refreshBus,
        LocalThreadBackActionV2 provides { onAction(WorkbenchAction.Back) },
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag("workbench-shell")
            // Mouse button 4 is Back everywhere, including empty chrome with no row
            // under the pointer. Rows share the same primitive and the same action.
            .threadPointerActionsV2(onBackButton = { onAction(WorkbenchAction.Back) })
            .focusRequester(rootFocus)
            .focusable()
            // Bubble, not preview: a focused page/sheet descendant handles Esc (or
            // any key) first, and only an unconsumed event reaches the shell. The
            // previous preview handler swallowed Esc before an open inbox sheet,
            // and `/` before a focused text field could ever receive the character.
            // A modifier-less chord additionally stands down while a text field has
            // focus, so `/` is typed instead of opening search.
            .onKeyEvent { event ->
                handleWorkbenchKey(
                    event = event,
                    state = state,
                    onAction = onAction,
                    onRefresh = {
                        // Both targets: the bus reloads the mounted page, and the
                        // host callback refreshes what only the host owns (Home's
                        // holder has no reducer event of its own).
                        refreshBus.request()
                        onRefresh()
                    },
                    textInputFocus = textInputFocus,
                    navOrder = navOrder,
                    shortcutOverrides = shortcutOverrides,
                )
            },
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            if (window.showsRail) {
                WorkbenchRail(
                    width = if (window.showsRailLabels && state.panes.railExpanded) {
                        window.panes.railExpanded
                    } else {
                        window.panes.railCollapsed
                    },
                    expanded = window.showsRailLabels && state.panes.railExpanded,
                    state = state,
                    chrome = chrome,
                    strings = strings,
                    onAction = onAction,
                    onRefresh = onRefresh,
                    onAccount = onAccount,
                    navOrder = navOrder,
                )
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    PaneRow(
                        availableWidth = maxWidth,
                        state = state,
                        chrome = chrome,
                        strings = strings,
                        onAction = onAction,
                        onRefresh = onRefresh,
                        onCompose = onCompose,
                        onSearchSubmit = onSearchSubmit,
                        onAccount = onAccount,
                        listHeaderActions = listHeaderActions,
                        readingActions = readingActions,
                        showListHeader = showListHeader,
                        showReadingHeader = showReadingHeader,
                        diagnostics = diagnostics,
                        list = list,
                        reading = reading,
                    )
                }
                if (window.showsBottomBar) {
                    PhoneBottomBar(
                        state = state,
                        chrome = chrome,
                        strings = strings,
                        onAction = onAction,
                        navOrder = navOrder,
                    )
                }
            }
        }
        if (state.palette != null) {
            CommandPaletteOverlay(
                state = state,
                chrome = chrome,
                strings = strings,
                onAction = onAction,
                onRefresh = onRefresh,
                onCompose = onCompose,
                navOrder = navOrder,
            )
        }
        // `?` opens the sheet rendered from [WorkbenchShortcutsV2.entries] — the same
        // table [handleWorkbenchKey] dispatches, so it cannot advertise a dead chord.
        if (state.shortcutHelpOpen) {
            ai.saniou.thread.v2.settings.SettingsShortcutsSheetV2(
                onDismiss = { onAction(WorkbenchAction.CloseShortcutHelp) },
                overrides = shortcutOverrides,
            )
        }
        // Inside the shell theme: the toast host reads the same window spacing and
        // colors as the shell, and never covers the composer's send control.
        toastHost?.let { ThreadToastHost(state = it) }
    }
    }
}

@Composable
private fun PaneRow(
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
    diagnostics: ShellDiagnosticsMenuV2?,
    list: @Composable () -> Unit,
    reading: @Composable () -> Unit,
) {
    val window = ThreadThemeV2.window
    val panes = window.panes
    if (window.isPhone) {
        // Projection is a filmstrip (spec §4.4): opening a detail slides the pane in
        // over the list instead of swapping the whole viewport with no motion.
        val pane = when {
            state.canGoBack -> ThreadFilmstripPaneV2.Detail
            else -> ThreadFilmstripPaneV2.List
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
            ThreadFilmstripV2(
                pane = pane,
                modifier = Modifier.fillMaxSize(),
            ) { target ->
                when (target) {
                    ThreadFilmstripPaneV2.Detail -> ReadingPane(
                        state = state,
                        chrome = chrome,
                        strings = strings,
                        onAction = onAction,
                        readingActions = readingActions,
                        showHeader = showReadingHeader,
                        reading = reading,
                    )

                    ThreadFilmstripPaneV2.List -> ListPane(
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
                first = listSlot,
                second = {
                    ReadingPane(
                        state = state,
                        chrome = chrome,
                        strings = strings,
                        onAction = onAction,
                        readingActions = readingActions,
                        showHeader = showReadingHeader,
                        reading = reading,
                    )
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

/* ------------------------------------------------------------------------- */
/* Rail, bottom bar, source column                                            */
/* ------------------------------------------------------------------------- */

@Composable
private fun WorkbenchRail(
    width: Dp,
    expanded: Boolean,
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    onRefresh: () -> Unit,
    onAccount: (WorkbenchAccountCommand) -> Unit,
    navOrder: List<String>,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(colors.canvas)
            .testTag("workbench-rail")
            .drawBehind {
                drawRect(
                    color = colors.lineStrong,
                    topLeft = Offset(size.width - 1.dp.toPx(), 0f),
                    size = Size(1.dp.toPx(), size.height),
                )
            }
            .padding(vertical = spacing.s3),
    ) {
        SourceSwitcherChip(
            chrome = chrome,
            strings = strings,
            expanded = expanded,
            onAction = onAction,
            modifier = Modifier.padding(horizontal = if (expanded) spacing.s3 else spacing.s3),
        )
        Spacer(Modifier.height(spacing.s3))
        WorkbenchDestination.railDestinations(chrome.chatSupported, navOrder).forEach { destination ->
            RailItem(
                destination = destination,
                label = strings.label(destination),
                selected = state.destination == destination,
                expanded = expanded,
                unread = chrome.unreadCounts[destination] ?: 0,
                onClick = { onAction(WorkbenchAction.SelectDestination(destination)) },
            )
        }
        Spacer(Modifier.weight(1f))
        if (expanded) {
            ThreadDivider(inset = ai.saniou.coreui.v2.primitives.ThreadDividerInset.Start16)
        }
        StatusPill(
            status = chrome.status,
            strings = strings,
            expanded = expanded,
            onRefresh = onRefresh,
            onAction = onAction,
        )
        SettingsRailItem(
            collapsed = !expanded,
            strings = strings,
            onClick = { onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings)) },
        )
        AccountMenu(
            account = chrome.account,
            strings = strings,
            expanded = expanded,
            onAccount = onAccount,
            onSettings = { onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings)) },
        )
    }
}

@Composable
private fun RailItem(
    destination: WorkbenchDestination,
    label: String,
    selected: Boolean,
    expanded: Boolean,
    unread: Int,
    onClick: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val radii = ThreadThemeV2.radii
    val spacing = ThreadThemeV2.spacing
    var focused by remember { mutableStateOf(false) }
    val keyboardFocus = threadKeyboardFocusV2(focused)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(horizontal = spacing.s3, vertical = 2.dp)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(interactionSource = interactionSource, enabled = true)
            .selectable(
                selected = selected,
                role = Role.Tab,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .threadFocusRingV2(
                visible = keyboardFocus,
                cornerRadius = radii.sm,
                color = colors.focusRing,
            )
            .background(
                color = when {
                    selected -> colors.accentSoft
                    hovered -> colors.surfaceSunken
                    else -> Color.Transparent
                },
                shape = RoundedCornerShape(radii.sm),
            )
            .drawBehind {
                if (selected) {
                    val barHeight = 20.dp.toPx()
                    drawRect(
                        color = colors.accent,
                        topLeft = Offset(0f, (size.height - barHeight) / 2f),
                        size = Size(2.dp.toPx(), barHeight),
                    )
                }
            }
            .testTag("rail-item-${destination.id}")
            .semantics { contentDescription = label }
            .padding(horizontal = if (expanded) spacing.s3 else 0.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (expanded) 10.dp else 0.dp),
    ) {
        Icon(
            imageVector = destination.icon,
            contentDescription = null,
            tint = if (selected) colors.onAccentSoft else colors.inkSecondary,
            modifier = Modifier.size(20.dp).then(if (expanded) Modifier else Modifier.weight(1f)),
        )
        if (expanded) {
            Text(
                text = label,
                style = typography.label,
                color = if (selected) colors.onAccentSoft else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (unread > 0) {
                ThreadBadge(text = unread.toString(), tone = ThreadBadgeTone.Accent)
            }
        } else if (unread > 0) {
            ThreadBadge(text = unread.toString(), tone = ThreadBadgeTone.Accent)
        }
    }
}

@Composable
private fun SettingsRailItem(
    collapsed: Boolean,
    strings: WorkbenchStrings,
    onClick: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val radii = ThreadThemeV2.radii
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(horizontal = spacing.s3, vertical = 2.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag("rail-settings")
            .semantics { contentDescription = strings.settings }
            .padding(horizontal = if (collapsed) 0.dp else spacing.s3, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = null,
            tint = colors.inkSecondary,
            modifier = Modifier.size(20.dp).then(if (collapsed) Modifier.weight(1f) else Modifier),
        )
        if (!collapsed) {
            Text(
                text = strings.settings,
                style = typography.label,
                color = colors.inkSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SourceSwitcherChip(
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    expanded: Boolean,
    onAction: (WorkbenchAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val items = buildList {
        chrome.sources.forEach { source ->
            add(
                ThreadPopoverEntryV2.Item(
                    label = source.name,
                    onClick = {
                        open = false
                        onAction(WorkbenchAction.SelectSource(source.id))
                    },
                ),
            )
        }
        if (chrome.sources.isNotEmpty()) add(ThreadPopoverEntryV2.Divider)
        add(
            ThreadPopoverEntryV2.Item(
                label = strings.addSource,
                icon = Icons.Outlined.Add,
                onClick = {
                    open = false
                    onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
                },
            ),
        )
    }
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = items,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = { open = true },
                )
                .testTag("workbench-source-switcher")
                .semantics { contentDescription = strings.sources + ": " + chrome.sourceName }
                .padding(horizontal = if (expanded) 8.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ThreadAvatar(
                name = chrome.sourceName,
                size = ThreadAvatarSizeV2.Md,
                source = chrome.sourceKind,
            )
            if (expanded) {
                Text(
                    text = chrome.sourceName,
                    style = typography.label,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "⌄",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }
    }
}

@Composable
private fun StatusPill(
    status: WorkbenchStatus,
    strings: WorkbenchStrings,
    expanded: Boolean,
    onRefresh: () -> Unit,
    onAction: (WorkbenchAction) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val label = statusLabel(status, strings)
    val dotColor = when (status.kind) {
        WorkbenchStatusKind.Ok -> colors.ok
        WorkbenchStatusKind.Stale -> colors.warn
        WorkbenchStatusKind.Offline -> colors.inkMuted
        WorkbenchStatusKind.Degraded -> colors.danger
        WorkbenchStatusKind.Syncing -> colors.accent
    }
    val items = listOf(
        ThreadPopoverEntryV2.Item(
            label = strings.refreshAll,
            icon = Icons.Outlined.Refresh,
            onClick = {
                open = false
                onRefresh()
            },
        ),
        ThreadPopoverEntryV2.Item(
            label = strings.statusNetwork,
            icon = Icons.Outlined.Settings,
            onClick = {
                open = false
                onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
            },
        ),
        ThreadPopoverEntryV2.Divider,
        ThreadPopoverEntryV2.Item(
            label = strings.statusDetails,
            icon = Icons.Outlined.ErrorOutline,
            onClick = {
                open = false
                onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
            },
        ),
    )
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = items,
        modifier = Modifier.padding(horizontal = spacing.s3),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = { open = true },
                )
                .testTag("workbench-status-pill")
                .semantics { contentDescription = strings.statusDetails + ": " + label }
                .padding(horizontal = if (expanded) spacing.s2 else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(dotColor, CircleShape),
            )
            if (expanded) {
                Text(
                    text = label,
                    style = typography.meta,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun AccountMenu(
    account: WorkbenchAccount?,
    strings: WorkbenchStrings,
    expanded: Boolean,
    onAccount: (WorkbenchAccountCommand) -> Unit,
    onSettings: () -> Unit,
) {
    if (account == null) return
    var open by remember { mutableStateOf(false) }
    val spacing = ThreadThemeV2.spacing
    val items = buildList {
        add(
            ThreadPopoverEntryV2.Item(
                label = account.name,
                enabled = false,
                onClick = {},
            ),
        )
        if (account.detail != null) {
            add(
                ThreadPopoverEntryV2.Item(
                    label = account.detail,
                    enabled = false,
                    onClick = {},
                ),
            )
        }
        add(ThreadPopoverEntryV2.Divider)
        add(
            ThreadPopoverEntryV2.Item(
                label = strings.accountSwitch,
                onClick = {
                    open = false
                    onAccount(WorkbenchAccountCommand.SwitchAccount)
                },
            ),
        )
        add(
            ThreadPopoverEntryV2.Item(
                label = strings.accountManage,
                onClick = {
                    open = false
                    onAccount(WorkbenchAccountCommand.ManageAccounts)
                },
            ),
        )
        add(
            ThreadPopoverEntryV2.Item(
                label = strings.settings,
                onClick = {
                    open = false
                    onSettings()
                },
            ),
        )
        add(ThreadPopoverEntryV2.Divider)
        add(
            ThreadPopoverEntryV2.Item(
                label = strings.accountSignOut,
                destructive = true,
                onClick = {
                    open = false
                    onAccount(WorkbenchAccountCommand.SignOut)
                },
            ),
        )
    }
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = items,
        modifier = Modifier.padding(horizontal = spacing.s3),
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = { open = true },
                )
                .testTag("workbench-account-menu")
                .semantics { contentDescription = strings.account + ": " + account.name }
                .padding(horizontal = if (expanded) spacing.s2 else 0.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            ThreadAvatar(name = account.name, size = ThreadAvatarSizeV2.Sm)
        }
    }
}

@Composable
private fun PhoneBottomBar(
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    navOrder: List<String>,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val stops = WorkbenchDestination.railDestinations(chrome.chatSupported, navOrder)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(colors.canvas)
            .testTag("workbench-bottom-bar")
            .drawBehind {
                drawRect(
                    color = colors.lineStrong,
                    topLeft = Offset.Zero,
                    size = Size(size.width, 1.dp.toPx()),
                )
            },
    ) {
        stops.forEach { destination ->
            val selected = state.destination == destination
            val unread = chrome.unreadCounts[destination] ?: 0
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onAction(WorkbenchAction.SelectDestination(destination)) },
                    )
                    .semantics { contentDescription = strings.label(destination) }
                    .testTag("bottom-item-${destination.id}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = null,
                        tint = if (selected) colors.accent else colors.inkMuted,
                        modifier = Modifier.size(22.dp),
                    )
                    if (unread > 0) {
                        ThreadBadge(
                            text = unread.toString(),
                            tone = ThreadBadgeTone.Accent,
                            modifier = Modifier.padding(start = 14.dp),
                        )
                    }
                }
                Spacer(Modifier.height(spacing.s1))
                Text(
                    text = strings.label(destination),
                    style = typography.micro,
                    color = if (selected) colors.accent else colors.inkMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* List pane, reading pane, headers                                           */
/* ------------------------------------------------------------------------- */

@Composable
private fun ListPane(
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    onRefresh: () -> Unit,
    onAccount: (WorkbenchAccountCommand) -> Unit,
    listHeaderActions: (@Composable RowScope.() -> Unit)?,
    showHeader: Boolean,
    diagnostics: ShellDiagnosticsMenuV2?,
    list: @Composable () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val window = ThreadThemeV2.window
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag("workbench-list-pane"),
    ) {
        if (showHeader) ThreadPaneHeader(
            title = chrome.listTitle,
            count = chrome.listCount,
            showDivider = true,
            leading = if (window.isPhone) {
                {
                    PhoneSourceChip(
                        chrome = chrome,
                        strings = strings,
                        onAction = onAction,
                    )
                }
            } else {
                null
            },
            search = {
                SearchAffordance(
                    strings = strings,
                    onClick = { onAction(WorkbenchAction.OpenSearch) },
                )
            },
            actions = {
                ThreadIconButton(
                    contentDescription = strings.refresh,
                    onClick = onRefresh,
                    loading = chrome.refreshing,
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = if (chrome.refreshing) colors.inkMuted else colors.inkSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                ListOverflowMenu(
                    strings = strings,
                    onAction = onAction,
                    diagnostics = diagnostics,
                    storeEntry = chrome.storeEntry,
                    storeSourceId = chrome.sourceId,
                )
                listHeaderActions?.invoke(this)
            },
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            list()
        }
    }
}

@Composable
private fun PhoneSourceChip(
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val items = buildList {
        chrome.sources.forEach { source ->
            add(
                ThreadPopoverEntryV2.Item(
                    label = source.name,
                    onClick = {
                        open = false
                        onAction(WorkbenchAction.SelectSource(source.id))
                    },
                ),
            )
        }
        if (chrome.sources.isNotEmpty()) add(ThreadPopoverEntryV2.Divider)
        add(
            ThreadPopoverEntryV2.Item(
                label = strings.addSource,
                icon = Icons.Outlined.Add,
                onClick = {
                    open = false
                    onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
                },
            ),
        )
    }
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = items,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = { open = true },
                )
                .testTag("workbench-phone-source")
                .semantics { contentDescription = strings.sources + ": " + chrome.sourceName },
            contentAlignment = Alignment.Center,
        ) {
            ThreadAvatar(
                name = chrome.sourceName,
                size = ThreadAvatarSizeV2.Sm,
                source = chrome.sourceKind,
            )
        }
    }
}

@Composable
private fun SearchAffordance(
    strings: WorkbenchStrings,
    onClick: () -> Unit,
) {
    val window = ThreadThemeV2.window
    if (window.isPhone) {
        ThreadIconButton(
            contentDescription = strings.search,
            onClick = onClick,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            ThreadSearchGlyphV2()
        }
    } else {
        ThreadChip(
            label = strings.search,
            onClick = onClick,
            leadingIcon = { ThreadSearchGlyphV2() },
        )
    }
}

@Composable
private fun ListOverflowMenu(
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    diagnostics: ShellDiagnosticsMenuV2? = null,
    /**
     * 商城入口的三态。`Hidden` 不渲染菜单项 —— 一个点开才报"没有商城"的菜单项，
     * 正是 brief 禁止的控件。
     */
    storeEntry: StoreEntryV2 = StoreEntryV2.Hidden,
    /** 商城路由要带上当前来源，否则恢复后的入口会落在另一个站点上。 */
    storeSourceId: String = "",
) {
    var open by remember { mutableStateOf(false) }
    val colors = ThreadThemeV2.colors
    ThreadPopoverMenu(
        expanded = open,
        onDismissRequest = { open = false },
        items = buildList {
            add(
                ThreadPopoverEntryV2.Item(
                    label = strings.toggleRail,
                    onClick = {
                        open = false
                        onAction(WorkbenchAction.ToggleRail)
                    },
                ),
            )
            add(
                ThreadPopoverEntryV2.Item(
                    label = strings.toggleSourceColumn,
                    onClick = {
                        open = false
                        onAction(WorkbenchAction.ToggleSourceColumn)
                    },
                ),
            )
            // 商城是第三方站点，不属于任何目的地；⋯菜单是它的指针入口，
            // 命令面板是键盘入口，两者由同一个三态决定。
            storeCommand(storeEntry)?.let { command ->
                add(
                    ThreadPopoverEntryV2.Item(
                        label = command.label,
                        icon = Icons.Outlined.Storefront,
                        onClick = {
                            open = false
                            onAction(
                                WorkbenchAction.OpenRoute(
                                    route = WorkbenchRoutes.store(storeSourceId),
                                    destination = WorkbenchDestination.Feed,
                                ),
                            )
                        },
                    ),
                )
            }
            add(ThreadPopoverEntryV2.Divider)
            add(
                ThreadPopoverEntryV2.Item(
                    label = strings.settings,
                    icon = Icons.Outlined.Settings,
                    onClick = {
                        open = false
                        onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
                    },
                ),
            )
            // 帧诊断 only appears when the host installed a diagnostics store: a
            // menu item that toggles nothing is worse than no item at all.
            diagnostics?.let { menu ->
                add(ThreadPopoverEntryV2.Divider)
                add(
                    ThreadPopoverEntryV2.Item(
                        label = if (menu.enabled) "关闭帧诊断" else "开启帧诊断",
                        icon = Icons.Outlined.Speed,
                        onClick = {
                            open = false
                            menu.onToggle()
                        },
                    ),
                )
            }
        },
    ) {
        ThreadIconButton(
            contentDescription = strings.more,
            onClick = { open = true },
            size = ThreadIconButtonSizeV2.Compact,
            modifier = Modifier.testTag("workbench-overflow-menu"),
        ) {
            Icon(
                imageVector = Icons.Outlined.MoreHoriz,
                contentDescription = null,
                tint = colors.inkSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ReadingPane(
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    readingActions: (@Composable RowScope.() -> Unit)?,
    showHeader: Boolean,
    reading: @Composable () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.readingSurface)
            .testTag("workbench-reading-pane"),
    ) {
        if (!showHeader) {
            // The page owns its chrome (thread reading header, settings sections).
        } else if (ThreadThemeV2.window.isPhone) {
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
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadThemeV2.window.panes.headerHeight)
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
            reason = ThreadEmptyReasonV2.NoContent,
            title = strings.readingEmptyTitle,
            body = strings.readingEmptyBody,
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Search overlay + command palette                                          */
/* ------------------------------------------------------------------------- */

@Composable
private fun SearchOverlay(
    state: WorkbenchSearchState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    onSearchSubmit: (String) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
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
                .heightIn(min = ThreadThemeV2.window.panes.headerHeight)
                .padding(horizontal = spacing.s5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadIconButton(
                contentDescription = strings.close,
                onClick = { onAction(WorkbenchAction.CloseSearch) },
                size = ThreadIconButtonSizeV2.Compact,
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

/**
 * 命令面板里的应用广场入口，`null` 表示这个来源没有广场。
 *
 * 抽成纯函数是因为"没有广场就不显示入口"是 brief 的硬规则，而它埋在私有 composable
 * 里就只能靠 UI 测试间接覆盖；这样它可以被直接断言。
 */
internal fun miniAppsCommand(supported: Boolean): ThreadCommandItemV2? =
    if (!supported) {
        null
    } else {
        ThreadCommandItemV2(
            id = "route:mini-apps",
            label = "应用广场",
            icon = Icons.Outlined.Widgets,
        )
    }

/**
 * 命令面板里的商城入口。
 *
 * 三条门都要过（能力位 + 连接器 + 运行时探测），所以这里吃的是 [StoreEntryV2] 而不是
 * 一个布尔值：`Hidden` 没有入口，`Retry` 有一个"暂时读不到"的入口（打开后可重试），
 * `Open` 直接进商城。抽成纯函数才能直接断言，而不必渲染整个面板。
 */
internal fun storeCommand(entry: StoreEntryV2): ThreadCommandItemV2? =
    when (entry) {
        StoreEntryV2.Hidden -> null
        StoreEntryV2.Retry -> ThreadCommandItemV2(
            id = "route:store-retry",
            label = "商城（暂时读不到，可重试）",
            icon = Icons.Outlined.Storefront,
        )
        StoreEntryV2.Open -> ThreadCommandItemV2(
            id = "route:store",
            label = "商城",
            icon = Icons.Outlined.Storefront,
        )
    }

@Composable
private fun CommandPaletteOverlay(
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    onRefresh: () -> Unit,
    onCompose: () -> Unit,
    navOrder: List<String>,
) {
    val colors = ThreadThemeV2.colors
    val window = ThreadThemeV2.window
    val query = state.palette?.query.orEmpty()
    val actions = linkedMapOf<String, () -> Unit>()
    val goTo = WorkbenchDestination.railDestinations(chrome.chatSupported, navOrder)
        .mapIndexed { index, destination ->
            val id = "destination:" + destination.id
            actions[id] = { onAction(WorkbenchAction.SelectDestination(destination)) }
            ThreadCommandItemV2(
                id = id,
                label = strings.label(destination),
                // The primary slots follow the displayed order, so reordering the
                // rail also renumbers Ctrl+1…5 in the palette.
                shortcut = if (destination.shortcutOrdinal != null) "Ctrl+${index + 1}" else null,
                icon = destination.icon,
            )
        } + listOf(
        ThreadCommandItemV2(
            id = "route:settings",
            label = strings.settings,
            icon = Icons.Outlined.Settings,
        ).also {
            actions[it.id] = { onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings)) }
        },
        // The social timeline lives in the Feed destination; the palette is the
        // keyboard route to it (the feed filter bar carries the pointer entry).
        ThreadCommandItemV2(
            id = "route:social",
            label = "社交动态",
            icon = Icons.Outlined.DynamicFeed,
        ).also {
            actions[it.id] = {
                onAction(
                    WorkbenchAction.OpenRoute(
                        route = WorkbenchRoutes.social,
                        destination = WorkbenchDestination.Feed,
                    ),
                )
            }
        },
        // History and 稍后读 are Library tabs (spec §6.8), so the palette opens the
        // tab inside the Library destination instead of a destination of its own.
        ThreadCommandItemV2(
            id = "route:history",
            label = "阅读历史",
            icon = Icons.Outlined.History,
        ).also {
            actions[it.id] = {
                onAction(
                    WorkbenchAction.OpenRoute(
                        route = WorkbenchRoutes.history,
                        destination = WorkbenchDestination.Library,
                    ),
                )
            }
        },
        ThreadCommandItemV2(
            id = "route:read-later",
            label = "稍后读",
            icon = Icons.Outlined.BookmarkBorder,
        ).also {
            actions[it.id] = {
                onAction(
                    WorkbenchAction.OpenRoute(
                        route = WorkbenchRoutes.readLater,
                        destination = WorkbenchDestination.Library,
                    ),
                )
            }
        },
    ) + listOfNotNull(
        // 应用广场是来源自己的插件数据，所以只有声明了 `supportsMiniApps` 的来源
        // 才有这条命令；没有广场的来源不会看到一个打开后立刻报错的入口。
        miniAppsCommand(chrome.miniAppsSupported)?.also {
            actions[it.id] = {
                onAction(
                    WorkbenchAction.OpenRoute(
                        route = WorkbenchRoutes.miniApps,
                        destination = WorkbenchDestination.Feed,
                    ),
                )
            }
        },
        // 商城：只有"能力位 + 连接器 + 探测确认"三条都成立才有入口。`Retry` 仍然
        // 给一个入口，因为一次网络抖动不能把商城永久藏起来。
        storeCommand(chrome.storeEntry)?.also {
            actions[it.id] = {
                onAction(
                    WorkbenchAction.OpenRoute(
                        route = WorkbenchRoutes.store(chrome.sourceId),
                        destination = WorkbenchDestination.Feed,
                    ),
                )
            }
        },
    )
    val actionItems = listOf(
        ThreadCommandItemV2(id = "action:compose", label = strings.composeHint, icon = Icons.Outlined.Add),
        ThreadCommandItemV2(id = "action:refresh", label = strings.refreshAll, icon = Icons.Outlined.Refresh),
        ThreadCommandItemV2(id = "action:rail", label = strings.toggleRail),
        ThreadCommandItemV2(id = "action:sources", label = strings.toggleSourceColumn),
    )
    actions["action:compose"] = {
        onAction(WorkbenchAction.ClosePalette)
        onCompose()
    }
    actions["action:refresh"] = {
        onAction(WorkbenchAction.ClosePalette)
        onRefresh()
    }
    actions["action:rail"] = {
        onAction(WorkbenchAction.ClosePalette)
        onAction(WorkbenchAction.ToggleRail)
    }
    actions["action:sources"] = {
        onAction(WorkbenchAction.ClosePalette)
        onAction(WorkbenchAction.ToggleSourceColumn)
    }
    val sourceItems = chrome.sources.map { source ->
        val id = "source:" + source.id
        actions[id] = { onAction(WorkbenchAction.SelectSource(source.id)) }
        ThreadCommandItemV2(id = id, label = source.name)
    }
    val normalized = query.trim()
    fun matches(label: String): Boolean =
        normalized.isEmpty() || label.contains(normalized, ignoreCase = true)

    val sections = buildList {
        val goToItems = goTo.filter { matches(it.label) }
        if (goToItems.isNotEmpty()) add(ThreadCommandSectionV2(strings.commandGoTo, goToItems))
        val actionMatches = actionItems.filter { matches(it.label) }
        if (actionMatches.isNotEmpty()) {
            add(ThreadCommandSectionV2(strings.commandActions, actionMatches))
        }
        val sourceMatches = sourceItems.filter { matches(it.label) }
        if (sourceMatches.isNotEmpty()) {
            add(ThreadCommandSectionV2(strings.commandSources, sourceMatches))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .testTag("workbench-palette-overlay")
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onAction(WorkbenchAction.ClosePalette) },
            ),
        contentAlignment = Alignment.TopCenter,
    ) {
        ThreadCommandPaletteSurface(
            query = query,
            onQueryChange = { onAction(WorkbenchAction.UpdatePaletteQuery(it)) },
            sections = sections,
            onSelect = { item ->
                val action = actions[item.id]
                if (action != null) {
                    action()
                } else {
                    onAction(WorkbenchAction.ClosePalette)
                }
            },
            onDismiss = { onAction(WorkbenchAction.ClosePalette) },
            placeholder = strings.commandPalettePlaceholder,
            emptyText = strings.commandPaletteEmpty,
            modifier = Modifier.padding(top = window.height * 0.15f),
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Keyboard                                                                  */
/* ------------------------------------------------------------------------- */

private fun handleWorkbenchKey(
    event: KeyEvent,
    state: WorkbenchNavState,
    onAction: (WorkbenchAction) -> Unit,
    onRefresh: () -> Unit,
    textInputFocus: ThreadTextInputFocusTrackerV2,
    navOrder: List<String>,
    shortcutOverrides: Map<String, String>,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    // Typing owns the keyboard: `/`, digits and `?` are characters first. Modified
    // chords (⌘K, ⌘1, Esc) still reach the shell so the user can leave the field.
    val command = event.isCtrlPressed || event.isMetaPressed
    // `Alt+1/2` are modified chords like ⌘K: they still reach the shell from a field.
    if (!command &&
        !event.isAltPressed &&
        event.key != Key.Escape &&
        event.key != Key.Back &&
        textInputFocus.isFocused
    ) {
        return false
    }
    // [WorkbenchShortcutsV2] is the single declaration of every global chord: a key it
    // does not list is not consumed here, and Settings -> 关于 renders that same table,
    // so the help sheet can never advertise a binding this handler does not implement.
    val match = WorkbenchShortcutsV2.resolve(
        key = event.key,
        command = command,
        shift = event.isShiftPressed,
        alt = event.isAltPressed,
        overrides = shortcutOverrides,
    ) ?: return false
    return when (match.id) {
        WorkbenchShortcutIdV2.Destination -> {
            val destination = match.destinationOrdinal
                ?.let(WorkbenchDestination.orderedPrimary(navOrder)::getOrNull)
                ?: return false
            onAction(WorkbenchAction.SelectDestination(destination))
            true
        }

        WorkbenchShortcutIdV2.Palette -> {
            if (state.palette == null) onAction(WorkbenchAction.OpenPalette)
            true
        }

        WorkbenchShortcutIdV2.Settings -> {
            onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
            true
        }

        WorkbenchShortcutIdV2.Help -> {
            onAction(WorkbenchAction.OpenShortcutHelp)
            true
        }

        WorkbenchShortcutIdV2.ListOnly -> {
            onAction(WorkbenchAction.SetReadingVisible(false))
            true
        }

        WorkbenchShortcutIdV2.ReadingPane -> {
            onAction(WorkbenchAction.SetReadingVisible(true))
            true
        }

        WorkbenchShortcutIdV2.ToggleRail -> {
            onAction(WorkbenchAction.ToggleRail)
            true
        }

        WorkbenchShortcutIdV2.ToggleSourceColumn -> {
            onAction(WorkbenchAction.ToggleSourceColumn)
            true
        }

        WorkbenchShortcutIdV2.Refresh -> {
            onRefresh()
            true
        }

        WorkbenchShortcutIdV2.Back -> {
            // The Search page owns Esc for its query/selection and calls Back itself.
            if (state.search == null && state.topRoute.name == WorkbenchRoutes.Search) {
                return false
            }
            onAction(WorkbenchAction.Back)
            true
        }

        WorkbenchShortcutIdV2.Search -> {
            if (state.search == null &&
                state.palette == null &&
                state.topRoute.name != WorkbenchRoutes.Search
            ) {
                onAction(WorkbenchAction.OpenSearch)
                true
            } else {
                false
            }
        }
    }
}

/* ------------------------------------------------------------------------- */
/* Small helpers                                                             */
/* ------------------------------------------------------------------------- */

private fun statusLabel(status: WorkbenchStatus, strings: WorkbenchStrings): String = when (status.kind) {
    WorkbenchStatusKind.Ok -> strings.statusOk
    WorkbenchStatusKind.Stale -> status.detail?.let { strings.staleLabel(it) } ?: strings.statusStale
    WorkbenchStatusKind.Offline -> strings.statusOffline
    WorkbenchStatusKind.Degraded -> status.detail ?: strings.statusDegraded
    WorkbenchStatusKind.Syncing -> strings.statusSyncing
}

/** Name the destinations shown by the rail/bottom bar (used by tests and previews). */
fun workbenchVisibleDestinations(
    chrome: WorkbenchChrome,
    navOrder: List<String> = emptyList(),
): List<WorkbenchDestination> =
    WorkbenchDestination.railDestinations(chrome.chatSupported, navOrder)

/** Exposed for previews/tests so the workbench can be classified without recomposition. */
fun workbenchWidthClass(width: Dp): ThreadWidthClassV2 =
    ai.saniou.coreui.v2.theme.threadWidthClassV2(width)

/** Geometry helper kept next to the shell so callers do not import theme internals. */
fun workbenchGeometry(
    width: Dp,
    height: Dp,
    navLayout: ThreadNavLayoutV2 = ThreadNavLayoutV2.Auto,
): ThreadWindowGeometryV2 =
    classifyThreadWindowV2(width, height, navLayout)
