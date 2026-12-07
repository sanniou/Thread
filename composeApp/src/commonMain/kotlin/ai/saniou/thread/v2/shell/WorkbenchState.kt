package ai.saniou.thread.v2.shell

import ai.saniou.coreui.v2.theme.ThreadWidthClassV2
import ai.saniou.coreui.v2.theme.threadPaneGeometryV2
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A navigation target inside one destination stack.
 *
 * [name] is a semantic route name (`thread`, `channel`, `settings`, …) and
 * [arguments] are stable string arguments. [key] is the scroll/selection key and
 * is deterministic: arguments are sorted so `thread(source=a, thread=b)` always
 * produces the same key.
 */
@Immutable
data class WorkbenchRoute(
    val name: String,
    val arguments: Map<String, String> = emptyMap(),
) {
    init {
        require(name.isNotBlank()) { "Route name must not be blank" }
        require(arguments.keys.none { it.isBlank() }) { "Route argument keys must not be blank" }
        require(arguments.values.none { it.isBlank() }) { "Route argument values must not be blank" }
    }

    val key: String
        get() = if (arguments.isEmpty()) {
            name
        } else {
            buildString {
                append(name)
                arguments.toSortedMap().forEach { (argument, value) ->
                    append(':').append(argument).append('=').append(value)
                }
            }
        }
}

/** Semantic route names. Root names equal [WorkbenchDestination.id]. */
object WorkbenchRoutes {
    const val Home = "home"
    const val Channels = "channels"
    const val Feed = "feed"
    const val Library = "library"
    const val Inbox = "inbox"
    const val Chat = "chat"
    const val Channel = "channel"
    const val Thread = "thread"
    const val TopicHub = "topic-hub"
    const val Article = "article"
    const val Reader = "reader"
    const val Settings = "settings"
    const val Compose = "compose"
    const val Search = "search"
    const val User = "user"

    /** 应用广场（`discourse-mini-app`）；没有连接器的来源不显示入口。 */
    const val MiniApps = "mini-apps"

    /** 一个应用：广场里的行打开它，详情 + 运行时容器都在这条路由上。 */
    const val MiniApp = "mini-app"

    /**
     * 第三方商城（LD士多）。它不属于任何目的地的内容语义：不信息流、不书库、
     * 也不是广场，但它是"当前来源自己的东西"，所以和广场一样挂在 Feed 目的地里，
     * 而不是新增第六个主目的地。
     */
    const val Store = "store"

    /** 一个商品：商城列表里的行打开它。 */
    const val StoreProduct = "store-product"

    /** Social timeline route inside the Feed destination (spec §6.2 `[Social]`). */
    const val Social = "social"

    /**
     * The in-app browser: one reading-pane route that shows an http(s) page
     * without leaving Thread. It is a route, not an overlay, so Back returns to
     * whatever the user was reading before the link.
     */
    const val Browser = "browser"

    /** Route argument: the address the in-app browser shows. */
    const val URL_ARG = "url"

    /** One social post: the T4 social variant in the reading pane (spec route 7). */
    const val SocialPost = "social-post"

    /**
     * Library tab routes (spec §6.8 `[ Saved ] [ History ] [ Drafts ]`, §4.7
     * `library?tab=history`). They live inside the Library destination stack, so
     * History is a real surface without becoming a sixth primary destination.
     */
    const val History = "history"

    /** 稍后读 tab inside the Library destination. */
    const val ReadLater = "read-later"

    val settings: WorkbenchRoute = WorkbenchRoute(Settings)

    /** Reader (subscriptions + recent articles) is a reading-pane route. */
    val reader: WorkbenchRoute = WorkbenchRoute(Reader)

    fun channel(sourceId: String, channelId: String): WorkbenchRoute =
        WorkbenchRoute(Channel, mapOf("source" to sourceId, "channel" to channelId))

    /** One chat conversation; the route name equals the Chat destination id. */
    fun chat(channelId: String): WorkbenchRoute =
        WorkbenchRoute(Chat, mapOf("channel" to channelId))

    /**
     * One thread. [postId]/[floor] name the post the reader must land on (a floor
     * bookmark, a resumed history row); [poOnly]/[reverse] restore the reader's
     * filter state so a resume is the same view, not just the same topic.
     *
     * Absent arguments mean "no jump": the reader opens at the top.
     */
    fun thread(
        sourceId: String,
        threadId: String,
        postId: String? = null,
        floor: Long? = null,
        poOnly: Boolean = false,
        reverse: Boolean = false,
        bookmarkId: String? = null,
        bookmarkFloor: Long? = null,
    ): WorkbenchRoute = WorkbenchRoute(
        Thread,
        buildMap {
            put("source", sourceId)
            put("thread", threadId)
            postId?.takeIf { it.isNotBlank() }?.let { put(POST_ARG, it) }
            floor?.takeIf { it >= 1 }?.let { put(FLOOR_ARG, it.toString()) }
            if (poOnly) put(PO_ARG, "1")
            if (reverse) put(REVERSE_ARG, "1")
            bookmarkId?.takeIf { it.isNotBlank() }?.let {
                put(BOOKMARK_ARG, it)
                bookmarkFloor?.takeIf { floor -> floor >= 1 }?.let { floor ->
                    put(BOOKMARK_FLOOR_ARG, floor.toString())
                }
            }
        },
    )

    /** Route argument: the post the reader must focus on open. */
    const val POST_ARG = "post"

    /** Route argument: the floor the reader must jump to on open. */
    const val FLOOR_ARG = "floor"

    /** Route argument: PO-only reading mode to restore. */
    const val PO_ARG = "po"

    /** Route argument: 倒序 reading mode to restore. */
    const val REVERSE_ARG = "reverse"

    /** Route argument: the bookmark this open came from (更新收藏 offer). */
    const val BOOKMARK_ARG = "bookmark"

    /** Route argument: the floor that bookmark currently stores. */
    const val BOOKMARK_FLOOR_ARG = "bookmarkFloor"

    /** A private-message topic opens the same reader but keeps its PM identity. */
    fun privateMessageThread(sourceId: String, threadId: String): WorkbenchRoute =
        WorkbenchRoute(
            Thread,
            mapOf("source" to sourceId, "thread" to threadId, PM_ARG to "1"),
        )

    /** Route argument marking a PM topic (`1` = private message). */
    const val PM_ARG = "pm"

    fun topicHub(sourceId: String, topicId: String, topicName: String = ""): WorkbenchRoute =
        WorkbenchRoute(
            TopicHub,
            buildMap {
                put("source", sourceId)
                put("topic", topicId)
                if (topicName.isNotBlank()) put("name", topicName)
            },
        )

    fun article(sourceId: String, articleId: String): WorkbenchRoute =
        WorkbenchRoute(Article, mapOf("source" to sourceId, "article" to articleId))

    fun compose(channelId: String? = null): WorkbenchRoute = WorkbenchRoute(
        Compose,
        if (channelId == null) emptyMap() else mapOf("channel" to channelId),
    )

    /** Search route; a blank query opens the page with an empty, unsent field. */
    fun search(query: String? = null): WorkbenchRoute = WorkbenchRoute(
        Search,
        query?.trim()?.takeIf { it.isNotBlank() }?.let { mapOf("q" to it) }.orEmpty(),
    )

    fun user(sourceId: String, userId: String): WorkbenchRoute =
        WorkbenchRoute(User, mapOf("source" to sourceId, "user" to userId))

    /** The social timeline: a real route inside the Feed destination. */
    val social: WorkbenchRoute = WorkbenchRoute(Social)

    /** One page in the in-app browser; [url] must be http(s) — the route never holds anything else. */
    fun browser(url: String): WorkbenchRoute = WorkbenchRoute(
        Browser,
        mapOf(URL_ARG to url.trim()),
    )

    /**
     * One social post. [link] is the canonical URL the entry carried, so the pane
     * can offer "打开原帖" even when the post itself is not cached yet.
     */
    fun socialPost(sourceId: String, postId: String, link: String? = null): WorkbenchRoute =
        WorkbenchRoute(
            SocialPost,
            buildMap {
                put("source", sourceId)
                put("post", postId)
                if (!link.isNullOrBlank()) put("link", link)
            },
        )

    /**
     * 应用广场。放在 Feed 目的地里：它读的是同一个来源的插件数据，不是第六个主目的地。
     */
    val miniApps: WorkbenchRoute = WorkbenchRoute(MiniApps)

    /** 一个应用。[appId] 来自广场返回的行，不来自用户输入。 */
    fun miniApp(sourceId: String, appId: String): WorkbenchRoute =
        WorkbenchRoute(MiniApp, mapOf("source" to sourceId, "app" to appId))

    /** 商城首页；没有 `source` 参数时沿用当前来源。 */
    fun store(sourceId: String? = null): WorkbenchRoute = WorkbenchRoute(
        Store,
        sourceId?.trim()?.takeIf { it.isNotBlank() }?.let { mapOf("source" to it) }.orEmpty(),
    )

    /** 一个商品。[productId] 来自商城返回的行，不来自用户输入。 */
    fun storeProduct(sourceId: String, productId: String): WorkbenchRoute =
        WorkbenchRoute(
            StoreProduct,
            mapOf("source" to sourceId, "product" to productId),
        )

    /** Route argument: 商品 id。 */
    const val PRODUCT_ARG = "product"

    /** Library 历史 tab; replacing the Library stack keeps `Back` on 收藏. */
    val history: WorkbenchRoute = WorkbenchRoute(History)

    /** Library 稍后读 tab. */
    val readLater: WorkbenchRoute = WorkbenchRoute(ReadLater)

    fun root(destination: WorkbenchDestination): WorkbenchRoute = WorkbenchRoute(destination.id)
}

/** Saved scroll position for one route. */
@Immutable
data class WorkbenchScrollAnchor(
    val itemKey: String,
    val offset: Int,
) {
    init {
        require(itemKey.isNotBlank()) { "Scroll anchor needs an item key" }
        require(offset >= 0) { "Scroll offset must not be negative" }
    }
}

/**
 * Pane geometry owned by the shell (spec §3.2). Ratios are persisted per width
 * class as a list width in dp: a ratio alone drifts when the window resizes
 * inside the same class, while a width can be clamped against list min/max and
 * converted to a split ratio for the current pane width.
 */
@Immutable
data class WorkbenchPaneState(
    val listWidths: Map<ThreadWidthClassV2, Dp> = emptyMap(),
    val sourceColumnWidths: Map<ThreadWidthClassV2, Dp> = emptyMap(),
    val railExpanded: Boolean = true,
    val sourceColumnVisible: Boolean = true,
    /** `Alt+1` collapses the reading pane; `Alt+2` restores the split (desktop only). */
    val readingVisible: Boolean = true,
) {
    /** List pane width for [widthClass]: user override, else the class default, clamped 320–520. */
    fun listWidthFor(widthClass: ThreadWidthClassV2): Dp =
        (listWidths[widthClass] ?: threadPaneGeometryV2(widthClass).listDefault)
            .coerceIn(MinListWidth, MaxListWidth)

    fun withListWidth(widthClass: ThreadWidthClassV2, width: Dp): WorkbenchPaneState =
        copy(listWidths = listWidths + (widthClass to width.coerceIn(MinListWidth, MaxListWidth)))

    fun resetListWidth(widthClass: ThreadWidthClassV2): WorkbenchPaneState =
        copy(listWidths = listWidths - widthClass)

    /**
     * Studio source column width for [widthClass]: user override, else the class
     * default (260dp), clamped 220–300. The pane-level bounds against the window
     * are applied at layout time because they depend on the live row width.
     */
    fun sourceColumnWidthFor(widthClass: ThreadWidthClassV2): Dp {
        val geometry = threadPaneGeometryV2(widthClass)
        return (sourceColumnWidths[widthClass] ?: geometry.sourceColumnDefault)
            .coerceIn(geometry.sourceColumnMin, geometry.sourceColumnMax)
    }

    fun withSourceColumnWidth(widthClass: ThreadWidthClassV2, width: Dp): WorkbenchPaneState {
        val geometry = threadPaneGeometryV2(widthClass)
        return copy(
            sourceColumnWidths = sourceColumnWidths + (
                widthClass to width.coerceIn(geometry.sourceColumnMin, geometry.sourceColumnMax)
                ),
        )
    }

    fun resetSourceColumnWidth(widthClass: ThreadWidthClassV2): WorkbenchPaneState =
        copy(sourceColumnWidths = sourceColumnWidths - widthClass)

    /** Split ratio for [contentWidth] (the row width available to the two panes). */
    fun listRatioFor(widthClass: ThreadWidthClassV2, contentWidth: Dp): Float {
        if (contentWidth <= 0.dp) return 0.5f
        return (listWidthFor(widthClass).value / contentWidth.value).coerceIn(0f, 1f)
    }

    companion object {
        val MinListWidth: Dp = 320.dp
        val MaxListWidth: Dp = 520.dp
    }
}

/**
 * Which shell pane owns the keyboard (`` ` `` switches between them).
 *
 * This is a *focus* concept, not a layout one: `Alt+1` still means list-only and
 * `Alt+2` list + reading (see [WorkbenchAction.SetReadingVisible]); collapsing the
 * reading pane simply parks the focus back on [List] because there is nothing else
 * to focus.
 */
enum class WorkbenchPaneFocusV2 {
    List,
    Reading,
    ;

    /** The pane `` ` `` moves to. */
    fun toggled(): WorkbenchPaneFocusV2 = if (this == List) Reading else List
}

/** Search overlay state (C04). `null` on [WorkbenchNavState.search] means closed. */
@Immutable
data class WorkbenchSearchState(
    val destination: WorkbenchDestination,
    val query: String = "",
    val allSources: Boolean = false,
)

/** Command palette state (C03). `null` on [WorkbenchNavState.palette] means closed. */
@Immutable
data class WorkbenchPaletteState(
    val query: String = "",
)

/**
 * The complete navigation state (spec §4.5).
 *
 * Every destination owns its own stack. Switching a destination only changes
 * [destination]; it never replaces or clears another stack. Root routes exist
 * from the first frame so "back at root" is well-defined.
 */
@Immutable
data class WorkbenchNavState(
    val destination: WorkbenchDestination = WorkbenchDestination.Home,
    val stacks: Map<WorkbenchDestination, List<WorkbenchRoute>> = defaultStacks(),
    val forwardStacks: Map<WorkbenchDestination, List<WorkbenchRoute>> = emptyMap(),
    val selection: Map<WorkbenchDestination, String?> = emptyMap(),
    val scroll: Map<String, WorkbenchScrollAnchor> = emptyMap(),
    val panes: WorkbenchPaneState = WorkbenchPaneState(),
    /**
     * Keyboard focus owner (`` ` ``). Defaults to the list, which is the pane that
     * exists on every geometry; the reading pane is only focusable while it is
     * composed. Ephemeral like [shortcutHelpOpen]: a restart starts on the list.
     */
    val focusedPane: WorkbenchPaneFocusV2 = WorkbenchPaneFocusV2.List,
    /**
     * One-shot "land the keyboard here" token, bumped by [WorkbenchAction.TogglePaneFocus].
     * The panes observe it with a `LaunchedEffect`, so
     * moving the focus indicator is the only thing that requests real Compose focus — a
     * recomposition never steals focus from the page that just asked for it.
     */
    val paneFocusRequest: Int = 0,
    val sourceId: String = "",
    val search: WorkbenchSearchState? = null,
    val palette: WorkbenchPaletteState? = null,
    /**
     * The shortcut reference sheet opened by `?`. Ephemeral: it is intentionally
     * absent from [WorkbenchNavCodecV2], so a restart never re-opens a help overlay.
     */
    val shortcutHelpOpen: Boolean = false,
) {
    fun stackFor(destination: WorkbenchDestination): List<WorkbenchRoute> =
        stacks[destination] ?: listOf(WorkbenchRoutes.root(destination))

    val currentStack: List<WorkbenchRoute>
        get() = stackFor(destination)

    val topRoute: WorkbenchRoute
        get() = currentStack.last()

    val canGoBack: Boolean
        get() = currentStack.size > 1

    val selectedForDestination: String?
        get() = selection[destination]

    /** True when a detail route covers the list on phone geometry. */
    val isDetailOpen: Boolean
        get() = canGoBack

    internal fun withStack(
        destination: WorkbenchDestination,
        stack: List<WorkbenchRoute>,
    ): WorkbenchNavState = copy(
        stacks = stacks + (destination to stack.ifEmpty { listOf(WorkbenchRoutes.root(destination)) }),
    )

    private fun pushForward(
        destination: WorkbenchDestination,
        routes: List<WorkbenchRoute>,
    ): Map<WorkbenchDestination, List<WorkbenchRoute>> {
        if (routes.isEmpty()) return forwardStacks
        return forwardStacks + (destination to forwardStacks[destination].orEmpty() + routes)
    }

    companion object {
        fun defaultStacks(): Map<WorkbenchDestination, List<WorkbenchRoute>> =
            WorkbenchDestination.entries.associateWith { listOf(WorkbenchRoutes.root(it)) }
    }
}

/** Pure shell intents. Effects (refresh, share, sign out) stay outside the reducer. */
sealed interface WorkbenchAction {
    data class SelectDestination(val destination: WorkbenchDestination) : WorkbenchAction

    data class OpenRoute(
        val route: WorkbenchRoute,
        val destination: WorkbenchDestination? = null,
    ) : WorkbenchAction

    /**
     * Deep link: switch to [destination] (if needed) and push [route] onto its stack.
     *
     * [replaceStack] drops whatever detail route the destination had open before
     * pushing, so an incoming link always lands on a known back stack (the
     * destination root) instead of stacking on top of unrelated history.
     */
    data class DeepLink(
        val route: WorkbenchRoute,
        val destination: WorkbenchDestination,
        val replaceStack: Boolean = false,
    ) : WorkbenchAction

    data object Back : WorkbenchAction

    data object Forward : WorkbenchAction

    data class SelectItem(val itemKey: String?) : WorkbenchAction

    data class RestoreScroll(
        val routeKey: String,
        val anchor: WorkbenchScrollAnchor,
    ) : WorkbenchAction

    data class SetListWidth(
        val widthClass: ThreadWidthClassV2,
        val width: Dp,
    ) : WorkbenchAction

    data class ResetListWidth(val widthClass: ThreadWidthClassV2) : WorkbenchAction

    /** `Alt+1` / `Alt+2`: list-only vs. list + reading on desktop geometry. */
    data class SetReadingVisible(val visible: Boolean) : WorkbenchAction

    /** `` ` ``: move the keyboard focus owner between the list and the reading pane. */
    data object TogglePaneFocus : WorkbenchAction

    /**
     * Focus physically landed in [pane] (a click, a page's own request, a Tab step).
     * It only renames the owner so the indicator and the Tab trap follow the real
     * focus; it never requests focus itself, so it cannot fight the page.
     */
    data class ObservePaneFocus(val pane: WorkbenchPaneFocusV2) : WorkbenchAction

    data class SetSourceColumnWidth(
        val widthClass: ThreadWidthClassV2,
        val width: Dp,
    ) : WorkbenchAction

    data class ResetSourceColumnWidth(val widthClass: ThreadWidthClassV2) : WorkbenchAction

    data object ToggleRail : WorkbenchAction

    data object ToggleSourceColumn : WorkbenchAction

    data class SelectSource(val sourceId: String) : WorkbenchAction

    data object OpenSearch : WorkbenchAction

    data class UpdateSearchQuery(val query: String) : WorkbenchAction

    data class SetSearchAllSources(val allSources: Boolean) : WorkbenchAction

    data object CloseSearch : WorkbenchAction

    data object OpenPalette : WorkbenchAction

    data class UpdatePaletteQuery(val query: String) : WorkbenchAction

    data object ClosePalette : WorkbenchAction

    /** `?` opens the shortcut reference (the same table the shell dispatches). */
    data object OpenShortcutHelp : WorkbenchAction

    data object CloseShortcutHelp : WorkbenchAction

    /** Breadcrumb up-navigation: pop the stack down to the clicked segment. */
    data class NavigateBreadcrumb(val index: Int) : WorkbenchAction
}

/**
 * The single reducer for shell navigation. Pure: no coroutines, no Compose state.
 *
 * [widthClass] only affects platform back rules (phone root → Home; desktop root
 * is a no-op). Overlay ladder order follows spec §7.7: palette, then search
 * (clear query before closing), then stack, then the phone tab convention.
 */
fun reduceWorkbenchNav(
    state: WorkbenchNavState,
    action: WorkbenchAction,
    widthClass: ThreadWidthClassV2 = ThreadWidthClassV2.Desktop,
): WorkbenchNavState = when (action) {
    is WorkbenchAction.SelectDestination -> state.copy(
        destination = action.destination,
        palette = null,
        search = null,
        shortcutHelpOpen = false,
    )

    is WorkbenchAction.OpenRoute -> openRoute(state, action.route, action.destination ?: state.destination)
    is WorkbenchAction.DeepLink -> openRoute(
        state = state,
        route = action.route,
        destination = action.destination,
        replaceStack = action.replaceStack,
    )

    WorkbenchAction.Back -> back(state, widthClass)
    WorkbenchAction.Forward -> forward(state)
    is WorkbenchAction.SelectItem -> state.copy(
        selection = state.selection + (state.destination to action.itemKey),
    )

    is WorkbenchAction.RestoreScroll -> state.copy(
        scroll = state.scroll + (action.routeKey to action.anchor),
    )

    is WorkbenchAction.SetListWidth -> state.copy(
        panes = state.panes.withListWidth(action.widthClass, action.width),
    )

    is WorkbenchAction.ResetListWidth -> state.copy(
        panes = state.panes.resetListWidth(action.widthClass),
    )

    is WorkbenchAction.SetReadingVisible -> state.copy(
        panes = state.panes.copy(readingVisible = action.visible),
        // Hiding the pane that holds the keyboard would leave the focus indicator
        // over a pane that is not composed; park it on the list instead.
        focusedPane = if (action.visible) state.focusedPane else WorkbenchPaneFocusV2.List,
        paneFocusRequest = if (action.visible) state.paneFocusRequest else state.paneFocusRequest + 1,
    )

    WorkbenchAction.TogglePaneFocus -> state.copy(
        focusedPane = state.focusedPane.toggled(),
        paneFocusRequest = state.paneFocusRequest + 1,
    )

    is WorkbenchAction.ObservePaneFocus -> if (state.focusedPane == action.pane) {
        state
    } else {
        // No token bump: renaming the owner must not move the focus that just arrived.
        state.copy(focusedPane = action.pane)
    }

    is WorkbenchAction.SetSourceColumnWidth -> state.copy(
        panes = state.panes.withSourceColumnWidth(action.widthClass, action.width),
    )

    is WorkbenchAction.ResetSourceColumnWidth -> state.copy(
        panes = state.panes.resetSourceColumnWidth(action.widthClass),
    )

    WorkbenchAction.ToggleRail -> state.copy(
        panes = state.panes.copy(railExpanded = !state.panes.railExpanded),
    )

    WorkbenchAction.ToggleSourceColumn -> state.copy(
        panes = state.panes.copy(sourceColumnVisible = !state.panes.sourceColumnVisible),
    )

    is WorkbenchAction.SelectSource -> state.copy(sourceId = action.sourceId)

    WorkbenchAction.OpenSearch -> state.copy(
        search = WorkbenchSearchState(destination = state.destination),
        palette = null,
    )

    is WorkbenchAction.UpdateSearchQuery -> state.search?.let { search ->
        state.copy(search = search.copy(query = action.query))
    } ?: state

    is WorkbenchAction.SetSearchAllSources -> state.search?.let { search ->
        state.copy(search = search.copy(allSources = action.allSources))
    } ?: state

    WorkbenchAction.CloseSearch -> state.copy(search = null)

    WorkbenchAction.OpenPalette -> state.copy(
        palette = WorkbenchPaletteState(),
        search = null,
    )

    is WorkbenchAction.UpdatePaletteQuery -> state.palette?.let { palette ->
        state.copy(palette = palette.copy(query = action.query))
    } ?: state

    WorkbenchAction.ClosePalette -> state.copy(palette = null)

    WorkbenchAction.OpenShortcutHelp -> state.copy(
        shortcutHelpOpen = true,
        palette = null,
    )

    WorkbenchAction.CloseShortcutHelp -> state.copy(shortcutHelpOpen = false)

    is WorkbenchAction.NavigateBreadcrumb -> navigateBreadcrumb(state, action.index)
}

private fun openRoute(
    state: WorkbenchNavState,
    route: WorkbenchRoute,
    destination: WorkbenchDestination,
    replaceStack: Boolean = false,
): WorkbenchNavState {
    val stack = state.stackFor(destination)
    val nextStack = when {
        replaceStack -> {
            val root = WorkbenchRoutes.root(destination)
            if (route.key == root.key) listOf(root) else listOf(root, route)
        }

        stack.last().key == route.key -> stack
        else -> stack + route
    }
    return state
        .withStack(destination, nextStack)
        .copy(
            destination = destination,
            forwardStacks = state.forwardStacks - destination,
            palette = null,
            search = null,
            shortcutHelpOpen = false,
        )
}

private fun back(state: WorkbenchNavState, widthClass: ThreadWidthClassV2): WorkbenchNavState {
    // Topmost overlay first: the help sheet is opened above whatever else is showing.
    if (state.shortcutHelpOpen) return state.copy(shortcutHelpOpen = false)
    if (state.palette != null) return state.copy(palette = null)
    state.search?.let { search ->
        return if (search.query.isNotEmpty()) {
            state.copy(search = search.copy(query = ""))
        } else {
            state.copy(search = null)
        }
    }
    val stack = state.currentStack
    if (stack.size > 1) {
        val popped = stack.last()
        return state
            .withStack(state.destination, stack.dropLast(1))
            .copy(forwardStacks = state.forwardStacks + (
                state.destination to state.forwardStacks[state.destination].orEmpty() + popped
                ))
    }
    // "Back" from a destination root: phone follows the tab convention, desktop is a no-op.
    if (widthClass == ThreadWidthClassV2.Phone && state.destination != WorkbenchDestination.Home) {
        return state.copy(destination = WorkbenchDestination.Home)
    }
    return state
}

private fun forward(state: WorkbenchNavState): WorkbenchNavState {
    val forwardStack = state.forwardStacks[state.destination].orEmpty()
    if (forwardStack.isEmpty()) return state
    val route = forwardStack.last()
    return state
        .withStack(state.destination, state.currentStack + route)
        .copy(
            forwardStacks = state.forwardStacks + (
                state.destination to forwardStack.dropLast(1)
                ),
        )
}

private fun navigateBreadcrumb(state: WorkbenchNavState, index: Int): WorkbenchNavState {
    if (index < 0) return state
    val stack = state.currentStack
    val targetSize = (index + 1).coerceIn(1, stack.size)
    if (targetSize >= stack.size) return state
    val removed = stack.drop(targetSize)
    return state
        .withStack(state.destination, stack.take(targetSize))
        .copy(
            forwardStacks = state.forwardStacks + (
                state.destination to state.forwardStacks[state.destination].orEmpty() +
                    removed.reversed()
                ),
        )
}
