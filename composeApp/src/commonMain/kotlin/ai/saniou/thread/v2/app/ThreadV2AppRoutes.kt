package ai.saniou.thread.v2.app

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadToastHostState
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.workspace.WorkspaceDestination
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.v2.SocialPostScreenV2
import ai.saniou.thread.v2.ThreadScreenV2
import ai.saniou.thread.v2.article.ArticleDependenciesV2
import ai.saniou.thread.v2.article.ArticleScreenV2
import ai.saniou.thread.v2.article.ArticleStateV2
import ai.saniou.thread.v2.article.ArticleSummaryV2
import ai.saniou.thread.v2.chat.ChatConversationDependenciesV2
import ai.saniou.thread.v2.chat.ChatConversationScreenV2
import ai.saniou.thread.v2.chat.ChatPortsV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.home.WorkbenchActivityItem
import ai.saniou.thread.v2.inbox.InboxDependenciesV2
import ai.saniou.thread.v2.inbox.InboxEventV2
import ai.saniou.thread.v2.inbox.InboxItemV2
import ai.saniou.thread.v2.inbox.InboxPageV2
import ai.saniou.thread.v2.inbox.InboxStoreV2
import ai.saniou.thread.v2.library.LibraryDependenciesV2
import ai.saniou.thread.v2.library.LibraryStateV2
import ai.saniou.thread.v2.library.LibraryItemV2
import ai.saniou.thread.v2.library.LibraryPageV2
import ai.saniou.thread.v2.library.LibraryStoreV2
import ai.saniou.thread.v2.profile.ProfileDependenciesV2
import ai.saniou.thread.v2.profile.ProfileScreenV2
import ai.saniou.thread.v2.shell.WorkbenchAction
import ai.saniou.thread.v2.shell.WorkbenchDestination
import ai.saniou.thread.v2.shell.WorkbenchRefreshEffectV2
import ai.saniou.thread.v2.shell.WorkbenchRoute
import ai.saniou.thread.v2.shell.WorkbenchRoutes
import ai.saniou.thread.v2.social.SocialDependenciesV2
import ai.saniou.thread.v2.social.SocialInteractionBusV2
import ai.saniou.thread.v2.shell.WorkbenchStrings
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadVariantV2
import ai.saniou.thread.v2.topichub.TopicHubDependenciesV2
import ai.saniou.thread.v2.threadInitialStateV2
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * The reading-pane page hosts and the route/pane helpers they share.
 *
 * Every host renders a real page; a route that is not migrated yet renders
 * [V2PendingPage] rather than fake content. The hosts only report ids and
 * callbacks — the route grammar stays in the shell host.
 */

@Composable
internal fun SocialPostRoutePane(
    route: WorkbenchRoute,
    dependencies: SocialDependenciesV2,
    interactionBus: SocialInteractionBusV2,
    onBack: () -> Unit,
) {
    val sourceId = route.arguments["source"].orEmpty()
    val postId = route.arguments["post"].orEmpty()
    SocialPostScreenV2(
        sourceId = sourceId,
        postId = postId,
        dependencies = dependencies,
        link = route.arguments["link"],
        interactionBus = interactionBus,
        onBack = onBack,
    )
}

/** Desktop reading pane for the social timeline: pick a post, nothing else. */
@Composable
internal fun SocialReadingEmpty() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ThreadEmptyState(
            reason = ThreadEmptyReasonV2.NoContent,
            title = "社交",
            body = "从左侧选择一条动态查看详情。",
        )
    }
}

@Composable
internal fun TopicHubRoutePane(
    route: WorkbenchRoute,
    dependencies: TopicHubDependenciesV2,
    onBack: () -> Unit,
) {
    val sourceId = route.arguments["source"].orEmpty()
    val topicId = route.arguments["topic"].orEmpty()
    ai.saniou.thread.v2.TopicHubScreenV2(
        sourceId = sourceId,
        topicId = topicId,
        topicName = route.arguments["name"].orEmpty(),
        dependencies = dependencies,
        onBack = onBack,
    )
}

@Composable
internal fun ThreadRoutePane(
    route: WorkbenchRoute,
    sources: List<ThreadV2Source>,
    dependencies: ThreadDependenciesV2,
    onBack: () -> Unit,
    onOpenAuthor: (sourceId: String, authorId: String) -> Unit,
    /** 相关话题: the host owns the route grammar, the page only reports the topic id. */
    onOpenTopic: (sourceId: String, topicId: String) -> Unit,
    /** 频道: opens the topic's board/category through the shell's channel route. */
    onOpenChannel: (sourceId: String, channelId: String) -> Unit,
) {
    val sourceId = route.arguments["source"].orEmpty()
    val threadId = route.arguments["thread"].orEmpty()
    val privateMessage = route.arguments[WorkbenchRoutes.PM_ARG] == "1"
    val floor = route.arguments[WorkbenchRoutes.FLOOR_ARG]?.toLongOrNull()
    val postId = route.arguments[WorkbenchRoutes.POST_ARG]
    val poOnly = route.arguments[WorkbenchRoutes.PO_ARG] == "1"
    val reverse = route.arguments[WorkbenchRoutes.REVERSE_ARG] == "1"
    val bookmarkId = route.arguments[WorkbenchRoutes.BOOKMARK_ARG]
    val bookmarkFloor = route.arguments[WorkbenchRoutes.BOOKMARK_FLOOR_ARG]?.toLongOrNull()
    val source = sources.firstOrNull { it.id == sourceId }
    val initialState = remember(
        sourceId, threadId, source, privateMessage, floor, postId, poOnly, reverse,
        bookmarkId, bookmarkFloor,
    ) {
        threadInitialStateV2(
            topicId = threadId,
            sourceId = sourceId,
            sourceName = source?.name ?: sourceId,
            accent = source?.accent ?: SourceIdentityTableV2.accentFor(sourceId),
            capabilities = source?.capabilities ?: SourceCapabilities.Default,
            variant = ThreadVariantV2.Discussion,
            privateMessage = privateMessage,
            floor = floor,
            postId = postId,
            poOnly = poOnly,
            reverse = reverse,
            bookmarkId = bookmarkId,
            bookmarkFloor = bookmarkFloor,
        )
    }
    // ThreadScreenV2 keys its store on the topic id only; key the whole pane so the
    // same topic id under a different source still gets a fresh read.
    key(sourceId, threadId, privateMessage) {
        ThreadScreenV2(
            initialState = initialState,
            dependencies = dependencies,
            onBack = onBack,
            onAuthorClick = { authorId -> onOpenAuthor(sourceId, authorId) },
            onOpenTopic = { topicId -> onOpenTopic(sourceId, topicId) },
            onOpenChannel = onOpenChannel,
        )
    }
}

/** Chat conversation route: the page owns its 56dp header, so the shell chrome is hidden. */
@Composable
internal fun ChatConversationRoutePane(
    route: WorkbenchRoute,
    source: ThreadV2Source?,
    dependencies: ChatConversationDependenciesV2,
    onBack: () -> Unit,
) {
    val channelId = route.arguments["channel"].orEmpty()
    if (channelId.isBlank()) {
        V2PendingPage(WorkbenchStrings.Default.chat)
        return
    }
    ChatConversationScreenV2(
        sourceId = source?.id.orEmpty(),
        channelId = channelId,
        dependencies = dependencies,
        sourceName = source?.name.orEmpty(),
        onBack = onBack,
    )
}

/** Profile reading route: the page owns its own 56 header, so the shell chrome is hidden. */
@Composable
internal fun ProfileRoutePane(
    route: WorkbenchRoute,
    dependencies: ProfileDependenciesV2,
    onBack: () -> Unit,
) {
    val sourceId = route.arguments["source"].orEmpty()
    val userId = route.arguments["user"].orEmpty()
    if (sourceId.isBlank() || userId.isBlank()) {
        V2PendingPage(WorkbenchStrings.Default.userProfile)
        return
    }
    key(sourceId, userId) {
        ProfileScreenV2(
            sourceId = sourceId,
            userId = userId,
            dependencies = dependencies,
            onBack = onBack,
        )
    }
}

/** Article reading route: the page owns its own 56 header, so the shell chrome is hidden. */
@Composable
internal fun ArticleRoutePane(
    route: WorkbenchRoute,
    dependencies: ArticleDependenciesV2,
    onBack: () -> Unit,
    onOpenRelated: (ArticleSummaryV2) -> Unit,
) {
    val articleId = route.arguments["article"]
    if (articleId.isNullOrBlank()) {
        V2PendingPage(WorkbenchStrings.Default.readingEmptyTitle)
        return
    }
    key(articleId) {
        ArticleScreenV2(
            initialState = remember(articleId) { ArticleStateV2(articleId = articleId) },
            dependencies = dependencies,
            onBack = onBack,
            onOpenRelated = onOpenRelated,
        )
    }
}

/** Library owns its store so switching destinations keeps filters and scroll semantics. */
@Composable
internal fun LibraryPaneV2(
    dependencies: LibraryDependenciesV2,
    refreshToken: WorkbenchRoute,
    onOpenReader: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, scope) {
        LibraryStoreV2(
            dependencies = dependencies,
            scope = scope,
            // The header only offers cloud sync when the host bound a real
            // subscription set; the initial state carries that fact.
            initialState = LibraryStateV2(syncAvailable = dependencies.syncAvailable),
        )
    }
    LaunchedEffect(store) { store.start() }
    // Returning from an article keeps this pane composed; the route token is the
    // cue to re-read the database so an article unbookmarked in the reader no
    // longer shows a Library row.
    LaunchedEffect(refreshToken) { store.refresh() }
    WorkbenchRefreshEffectV2(store) { store.refresh() }
    val state by store.state.collectAsState()
    LibraryPageV2(
        state = state,
        onEvent = store::dispatch,
        onOpenReader = onOpenReader,
    )
}

/** Inbox pages through the repository; it stops when the pane leaves. */
@Composable
internal fun InboxPaneV2(
    dependencies: InboxDependenciesV2,
    refreshToken: WorkbenchRoute,
    selectedItemId: String?,
    onSelectionConsumed: () -> Unit,
    toastHost: ThreadToastHostState,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, scope) {
        InboxStoreV2(dependencies, scope, toastHost = toastHost)
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    // Reading a notification's content can change its read state elsewhere; the
    // route token re-reads the first page when the pane becomes active again.
    LaunchedEffect(refreshToken) { store.refresh() }
    WorkbenchRefreshEffectV2(store) { store.refresh() }
    val state by store.state.collectAsState()
    // Detail handoff from the quick panel: open the real sheet once the row is in
    // the loaded window, then clear the shell selection so a later visit does not
    // re-open it.
    LaunchedEffect(selectedItemId, state.items) {
        val id = selectedItemId ?: return@LaunchedEffect
        if (state.item(id) != null) {
            store.dispatch(InboxEventV2.ItemClicked(id))
            onSelectionConsumed()
        }
    }
    InboxPageV2(state = state, onEvent = store::dispatch)
}

/**
 * Thread when the bookmark points at a topic, article when it points at a reader
 * article. Note/link/image/media rows have no reading route — null means the
 * detail sheet is the destination instead of a fabricated article id.
 */
internal fun libraryRoute(item: LibraryItemV2): WorkbenchRoute? = when {
    // A floor bookmark names a post inside a topic: the route carries the floor
    // (and the post as a fallback) so the reader lands on it instead of the OP.
    item.topicId != null && item.topicSourceId != null -> WorkbenchRoutes.thread(
        sourceId = item.topicSourceId,
        threadId = item.topicId,
        postId = item.postId,
        floor = item.floor,
        bookmarkId = item.id,
        bookmarkFloor = (item.bookmark as? Bookmark.Quote)?.floor,
    )

    item.articleId != null -> WorkbenchRoutes.article("feed", item.articleId)
    else -> null
}

/**
 * Real destination of an activity row, taken from the repository's own deep link.
 * A draft that the v2 composer cannot restore (TOPIC target) is not offered as
 * openable by [WorkbenchActivityItem.canOpen].
 */
internal fun openActivityDeepLink(
    item: WorkbenchActivityItem,
    dispatch: (WorkbenchAction) -> Unit,
) {
    if (!item.canOpen) return
    val link = item.deepLink ?: return
    val sourceId = link.sourceId
    when (link.destination) {
        WorkspaceDestination.FORUM -> {
            if (sourceId != null) dispatch(WorkbenchAction.SelectSource(sourceId))
            val draftKey = link.draftKey
            if (draftKey != null) {
                dispatch(
                    WorkbenchAction.OpenRoute(
                        WorkbenchRoutes.compose(
                            draftKey.targetId.takeIf {
                                draftKey.targetKind == PostDraftTargetKind.CHANNEL
                            },
                        ),
                    ),
                )
            } else {
                dispatch(WorkbenchAction.SelectDestination(WorkbenchDestination.Channels))
            }
        }

        WorkspaceDestination.READER -> dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.reader))
        WorkspaceDestination.FEED -> dispatch(
            WorkbenchAction.SelectDestination(WorkbenchDestination.Feed),
        )

        WorkspaceDestination.SEARCH -> dispatch(
            WorkbenchAction.OpenRoute(WorkbenchRoutes.search()),
        )

        WorkspaceDestination.BOOKMARKS -> dispatch(
            WorkbenchAction.SelectDestination(WorkbenchDestination.Library),
        )

        WorkspaceDestination.INBOX -> dispatch(
            WorkbenchAction.SelectDestination(WorkbenchDestination.Inbox),
        )

        WorkspaceDestination.HISTORY -> dispatch(
            WorkbenchAction.OpenRoute(
                route = WorkbenchRoutes.history,
                destination = WorkbenchDestination.Library,
            ),
        )

        WorkspaceDestination.ACTIVITY -> dispatch(
            WorkbenchAction.SelectDestination(WorkbenchDestination.Home),
        )

        // v2 has no separate operations screen; source health/actions live in Settings.
        WorkspaceDestination.OPERATIONS,
        WorkspaceDestination.SETTINGS,
        -> dispatch(WorkbenchAction.OpenRoute(WorkbenchRoutes.settings))
    }
}

/** Route from the event's content reference; null means the detail sheet is the target. */
internal fun inboxRoute(item: InboxItemV2): WorkbenchRoute? {
    val reference = item.event.reference
    return when (reference?.kind) {
        ContentReferenceKind.TOPIC ->
            WorkbenchRoutes.thread(reference.sourceId ?: item.sourceId, reference.id)

        ContentReferenceKind.COMMENT -> WorkbenchRoutes.thread(
            reference.sourceId ?: item.sourceId,
            reference.parentId ?: reference.id,
        )

        ContentReferenceKind.ARTICLE ->
            WorkbenchRoutes.article(reference.sourceId ?: item.sourceId, reference.id)

        // No fabricated article id and no source-specific notification page exists
        // in the v2 route grammar: the caller opens the Inbox detail sheet instead.
        else -> null
    }
}

/** Honest route placeholder: no fake rows and no claim that the feature is complete. */
@Composable
internal fun V2PendingPage(title: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ThreadEmptyState(
            reason = ThreadEmptyReasonV2.NoContent,
            title = title,
            body = PendingBody,
        )
    }
}

/** Stable default so `remember(chatPortsFor)` never churns when Chat is not wired. */
internal val EmptyChatPortsFor: (String) -> ChatPortsV2 = { ChatPortsV2() }

private const val PendingBody =
    "该路由仍在迁移到 Thread 2.0，暂未接入真实数据；当前只保留导航与返回。"

/** `FeedItemV2.id` is `"<sourceId>:<topicId>"` in the production adapter. */
internal fun FeedItemV2.threadId(): String {
    val prefix = "$sourceId:"
    return if (id.startsWith(prefix)) id.removePrefix(prefix) else id
}
