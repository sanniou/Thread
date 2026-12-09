package ai.saniou.thread.feature.shell

import ai.saniou.coreui.components.theme.ThreadWidthClass
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Narrow, versioned JSON codec for the part of [WorkbenchNavState] that survives
 * a restart.
 *
 * Persisted: the selected destination, every destination's route stack, the
 * selected source and the pane geometry (list and source-column widths per
 * width class, rail and source-column visibility).
 *
 * Deliberately **not** persisted, because restoring any of them would resurrect
 * state the user never asked to see again:
 * - the search overlay and its query (also the `search` route's `q` argument),
 * - the command palette and its query,
 * - the composer route (the editor's unsaved text is page state, not nav state),
 * - forward stacks, list-row selection and scroll anchors,
 * - which pane owned the keyboard (`` ` ``): a restart starts on the list, exactly
 *   like a frame title would.
 *
 * Decoding is total: an absent, corrupt or unknown-version document yields
 * [WorkbenchNavState] defaults. A destination stack is only restored as the
 * longest prefix of routable entries that starts at that destination's root, so
 * a stale/missing argument drops the route and everything below it instead of
 * rebuilding a page that cannot be addressed.
 */
object WorkbenchNavCodec {
    const val Version: Int = 1

    /** Upper bound on a restored stack; a longer persisted stack is truncated. */
    const val MaxStackDepth: Int = 16

    private const val KeyVersion = "version"
    private const val KeyDestination = "destination"
    private const val KeySourceId = "sourceId"
    private const val KeyStacks = "stacks"
    private const val KeyPanes = "panes"
    private const val KeyRouteName = "name"
    private const val KeyRouteArguments = "arguments"
    private const val KeyListWidths = "listWidths"
    private const val KeySourceColumnWidths = "sourceColumnWidths"
    private const val KeyRailExpanded = "railExpanded"
    private const val KeySourceColumnVisible = "sourceColumnVisible"

    private const val ArgSource = "source"
    private const val ArgChannel = "channel"
    private const val ArgThread = "thread"
    private const val ArgTopic = "topic"
    private const val ArgTopicName = "name"
    private const val ArgArticle = "article"
    private const val ArgUser = "user"
    private const val ArgPost = "post"
    private const val ArgLink = "link"
    private const val ArgApp = "app"
    private const val ArgProduct = "product"
    private const val ArgUrl = "url"

    /**
     * Route name → the only arguments that may be restored for it. A name that is
     * missing here is not restorable at all.
     */
    private val restorableArguments: Map<String, Set<String>> = mapOf(
        WorkbenchRoutes.Channel to setOf(ArgSource, ArgChannel),
        WorkbenchRoutes.Thread to setOf(ArgSource, ArgThread, WorkbenchRoutes.PM_ARG),
        WorkbenchRoutes.TopicHub to setOf(ArgSource, ArgTopic, ArgTopicName),
        WorkbenchRoutes.Article to setOf(ArgSource, ArgArticle),
        WorkbenchRoutes.User to setOf(ArgSource, ArgUser),
        WorkbenchRoutes.Chat to setOf(ArgChannel),
        WorkbenchRoutes.SocialPost to setOf(ArgSource, ArgPost, ArgLink),
        WorkbenchRoutes.MiniApp to setOf(ArgSource, ArgApp),
        // 商城：列表只需要 source，详情还需要商品 id。两者都可恢复，因为 id 来自
        // 服务端返回的行，不来自用户输入。
        WorkbenchRoutes.Store to setOf(ArgSource),
        WorkbenchRoutes.StoreProduct to setOf(ArgSource, ArgProduct),
        // The browser route is restorable: its only argument is the address, which
        // is validated on construction (`BrowserState` requires http(s)).
        WorkbenchRoutes.Browser to setOf(ArgUrl),
    )

    /** Argument-free routes: destination roots plus the single-pane reader/settings pages. */
    private val statelessRoutes: Set<String> = setOf(
        WorkbenchRoutes.Home,
        WorkbenchRoutes.Channels,
        WorkbenchRoutes.Feed,
        WorkbenchRoutes.Library,
        // Library tab routes: no arguments, so restoring them is always safe.
        WorkbenchRoutes.History,
        WorkbenchRoutes.ReadLater,
        WorkbenchRoutes.Inbox,
        WorkbenchRoutes.Reader,
        WorkbenchRoutes.Settings,
        WorkbenchRoutes.Social,
        WorkbenchRoutes.MiniApps,
    )

    private val requiredArguments: Map<String, List<String>> = mapOf(
        WorkbenchRoutes.Channel to listOf(ArgSource, ArgChannel),
        WorkbenchRoutes.Thread to listOf(ArgSource, ArgThread),
        WorkbenchRoutes.TopicHub to listOf(ArgSource, ArgTopic),
        WorkbenchRoutes.Article to listOf(ArgSource, ArgArticle),
        WorkbenchRoutes.User to listOf(ArgSource, ArgUser),
        WorkbenchRoutes.SocialPost to listOf(ArgSource, ArgPost),
        WorkbenchRoutes.MiniApp to listOf(ArgSource, ArgApp),
        WorkbenchRoutes.StoreProduct to listOf(ArgSource, ArgProduct),
        WorkbenchRoutes.Browser to listOf(ArgUrl),
    )

    fun encode(state: WorkbenchNavState): String = buildJsonObject {
        put(KeyVersion, Version)
        put(KeyDestination, state.destination.id)
        put(KeySourceId, state.sourceId)
        put(KeyStacks, buildJsonObject {
            state.stacks.forEach { (destination, stack) ->
                put(destination.id, buildJsonArray {
                    stack.take(MaxStackDepth).forEach { route -> add(encodeRoute(route)) }
                })
            }
        })
        put(KeyPanes, buildJsonObject {
            put(KeyListWidths, buildJsonObject {
                state.panes.listWidths.forEach { (widthClass, width) ->
                    put(widthClass.name, JsonPrimitive(width.value))
                }
            })
            put(KeySourceColumnWidths, buildJsonObject {
                state.panes.sourceColumnWidths.forEach { (widthClass, width) ->
                    put(widthClass.name, JsonPrimitive(width.value))
                }
            })
            put(KeyRailExpanded, state.panes.railExpanded)
            put(KeySourceColumnVisible, state.panes.sourceColumnVisible)
        })
    }.toString()

    fun decode(raw: String?): WorkbenchNavState {
        val defaults = WorkbenchNavState()
        if (raw.isNullOrBlank()) return defaults
        val root = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return defaults
        if (root[KeyVersion]?.intValue() != Version) return defaults
        val stacks = root[KeyStacks]?.objectOrNull() ?: return defaults
        return WorkbenchNavState(
            destination = WorkbenchDestination.fromId(root[KeyDestination]?.stringOrNull()),
            stacks = decodeStacks(stacks),
            sourceId = root[KeySourceId]?.stringOrNull()?.trim().orEmpty(),
            panes = decodePanes(root[KeyPanes]?.objectOrNull()),
        )
    }

    private fun encodeRoute(route: WorkbenchRoute): JsonObject = buildJsonObject {
        put(KeyRouteName, route.name)
        if (route.arguments.isNotEmpty()) {
            put(KeyRouteArguments, buildJsonObject {
                route.arguments.toSortedMap().forEach { (key, value) -> put(key, value) }
            })
        }
    }

    private fun decodeStacks(stacks: JsonObject): Map<WorkbenchDestination, List<WorkbenchRoute>> {
        val fallback = WorkbenchNavState.defaultStacks()
        return WorkbenchDestination.entries.associateWith { destination ->
            val restored = stacks[destination.id]?.arrayOrNull()
                ?.let { decodeStack(destination, it) }
            restored ?: fallback.getValue(destination)
        }
    }

    /**
     * Longest restorable prefix of [entries] that begins at [destination]'s root.
     * Returns null when nothing usable was persisted, so the caller keeps the root.
     */
    private fun decodeStack(
        destination: WorkbenchDestination,
        entries: JsonArray,
    ): List<WorkbenchRoute>? {
        val root = WorkbenchRoutes.root(destination)
        val stack = mutableListOf<WorkbenchRoute>()
        for (element in entries.take(MaxStackDepth)) {
            val route = decodeRoute(element) ?: break
            if (stack.isEmpty() && route.key != root.key) break
            stack += route
        }
        if (stack.isEmpty() || stack.first().key != root.key) return null
        return stack
    }

    private fun decodeRoute(element: JsonElement): WorkbenchRoute? {
        val route = element.objectOrNull() ?: return null
        val name = route[KeyRouteName]?.stringOrNull()?.trim().orEmpty()
        if (name.isEmpty()) return null
        val allowed = restorableArguments[name]
            ?: if (name in statelessRoutes) emptySet() else return null
        val arguments = mutableMapOf<String, String>()
        route[KeyRouteArguments]?.objectOrNull()?.forEach { (key, value) ->
            if (key !in allowed) return@forEach
            val text = value.stringOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) arguments[key] = text
        }
        val required = requiredArguments[name].orEmpty()
        if (required.any { arguments[it].isNullOrEmpty() }) return null
        // The browser route only ever holds an http(s) address. A corrupted document
        // must not restore a `javascript:`/`file:` page into the reading pane.
        if (name == WorkbenchRoutes.Browser &&
            !ai.saniou.thread.feature.links.isHttpUrl(arguments[ArgUrl].orEmpty())
        ) {
            return null
        }
        return runCatching { WorkbenchRoute(name, arguments) }.getOrNull()
    }

    private fun decodePanes(panes: JsonObject?): WorkbenchPaneState {
        if (panes == null) return WorkbenchPaneState()
        var state = WorkbenchPaneState()
        decodeWidthMap(panes[KeyListWidths]).forEach { (widthClass, width) ->
            // `withListWidth` clamps to MinListWidth..MaxListWidth, so a corrupted
            // width cannot produce an unusable split ratio.
            state = state.withListWidth(widthClass, width)
        }
        decodeWidthMap(panes[KeySourceColumnWidths]).forEach { (widthClass, width) ->
            state = state.withSourceColumnWidth(widthClass, width)
        }
        return state.copy(
            railExpanded = panes[KeyRailExpanded]?.boolOrNull() ?: state.railExpanded,
            sourceColumnVisible = panes[KeySourceColumnVisible]?.boolOrNull()
                ?: state.sourceColumnVisible,
        )
    }

    /** Valid width entries only: a known width class with a finite, positive dp value. */
    private fun decodeWidthMap(element: JsonElement?): List<Pair<ThreadWidthClass, Dp>> = buildList {
        element?.objectOrNull()?.forEach { (name, value) ->
            val widthClass = ThreadWidthClass.entries.firstOrNull { it.name == name } ?: return@forEach
            val width = value.doubleValue() ?: return@forEach
            if (!width.isFinite() || width <= 0.0) return@forEach
            add(widthClass to width.toFloat().dp)
        }
    }

    private fun JsonElement?.stringOrNull(): String? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull || !primitive.isString) return null
        return primitive.content
    }

    private fun JsonElement?.intValue(): Int? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.intOrNull

    private fun JsonElement?.doubleValue(): Double? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.doubleOrNull

    private fun JsonElement?.boolOrNull(): Boolean? =
        (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.let {
            when (it.content) {
                "true" -> true
                "false" -> false
                else -> null
            }
        }

    private fun JsonElement?.objectOrNull(): JsonObject? =
        runCatching { this?.jsonObject }.getOrNull()

    private fun JsonElement?.arrayOrNull(): JsonArray? =
        runCatching { this?.jsonArray }.getOrNull()
}
