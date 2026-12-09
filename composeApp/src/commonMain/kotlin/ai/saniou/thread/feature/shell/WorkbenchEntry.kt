package ai.saniou.thread.feature.shell

import ai.saniou.coreui.platform.AppEntry
import ai.saniou.coreui.platform.AppEntrySource
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.content.LinkResolution
import ai.saniou.thread.domain.repository.ContentLinkRepository
import kotlinx.coroutines.CancellationException

/**
 * Where one [AppEntry] lands in the shell.
 *
 * [Navigate.destination] is `null` for a route that lives inside the current
 * destination (Settings); every other target names the destination stack the
 * route is pushed onto.
 */
internal sealed interface WorkbenchEntryTarget {
    data class Navigate(
        val route: WorkbenchRoute,
        val destination: WorkbenchDestination?,
        /** Real source named by the link; the shell selects it before navigating. */
        val sourceId: String? = null,
    ) : WorkbenchEntryTarget

    data class External(val url: String) : WorkbenchEntryTarget

    /** Open [url] in the in-app browser destination instead of the OS handler. */
    data class OpenInBrowser(val url: String) : WorkbenchEntryTarget

    data class Ignored(val reason: String) : WorkbenchEntryTarget
}

/** Parse result of one entry before any repository read. */
internal sealed interface WorkbenchEntryIntent {
    data class Navigate(
        val route: WorkbenchRoute,
        val destination: WorkbenchDestination?,
        val sourceId: String? = null,
    ) : WorkbenchEntryIntent

    /** http(s): only [ContentLinkRepository] can say whether it is local content. */
    data class Resolve(val url: String) : WorkbenchEntryIntent

    /**
     * An explicit request to show a page in the app's own browser.
     *
     * Only `thread://browser?url=…` produces this: an ordinary http(s) link must
     * first be classified by the link repository and the user's link policy, which
     * is exactly what [Resolve] does. Keeping the two apart means a browser link
     * never silently becomes a local route.
     */
    data class OpenInBrowser(val url: String) : WorkbenchEntryIntent

    data class Unsupported(val reason: String) : WorkbenchEntryIntent
}

/**
 * The one parser for every entry URL.
 *
 * `thread://` destinations are handled here without touching the database, so a
 * notification click still works while the graph or the source catalog is
 * loading. `thread://forum|reader|social` links keep the ids the URL carries —
 * no id is ever invented. http(s) links are only classified here; [resolve]
 * decides whether they address local content or belong in the browser.
 */
internal object WorkbenchDeepLink {
    private const val SchemePrefix = "thread://"

    /** Reader articles are addressed without a forum source; the shell uses one namespace. */
    private const val ReaderSourceId = "feed"

    fun parse(rawUrl: String): WorkbenchEntryIntent {
        val url = rawUrl.trim()
        if (url.isEmpty()) return WorkbenchEntryIntent.Unsupported("链接为空")
        if (url.isHttpUrl()) return WorkbenchEntryIntent.Resolve(url)
        if (!url.startsWith(SchemePrefix, ignoreCase = true)) {
            return WorkbenchEntryIntent.Unsupported("不支持的链接协议")
        }
        val path = url.substring(SchemePrefix.length)
            .substringBefore('?')
            .substringBefore('#')
            .trim('/')
        if (path.isBlank()) return WorkbenchEntryIntent.Unsupported("Thread 链接缺少目标")
        val segments = path.split('/').filter { it.isNotBlank() }
        val host = segments.first().lowercase()
        val arguments = segments.drop(1)
        // `thread://library?tab=history` is the spec §4.7 spelling; the path form
        // `thread://library/history` stays supported so both notification payloads
        // and hand-written links resolve to the same tab.
        val tabParameter = url.queryParameter("tab")
        return when (host) {
            "home" -> destination(WorkbenchDestination.Home)
            "channels" -> destination(WorkbenchDestination.Channels)
            "feed" -> destination(WorkbenchDestination.Feed)
            "library" -> libraryIntent(arguments.firstOrNull() ?: tabParameter)
            "inbox" -> destination(WorkbenchDestination.Inbox)
            // Library tab aliases: History and 稍后读 are surfaces inside the
            // Library destination (spec §6.8), so the deep link names the tab
            // without inventing a sixth primary destination.
            "history" -> librarySection(WorkbenchRoutes.history)
            "read-later", "readlater" -> librarySection(WorkbenchRoutes.readLater)
            "settings" -> WorkbenchEntryIntent.Navigate(
                route = WorkbenchRoutes.settings,
                destination = null,
            )

            "chat" -> {
                val channelId = arguments.firstOrNull()
                if (channelId == null) {
                    destination(WorkbenchDestination.Chat)
                } else {
                    WorkbenchEntryIntent.Navigate(
                        route = WorkbenchRoutes.chat(channelId),
                        destination = WorkbenchDestination.Chat,
                    )
                }
            }

            "forum" -> {
                val sourceId = arguments.getOrNull(0)
                val topicId = arguments.getOrNull(1)
                if (sourceId == null || topicId == null) {
                    WorkbenchEntryIntent.Unsupported("帖子链接缺少来源或帖子 ID")
                } else {
                    WorkbenchEntryIntent.Navigate(
                        route = WorkbenchRoutes.thread(sourceId, topicId),
                        destination = WorkbenchDestination.Channels,
                        sourceId = sourceId,
                    )
                }
            }

            "reader" -> {
                val articleId = arguments.firstOrNull()
                if (articleId == null) {
                    WorkbenchEntryIntent.Unsupported("文章链接缺少文章 ID")
                } else {
                    WorkbenchEntryIntent.Navigate(
                        route = WorkbenchRoutes.article(ReaderSourceId, articleId),
                        destination = WorkbenchDestination.Library,
                    )
                }
            }

            // `thread://channel/{source}/{channel}` — the same route the channel
            // browser pushes, so a link and an in-app click land identically.
            "channel" -> pairIntent(arguments) { sourceId, channelId ->
                WorkbenchEntryIntent.Navigate(
                    route = WorkbenchRoutes.channel(sourceId, channelId),
                    destination = WorkbenchDestination.Channels,
                    sourceId = sourceId,
                )
            } ?: WorkbenchEntryIntent.Unsupported("板块链接缺少来源或板块 ID")

            "topic-hub" -> pairIntent(arguments) { sourceId, topicId ->
                WorkbenchEntryIntent.Navigate(
                    route = WorkbenchRoutes.topicHub(sourceId, topicId),
                    destination = WorkbenchDestination.Channels,
                    sourceId = sourceId,
                )
            } ?: WorkbenchEntryIntent.Unsupported("主题链接缺少来源或主题 ID")

            "user" -> pairIntent(arguments) { sourceId, userId ->
                WorkbenchEntryIntent.Navigate(
                    route = WorkbenchRoutes.user(sourceId, userId),
                    destination = WorkbenchDestination.Channels,
                    sourceId = sourceId,
                )
            } ?: WorkbenchEntryIntent.Unsupported("用户链接缺少来源或用户 ID")

            // Search carries its query as `?q=`, not as a path segment: a query can
            // contain slashes and must not be split into route arguments.
            "search" -> WorkbenchEntryIntent.Navigate(
                route = WorkbenchRoutes.search(url.queryParameter("q")),
                destination = WorkbenchDestination.Home,
            )

            "compose" -> WorkbenchEntryIntent.Navigate(
                route = WorkbenchRoutes.compose(arguments.firstOrNull()),
                destination = WorkbenchDestination.Home,
            )

            // The in-app browser takes its address as `?url=`, so the browser route
            // never has to be reachable through an ambiguous path form.
            "browser" -> url.queryParameter("url")
                ?.takeIf { it.isHttpUrl() }
                ?.let { target -> WorkbenchEntryIntent.OpenInBrowser(target) }
                ?: WorkbenchEntryIntent.Unsupported("浏览器链接缺少有效的 http(s) 地址")

            "social" -> socialIntent(arguments)
            else -> WorkbenchEntryIntent.Unsupported("未知的 Thread 链接：$host")
        }
    }

    /** `{source}/{id}` hosts share one shape; a short link is reported, not guessed. */
    private inline fun pairIntent(
        arguments: List<String>,
        build: (sourceId: String, id: String) -> WorkbenchEntryIntent,
    ): WorkbenchEntryIntent? {
        val sourceId = arguments.getOrNull(0) ?: return null
        val id = arguments.getOrNull(1) ?: return null
        return build(sourceId, id)
    }

    /**
     * `thread://social` opens the social timeline, `thread://social/{source}/{post}`
     * opens that post's detail. Anything in between is malformed and reported, not
     * guessed into a route with a missing id.
     */
    private fun socialIntent(arguments: List<String>): WorkbenchEntryIntent = when (arguments.size) {
        0 -> WorkbenchEntryIntent.Navigate(
            route = WorkbenchRoutes.social,
            destination = WorkbenchDestination.Feed,
        )

        2 -> WorkbenchEntryIntent.Navigate(
            route = WorkbenchRoutes.socialPost(arguments[0], arguments[1]),
            destination = WorkbenchDestination.Feed,
        )

        else -> WorkbenchEntryIntent.Unsupported("社交链接缺少来源或动态 ID")
    }

    /** `thread://library` opens 收藏; `thread://library/{tab}` or `?tab=` opens that tab. */
    private fun libraryIntent(tabArgument: String?): WorkbenchEntryIntent =
        when (val tab = tabArgument?.lowercase()) {
            null, "saved" -> destination(WorkbenchDestination.Library)
            "history" -> librarySection(WorkbenchRoutes.history)
            "read-later", "readlater" -> librarySection(WorkbenchRoutes.readLater)
            else -> WorkbenchEntryIntent.Unsupported("未知的资料库分页：$tab")
        }

    private fun librarySection(route: WorkbenchRoute): WorkbenchEntryIntent =
        WorkbenchEntryIntent.Navigate(
            route = route,
            destination = WorkbenchDestination.Library,
        )

    private fun destination(destination: WorkbenchDestination): WorkbenchEntryIntent =
        WorkbenchEntryIntent.Navigate(
            route = WorkbenchRoutes.root(destination),
            destination = destination,
        )

    /**
     * Reads one query parameter without pulling in a URL parser: entry links are
     * a fixed, short grammar and the value is only ever compared to a literal.
     */
    private fun String.queryParameter(name: String): String? {
        val query = substringAfter('?', missingDelimiterValue = "").substringBefore('#')
        if (query.isEmpty()) return null
        return query.split('&')
            .firstOrNull { it.substringBefore('=').equals(name, ignoreCase = true) }
            ?.substringAfter('=', missingDelimiterValue = "")
            // Percent-decoded: `?url=https%3A%2F%2F…` and `?q=a%2Fb` are the two
            // real callers, and both must arrive as the text the user meant.
            ?.let(::percentDecode)
            ?.takeIf { it.isNotBlank() }
    }
}

/**
 * Resolves one entry to a shell target.
 *
 * A file-import entry carries file *contents*, not a URL; the shell has no
 * import surface yet, so it is ignored with a visible reason instead of feeding
 * document text into the URL parser.
 */
internal suspend fun resolveWorkbenchEntry(
    entry: AppEntry,
    contentLinks: ContentLinkRepository?,
): WorkbenchEntryTarget {
    if (entry.source == AppEntrySource.FILE_IMPORT) {
        return WorkbenchEntryTarget.Ignored("文件导入尚未支持")
    }
    return resolveWorkbenchUrl(entry.url, contentLinks)
}

/** Parses [url] and, for http(s), asks the real link repository where it belongs. */
internal suspend fun resolveWorkbenchUrl(
    url: String,
    contentLinks: ContentLinkRepository?,
): WorkbenchEntryTarget = when (val intent = WorkbenchDeepLink.parse(url)) {
    is WorkbenchEntryIntent.Navigate -> WorkbenchEntryTarget.Navigate(
        route = intent.route,
        destination = intent.destination,
        sourceId = intent.sourceId,
    )

    is WorkbenchEntryIntent.Unsupported -> WorkbenchEntryTarget.Ignored(intent.reason)

    is WorkbenchEntryIntent.OpenInBrowser -> WorkbenchEntryTarget.OpenInBrowser(intent.url)

    is WorkbenchEntryIntent.Resolve -> {
        val links = contentLinks
            ?: return WorkbenchEntryTarget.Ignored("内容链接解析不可用")
        val resolution = try {
            links.resolveUrl(intent.url)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Throwable) {
            return WorkbenchEntryTarget.Ignored(failure.message ?: "内容链接解析失败")
        }
        resolution.toEntryTarget()
    }
}

private fun LinkResolution.toEntryTarget(): WorkbenchEntryTarget = when (this) {
    is LinkResolution.External -> WorkbenchEntryTarget.External(url)
    is LinkResolution.Unsupported -> WorkbenchEntryTarget.Ignored(reason)
    is LinkResolution.Internal -> reference.toEntryTarget()
}

private fun ContentReference.toEntryTarget(): WorkbenchEntryTarget = when (kind) {
    ContentReferenceKind.TOPIC -> forumTarget(id, id)
    ContentReferenceKind.COMMENT -> {
        val parentTopicId = parentId?.takeIf { it.isNotBlank() }
        if (parentTopicId == null) {
            WorkbenchEntryTarget.Ignored("评论引用缺少帖子 ID")
        } else {
            forumTarget(parentTopicId, id)
        }
    }

    ContentReferenceKind.ARTICLE -> WorkbenchEntryTarget.Navigate(
        route = WorkbenchRoutes.article(
            sourceId = sourceId?.takeIf { it.isNotBlank() } ?: "feed",
            articleId = id,
        ),
        destination = WorkbenchDestination.Library,
    )

    // A social post is local content once the link table resolved it: open the
    // reading pane. Without a source there is no post to address, so the stored
    // canonical URL (or an honest no-op) is the only real destination left.
    ContentReferenceKind.SOCIAL_POST -> {
        val socialSourceId = sourceId?.takeIf { it.isNotBlank() }
        val socialUrl = canonicalUrl?.takeIf { it.isHttpUrl() }
        when {
            socialSourceId != null -> WorkbenchEntryTarget.Navigate(
                route = WorkbenchRoutes.socialPost(socialSourceId, id, socialUrl),
                destination = WorkbenchDestination.Feed,
            )

            socialUrl != null -> WorkbenchEntryTarget.External(socialUrl)
            else -> WorkbenchEntryTarget.Ignored("社交动态缺少来源 ID")
        }
    }

    ContentReferenceKind.EXTERNAL_URL -> {
        val target = canonicalUrl ?: id
        if (target.isHttpUrl()) {
            WorkbenchEntryTarget.External(target)
        } else {
            WorkbenchEntryTarget.Ignored("外部链接协议不受支持")
        }
    }
}

/**
 * One forum route for a topic, or its comment's parent topic. `topicId` is the id
 * the reference or URL carries — never a fallback synthesized from another id.
 */
private fun ContentReference.forumTarget(
    topicId: String,
    referenceId: String,
): WorkbenchEntryTarget {
    val forumSourceId = sourceId?.takeIf { it.isNotBlank() }
        ?: return WorkbenchEntryTarget.Ignored(
            "引用 $referenceId 缺少来源 ID",
        )
    return WorkbenchEntryTarget.Navigate(
        route = WorkbenchRoutes.thread(forumSourceId, topicId),
        destination = WorkbenchDestination.Channels,
        sourceId = forumSourceId,
    )
}

private fun String.isHttpUrl(): Boolean =
    startsWith("https://", ignoreCase = true) || startsWith("http://", ignoreCase = true)

/**
 * Decodes `%XX` escapes in a query value.
 *
 * UTF-8 aware (consecutive escapes are collected into one byte buffer so a
 * multi-byte character decodes correctly), `+` becomes a space, and a malformed
 * escape is left as literal text instead of throwing: a hand-typed link must not
 * take the entry router down.
 */
private fun percentDecode(value: String): String {
    if ('%' !in value && '+' !in value) return value
    val builder = StringBuilder(value.length)
    val pending = ArrayList<Byte>(4)
    fun flush() {
        if (pending.isEmpty()) return
        builder.append(pending.toByteArray().decodeToString())
        pending.clear()
    }
    var index = 0
    while (index < value.length) {
        val char = value[index]
        if (char == '%' && index + 3 <= value.length) {
            val hex = value.substring(index + 1, index + 3)
            // Only two hex digits are an escape; `%zz` and `%` stay literal.
            if (hex.all { it.isHexDigit() }) {
                pending.add(hex.toInt(16).toByte())
                index += 3
                continue
            }
        }
        flush()
        builder.append(if (char == '+') ' ' else char)
        index += 1
    }
    flush()
    return builder.toString()
}

private fun Char.isHexDigit(): Boolean =
    this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
