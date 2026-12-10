package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.patterns.ThreadCommandItem
import ai.saniou.coreui.components.patterns.ThreadCommandPaletteSurface
import ai.saniou.coreui.components.patterns.ThreadCommandSection
import ai.saniou.coreui.design.primitives.ThreadTextInputFocusTracker
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.store.StoreEntry
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag

/**
 * The command palette, its pure entry predicates and the global keyboard dispatch.
 * [WorkbenchShortcuts] stays the single declaration of every chord; this file only
 * resolves a chord into a [WorkbenchAction].
 */

/**
 * 命令面板里的应用广场入口，`null` 表示这个来源没有广场。
 *
 * 抽成纯函数是因为"没有广场就不显示入口"是 brief 的硬规则，而它埋在私有 composable
 * 里就只能靠 UI 测试间接覆盖；这样它可以被直接断言。
 */
internal fun miniAppsCommand(supported: Boolean): ThreadCommandItem? =
    if (!supported) {
        null
    } else {
        ThreadCommandItem(
            id = "route:mini-apps",
            label = "应用广场",
            icon = Icons.Outlined.Widgets,
        )
    }

/**
 * 命令面板里的商城入口。
 *
 * 三条门都要过（能力位 + 连接器 + 运行时探测），所以这里吃的是 [StoreEntry] 而不是
 * 一个布尔值：`Hidden` 没有入口，`Retry` 有一个"暂时读不到"的入口（打开后可重试），
 * `Open` 直接进商城。抽成纯函数才能直接断言，而不必渲染整个面板。
 */
internal fun storeCommand(entry: StoreEntry): ThreadCommandItem? =
    when (entry) {
        StoreEntry.Hidden -> null
        StoreEntry.Retry -> ThreadCommandItem(
            id = "route:store-retry",
            label = "商城（暂时读不到，可重试）",
            icon = Icons.Outlined.Storefront,
        )
        StoreEntry.Open -> ThreadCommandItem(
            id = "route:store",
            label = "商城",
            icon = Icons.Outlined.Storefront,
        )
    }

@Composable
internal fun CommandPaletteOverlay(
    state: WorkbenchNavState,
    chrome: WorkbenchChrome,
    strings: WorkbenchStrings,
    onAction: (WorkbenchAction) -> Unit,
    onRefresh: () -> Unit,
    onCompose: () -> Unit,
    navOrder: List<String>,
) {
    val colors = ThreadTheme.colors
    val window = ThreadTheme.window
    val query = state.palette?.query.orEmpty()
    val actions = linkedMapOf<String, () -> Unit>()
    val goTo = WorkbenchDestination.railDestinations(chrome.chatSupported, navOrder)
        .mapIndexed { index, destination ->
            val id = "destination:" + destination.id
            actions[id] = { onAction(WorkbenchAction.SelectDestination(destination)) }
            ThreadCommandItem(
                id = id,
                label = strings.label(destination),
                // The primary slots follow the displayed order, so reordering the
                // rail also renumbers Ctrl+1…5 in the palette.
                shortcut = if (destination.shortcutOrdinal != null) "Ctrl+${index + 1}" else null,
                icon = destination.icon,
            )
        } + listOf(
        ThreadCommandItem(
            id = "route:settings",
            label = strings.settings,
            icon = Icons.Outlined.Settings,
        ).also {
            actions[it.id] = { onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings)) }
        },
        // The social timeline lives in the Feed destination; the palette is the
        // keyboard route to it (the feed filter bar carries the pointer entry).
        ThreadCommandItem(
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
        ThreadCommandItem(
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
        ThreadCommandItem(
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
        ThreadCommandItem(id = "action:compose", label = strings.composeHint, icon = Icons.Outlined.Add),
        ThreadCommandItem(id = "action:refresh", label = strings.refreshAll, icon = Icons.Outlined.Refresh),
        ThreadCommandItem(id = "action:rail", label = strings.toggleRail),
        ThreadCommandItem(id = "action:sources", label = strings.toggleSourceColumn),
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
        ThreadCommandItem(id = id, label = source.name)
    }
    val normalized = query.trim()
    fun matches(label: String): Boolean =
        normalized.isEmpty() || label.contains(normalized, ignoreCase = true)

    val sections = buildList {
        val goToItems = goTo.filter { matches(it.label) }
        if (goToItems.isNotEmpty()) add(ThreadCommandSection(strings.commandGoTo, goToItems))
        val actionMatches = actionItems.filter { matches(it.label) }
        if (actionMatches.isNotEmpty()) {
            add(ThreadCommandSection(strings.commandActions, actionMatches))
        }
        val sourceMatches = sourceItems.filter { matches(it.label) }
        if (sourceMatches.isNotEmpty()) {
            add(ThreadCommandSection(strings.commandSources, sourceMatches))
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

internal fun handleWorkbenchKey(
    event: KeyEvent,
    state: WorkbenchNavState,
    onAction: (WorkbenchAction) -> Unit,
    onRefresh: () -> Unit,
    onCompose: () -> Unit,
    onToggleQuickPanel: () -> Unit,
    /**
     * ⌘T — cycles the palette one step. Null on a host that owns no theme state, and the
     * chord then bubbles instead of being swallowed by a no-op.
     */
    onCycleTheme: (() -> Unit)?,
    /** False on phone geometry and while the reading pane is collapsed: nothing to focus. */
    paneFocusAvailable: Boolean,
    textInputFocus: ThreadTextInputFocusTracker,
    navOrder: List<String>,
    shortcutOverrides: Map<String, String>,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    // Typing owns the keyboard: `/`, digits and `?` are characters first. Modified
    // chords (⌘K, ⌘1, Esc) still reach the shell so the user can leave the field;
    // `⌘N` is the one exception that stands down too, see its branch below.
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
    // [WorkbenchShortcuts] is the single declaration of every global chord: a key it
    // does not list is not consumed here, and Settings -> 关于 renders that same table,
    // so the help sheet can never advertise a binding this handler does not implement.
    val match = WorkbenchShortcuts.resolve(
        key = event.key,
        command = command,
        shift = event.isShiftPressed,
        alt = event.isAltPressed,
        overrides = shortcutOverrides,
    ) ?: return false
    return when (match.id) {
        WorkbenchShortcutId.Destination -> {
            val destination = match.destinationOrdinal
                ?.let(WorkbenchDestination.orderedPrimary(navOrder)::getOrNull)
                ?: return false
            onAction(WorkbenchAction.SelectDestination(destination))
            true
        }

        WorkbenchShortcutId.Palette -> {
            if (state.palette == null) onAction(WorkbenchAction.OpenPalette)
            true
        }

        WorkbenchShortcutId.Settings -> {
            onAction(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
            true
        }

        WorkbenchShortcutId.Help -> {
            onAction(WorkbenchAction.OpenShortcutHelp)
            true
        }

        WorkbenchShortcutId.ListOnly -> {
            onAction(WorkbenchAction.SetReadingVisible(false))
            true
        }

        WorkbenchShortcutId.ReadingPane -> {
            onAction(WorkbenchAction.SetReadingVisible(true))
            true
        }

        WorkbenchShortcutId.PaneFocus -> {
            // Phone geometry shows one pane at a time (filmstrip) and a collapsed
            // reading pane is not composed. Switching focus to a pane that does not
            // exist would be a chord that changes nothing, so the key bubbles.
            if (!paneFocusAvailable) return false
            onAction(WorkbenchAction.TogglePaneFocus)
            true
        }

        WorkbenchShortcutId.NewTopic -> {
            // Inert while a field has focus, exactly like the unmodified chords: ⌘N in
            // a text field must not open the composer out from under the caret.
            if (textInputFocus.isFocused) return false
            onCompose()
            true
        }

        WorkbenchShortcutId.QuickPanel -> {
            // The bell's own toggle, not a second flag: the chord and the button
            // cannot disagree about whether the panel is open.
            onToggleQuickPanel()
            true
        }

        WorkbenchShortcutId.ToggleRail -> {
            onAction(WorkbenchAction.ToggleRail)
            true
        }

        WorkbenchShortcutId.ToggleSourceColumn -> {
            onAction(WorkbenchAction.ToggleSourceColumn)
            true
        }

        WorkbenchShortcutId.Refresh -> {
            onRefresh()
            true
        }

        WorkbenchShortcutId.Back -> {
            // The Search page owns Esc for its query/selection and calls Back itself.
            if (state.search == null && state.topRoute.name == WorkbenchRoutes.Search) {
                return false
            }
            onAction(WorkbenchAction.Back)
            true
        }

        WorkbenchShortcutId.ThemeCycle -> {
            val cycle = onCycleTheme ?: return false
            cycle()
            true
        }

        // The preview tree has no window port: ⌘⇧T is advertised by the registry (the
        // desktop product tree really opens a second window) but is not consumed here,
        // so the key bubbles instead of being silently swallowed.
        WorkbenchShortcutId.NewWindow -> false

        WorkbenchShortcutId.Search -> {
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
