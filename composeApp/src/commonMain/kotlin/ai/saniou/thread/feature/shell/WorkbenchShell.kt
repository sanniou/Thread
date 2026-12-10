package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.patterns.LocalThreadBackAction
import ai.saniou.coreui.components.patterns.threadPointerActions
import ai.saniou.coreui.design.primitives.LocalThreadTextInputFocusTracker
import ai.saniou.coreui.design.primitives.ThreadTextInputFocusTracker
import ai.saniou.coreui.components.primitives.ThreadToastHost
import ai.saniou.coreui.components.primitives.ThreadToastHostState
import ai.saniou.coreui.components.theme.LocalReadingMeasure
import ai.saniou.coreui.components.theme.LocalThreadWindowGeometry
import ai.saniou.coreui.components.theme.ReadingMeasure
import ai.saniou.coreui.components.theme.ThreadDensity
import ai.saniou.coreui.components.theme.ThreadNavLayout
import ai.saniou.coreui.components.theme.ThreadThemeMode
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.coreui.components.theme.ThreadWidthClass
import ai.saniou.coreui.components.theme.ThreadWindowGeometry
import ai.saniou.coreui.components.theme.classifyThreadWindow
import ai.saniou.coreui.components.theme.threadDefaultThemeMode
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * The workbench shell (spec §3–§4).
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
data class ShellDiagnosticsMenu(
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
    themeMode: ThreadThemeMode = threadDefaultThemeMode(),
    density: ThreadDensity = ThreadDensity.Comfortable,
    typeScale: Float = 1f,
    reducedMotion: Boolean = false,
    readingMeasure: ReadingMeasure = ReadingMeasure.Default,
    onRefresh: () -> Unit = {},
    onCompose: () -> Unit = {},
    /**
     * The notification quick panel's single toggle — the same lambda the inbox bell
     * owns, so `⌘⇧N` and the bell can never disagree about the panel's state.
     */
    onToggleInboxQuickPanel: () -> Unit = {},
    /** ⌘T — the host's palette cycle; null leaves the chord unhandled. */
    onCycleTheme: (() -> Unit)? = null,
    onSearchSubmit: (String) -> Unit = {},
    onAccount: (WorkbenchAccountCommand) -> Unit = {},
    listHeaderActions: (@Composable RowScope.() -> Unit)? = null,
    readingActions: (@Composable RowScope.() -> Unit)? = null,
    /** Shell-level toast queue (entry errors, page notices); null renders no host. */
    toastHost: ThreadToastHostState? = null,
    showListHeader: Boolean = true,
    showReadingHeader: Boolean = true,
    diagnostics: ShellDiagnosticsMenu? = null,
    /** Settings -> 导航: auto (width rule), rail or bottom bar. Never changes pane count. */
    navLayout: ThreadNavLayout = ThreadNavLayout.Auto,
    /** Settings -> 导航 order, as persisted destination ids; empty = authored order. */
    navOrder: List<String> = emptyList(),
    /** Settings -> 快捷键: `action#slot -> chord spec`; empty = the table's defaults. */
    shortcutOverrides: Map<String, String> = emptyMap(),
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val geometry = classifyThreadWindow(maxWidth, maxHeight, navLayout)
        CompositionLocalProvider(LocalThreadWindowGeometry provides geometry) {
            ThreadTheme(
                mode = themeMode,
                density = density,
                typeScale = typeScale,
                reducedMotion = reducedMotion,
            ) {
                CompositionLocalProvider(LocalReadingMeasure provides readingMeasure) {
                    WorkbenchShellFrame(
                        state = state,
                        chrome = chrome,
                        strings = strings,
                        onAction = onAction,
                        onRefresh = onRefresh,
                        onCompose = onCompose,
                        onToggleInboxQuickPanel = onToggleInboxQuickPanel,
                        onCycleTheme = onCycleTheme,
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
    onToggleInboxQuickPanel: () -> Unit,
    onCycleTheme: (() -> Unit)?,
    onSearchSubmit: (String) -> Unit,
    onAccount: (WorkbenchAccountCommand) -> Unit,
    listHeaderActions: (@Composable RowScope.() -> Unit)?,
    readingActions: (@Composable RowScope.() -> Unit)?,
    toastHost: ThreadToastHostState?,
    showListHeader: Boolean,
    showReadingHeader: Boolean,
    diagnostics: ShellDiagnosticsMenu?,
    navOrder: List<String>,
    shortcutOverrides: Map<String, String>,
    list: @Composable () -> Unit,
    reading: @Composable () -> Unit,
) {
    val colors = ThreadTheme.colors
    val window = ThreadTheme.window
    val rootFocus = remember { FocusRequester() }
    val textInputFocus = remember { ThreadTextInputFocusTracker() }
    // F5 / Ctrl+R target whatever page is mounted (see [WorkbenchRefresh]).
    val refreshBus = remember { WorkbenchRefresh() }
    // `Alt+1` is list-only and phone geometry shows one pane at a time: in both
    // cases there is no second pane for `` ` `` to focus, so the chord bubbles.
    val paneFocusAvailable = !window.isPhone && state.panes.readingVisible

    LaunchedEffect(Unit) {
        rootFocus.requestFocus()
    }

    CompositionLocalProvider(
        LocalThreadTextInputFocusTracker provides textInputFocus,
        LocalWorkbenchRefresh provides refreshBus,
        LocalThreadBackAction provides { onAction(WorkbenchAction.Back) },
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag("workbench-shell")
            // Mouse button 4 is Back everywhere, including empty chrome with no row
            // under the pointer. Rows share the same primitive and the same action.
            .threadPointerActions(onBackButton = { onAction(WorkbenchAction.Back) })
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
                    onCompose = onCompose,
                    onToggleQuickPanel = onToggleInboxQuickPanel,
                    onCycleTheme = onCycleTheme,
                    paneFocusAvailable = paneFocusAvailable,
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
        // `?` opens the sheet rendered from [WorkbenchShortcuts.entries] — the same
        // table [handleWorkbenchKey] dispatches, so it cannot advertise a dead chord.
        if (state.shortcutHelpOpen) {
            ai.saniou.thread.feature.settings.SettingsShortcutsSheet(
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

/* ------------------------------------------------------------------------- */
/* Small helpers                                                             */
/* ------------------------------------------------------------------------- */
/** Name the destinations shown by the rail/bottom bar (used by tests and previews). */
fun workbenchVisibleDestinations(
    chrome: WorkbenchChrome,
    navOrder: List<String> = emptyList(),
): List<WorkbenchDestination> =
    WorkbenchDestination.railDestinations(chrome.chatSupported, navOrder)

/** Exposed for previews/tests so the workbench can be classified without recomposition. */
fun workbenchWidthClass(width: Dp): ThreadWidthClass =
    ai.saniou.coreui.components.theme.threadWidthClass(width)

/** Geometry helper kept next to the shell so callers do not import theme internals. */
fun workbenchGeometry(
    width: Dp,
    height: Dp,
    navLayout: ThreadNavLayout = ThreadNavLayout.Auto,
): ThreadWindowGeometry =
    classifyThreadWindow(width, height, navLayout)
