package ai.saniou.thread.feature

import ai.saniou.coreui.components.primitives.ThreadMediaViewerHost
import ai.saniou.coreui.components.primitives.ThreadToastHost
import ai.saniou.coreui.components.primitives.rememberThreadToastHostState
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.feature.channels.ChannelDependencies
import ai.saniou.thread.feature.channels.ChannelEvent
import ai.saniou.thread.feature.channels.ChannelPage
import ai.saniou.thread.feature.channels.ChannelState
import ai.saniou.thread.feature.channels.ChannelStore
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.dialect.threadDialect
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.feed.FeedEvent
import ai.saniou.thread.feature.feed.FeedPage
import ai.saniou.thread.feature.feed.FeedStore
import ai.saniou.thread.feature.social.SocialDependencies
import ai.saniou.thread.feature.social.SocialDetailState
import ai.saniou.thread.feature.social.SocialDetailStore
import ai.saniou.thread.feature.social.SocialInteractionBus
import ai.saniou.thread.feature.social.SocialPage
import ai.saniou.thread.feature.social.SocialPostPage
import ai.saniou.thread.feature.social.SocialSourcesSheet
import ai.saniou.thread.feature.social.SocialStore
import ai.saniou.thread.feature.shell.WorkbenchRefreshEffect
import ai.saniou.thread.feature.thread.ReportOutcome
import ai.saniou.thread.feature.thread.ReportReason
import ai.saniou.thread.feature.thread.PmParticipantsEvent
import ai.saniou.thread.feature.thread.PmParticipantsSheet
import ai.saniou.thread.feature.thread.PmParticipantsStore
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.feature.thread.ComposerState
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadHeader
import ai.saniou.thread.feature.thread.ThreadPage
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadReportDialog
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.thread.ThreadStore
import ai.saniou.thread.feature.thread.ThreadVariant
import ai.saniou.thread.feature.topichub.TopicHubDependencies
import ai.saniou.thread.feature.topichub.TopicHubPage
import ai.saniou.thread.feature.topichub.TopicHubState
import ai.saniou.thread.feature.topichub.TopicHubStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

/**
 * Stateful feed entry point. Owns the store, the toast host and the initial
 * source read; the shell mounts this without touching [FeedPage] internals.
 */
@Composable
fun FeedScreen(
    dependencies: FeedDependencies,
    modifier: Modifier = Modifier,
    /** 社交 scope entry; the host owns the social route and its dependencies. */
    onOpenSocial: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val toastHost = rememberThreadToastHostState()
    val store = remember(dependencies) {
        FeedStore(dependencies = dependencies, scope = scope, toastHost = toastHost)
    }
    LaunchedEffect(store) { store.start() }
    WorkbenchRefreshEffect(store) { store.dispatch(FeedEvent.Refresh) }
    val state by store.state.collectAsState()

    Box(modifier.fillMaxSize()) {
        FeedPage(state = state, onEvent = store::dispatch, onOpenSocial = onOpenSocial)
        ThreadToastHost(state = toastHost)
    }
}

/**
 * Stateful social timeline entry point (the Feed destination's 社交 scope).
 * The store owns the source scope, the offset paging and the connector sync; the
 * page stays stateless and every interaction is a [ai.saniou.thread.feature.social.SocialEvent].
 */
@Composable
fun SocialScreen(
    dependencies: SocialDependencies,
    modifier: Modifier = Modifier,
    /** Pops back to the forum feed; null keeps the surface entry-free (previews). */
    onBack: (() -> Unit)? = null,
    /**
     * Shared with the reading pane so an interaction made in either surface is
     * reflected in the other without a refresh. The host owns the instance; a
     * standalone screen gets a detached bus and stays self-contained.
     */
    interactionBus: SocialInteractionBus = remember { SocialInteractionBus() },
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, interactionBus) {
        SocialStore(
            dependencies = dependencies,
            scope = scope,
            interactionBus = interactionBus,
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    WorkbenchRefreshEffect(store) { store.dispatch(ai.saniou.thread.feature.social.SocialEvent.Refresh) }
    val state by store.state.collectAsState()
    var managingSources by remember { mutableStateOf(false) }
    Box(modifier.fillMaxSize()) {
        SocialPage(
            state = state,
            onEvent = store::dispatch,
            onBack = onBack,
            onManageSources = { managingSources = true },
        )
        if (managingSources) {
            SocialSourcesSheet(
                dependencies = dependencies,
                onDismiss = { managingSources = false },
                // A save/toggle/removal changes the enabled scope: reload the
                // source list so a removed selected source falls back to 全部.
                onSourcesChanged = store::reloadSources,
            )
        }
    }
}

/**
 * Stateful social post entry point. Route args are the post identity; the store
 * performs the single cached read (the adapter refines it with one real sync when
 * the post was never synced) and owns the interaction round-trips.
 */
@Composable
fun SocialPostScreen(
    sourceId: String,
    postId: String,
    dependencies: SocialDependencies,
    modifier: Modifier = Modifier,
    /** Canonical URL the entry carried, so an uncached post can still open原帖. */
    link: String? = null,
    onBack: (() -> Unit)? = null,
    /** Same bus as the timeline, so a toggle here updates the list row. */
    interactionBus: SocialInteractionBus = remember { SocialInteractionBus() },
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, sourceId, postId, link, interactionBus) {
        SocialDetailStore(
            dependencies = dependencies,
            scope = scope,
            interactionBus = interactionBus,
            initialState = SocialDetailState(
                sourceId = sourceId,
                postId = postId,
                link = link,
            ),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()
    SocialPostPage(state = state, onEvent = store::dispatch, modifier = modifier, onBack = onBack)
}

/**
 * Stateful thread entry point. [initialState] carries the header ids so the
 * first read can run before any window has loaded.
 */
@Composable
fun ThreadScreen(
    initialState: ThreadState,
    dependencies: ThreadDependencies,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onAuthorClick: ((String) -> Unit)? = null,
    /** Opens a 相关话题 row; null keeps the footer section hidden. */
    onOpenTopic: ((String) -> Unit)? = null,
    /** Opens the topic's channel page; null keeps the breadcrumb plain text. */
    onOpenChannel: ((sourceId: String, channelId: String) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val toastHost = rememberThreadToastHostState()
    val store = remember(dependencies, initialState.header?.topicId) {
        ThreadStore(
            dependencies = dependencies,
            scope = scope,
            initialState = initialState,
            toastHost = toastHost,
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    WorkbenchRefreshEffect(store) { store.dispatch(ThreadEvent.Refresh) }
    val state by store.state.collectAsState()

    // The report sheet lives here so the reducer keeps its pure "fire report"
    // transition: a menu report event opens the picker, and only the sheet's
    // submit button calls the chosen reason through the port.
    var reportTarget by remember(dependencies, initialState.header?.topicId) {
        mutableStateOf<ThreadPost?>(null)
    }
    var reportReasons by remember(dependencies) {
        mutableStateOf<List<ReportReason>>(emptyList())
    }
    var reportLoading by remember(dependencies) { mutableStateOf(false) }
    var reportError by remember(dependencies) { mutableStateOf<String?>(null) }
    // A source without a server reason list still reports through its own path (Tieba
    // hands back the official page), so an empty list must not block the submit button.
    var reportNeedsReason by remember(dependencies) { mutableStateOf(false) }

    // PM participants are a page-local sheet: the thread reducer stays about posts,
    // and this holder only exists for a PM topic whose source advertises the
    // capability. The sheet renders nothing for a regular topic.
    val pmTopicId = initialState.header?.topicId.orEmpty()
    val pmStore = remember(dependencies, pmTopicId) {
        PmParticipantsStore(
            dependencies = dependencies,
            topicId = pmTopicId,
            scope = scope,
        )
    }
    DisposableEffect(pmStore) { onDispose { pmStore.stop() } }
    val pmState by pmStore.state.collectAsState()
    val pmHeader = state.header
    val pmCapable = pmHeader?.privateMessage == true &&
        dependencies.supportsPmParticipants(pmHeader.sourceId)
    val openParticipants: (() -> Unit)? = if (pmCapable) {
        { pmStore.dispatch(PmParticipantsEvent.Open) }
    } else {
        null
    }

    LaunchedEffect(reportTarget?.id) {
        val target = reportTarget ?: return@LaunchedEffect
        reportLoading = true
        reportError = null
        val result = dependencies.reportReasons(target.topicId)
        reportReasons = result.getOrDefault(emptyList())
        reportNeedsReason = reportReasons.isNotEmpty()
        reportError = result.exceptionOrNull()?.message
        reportLoading = false
    }

    val onPageEvent: (ThreadEvent) -> Unit = { event ->
        if (event is ThreadEvent.ReportPost) {
            val target = store.state.value.posts.firstOrNull { it.id == event.postId }
            if (target != null && !reportLoading) {
                // Clear the previous source's reasons before the sheet renders;
                // the effect below fills them for this topic.
                reportReasons = emptyList()
                reportError = null
                reportLoading = true
                reportTarget = target
                store.dispatch(ThreadEvent.DismissMenu)
            }
        } else {
            store.dispatch(event)
        }
    }

    ThreadMediaViewerHost(modifier = Modifier.fillMaxSize()) {
        Box(modifier.fillMaxSize()) {
            ThreadPage(
                state = state,
                onEvent = onPageEvent,
                dependencies = dependencies,
                onBack = onBack,
                onAuthorClick = onAuthorClick,
                onOpenParticipants = openParticipants,
                onOpenTopic = onOpenTopic,
                onOpenChannel = onOpenChannel,
            )
        reportTarget?.let { target ->
            ThreadReportDialog(
                post = target,
                reasons = reportReasons,
                loading = reportLoading,
                error = reportError,
                onDismiss = {
                    if (!reportLoading) {
                        reportTarget = null
                        reportError = null
                        reportReasons = emptyList()
                    }
                },
                onSubmit = { reasonId, message ->
                    scope.launch {
                        reportLoading = true
                        reportError = null
                        dependencies.reportPost(target.topicId, target.id, reasonId, message).fold(
                            onSuccess = { outcome ->
                                when (outcome) {
                                    ReportOutcome.Submitted -> toastHost.show("已提交举报")
                                    is ReportOutcome.OpenExternal -> {
                                        dependencies.openExternal(outcome.url)
                                        toastHost.show("已打开官方举报页")
                                    }
                                }
                                reportTarget = null
                                reportReasons = emptyList()
                            },
                            onFailure = { error ->
                                reportError = error.message ?: "举报失败"
                            },
                        )
                        reportLoading = false
                    }
                },
                requiresReason = reportNeedsReason,
            )
        }
            if (pmState.open) {
                PmParticipantsSheet(
                    state = pmState,
                    onEvent = pmStore::dispatch,
                )
            }
            ThreadToastHost(state = toastHost)
        }
    }
}

/**
 * Stateful Channels entry point. The page stays stateless; this holder owns the
 * channel catalog collection and the topic read generation. [sourceId] is the
 * shell's selected source and re-scopes the page without recreating the store.
 */
@Composable
fun ChannelScreen(
    dependencies: ChannelDependencies,
    sourceId: String? = null,
    modifier: Modifier = Modifier,
    /**
     * Channel named by the route. Selected as soon as the catalog proves it exists, so a
     * `thread://channel?channel=5` link lands on the board's topics instead of on an
     * empty page the reader has to navigate out of.
     */
    initialChannelId: String? = null,
    onBack: (() -> Unit)? = null,
    topicsOnly: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies) {
        ChannelStore(
            dependencies = dependencies,
            scope = scope,
            initialState = ChannelState(selectedSourceId = sourceId),
        )
    }
    LaunchedEffect(store) { store.start() }
    LaunchedEffect(store, sourceId) {
        if (sourceId != null) store.dispatch(ChannelEvent.SelectSource(sourceId))
    }
    LaunchedEffect(store, initialChannelId) {
        if (!initialChannelId.isNullOrBlank()) {
            store.dispatch(ChannelEvent.SelectChannelById(initialChannelId))
        }
    }
    DisposableEffect(store) { onDispose { store.stop() } }
    WorkbenchRefreshEffect(store) { store.dispatch(ChannelEvent.Refresh) }
    val state by store.state.collectAsState()

    ChannelPage(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier,
        onBack = onBack,
        topicsOnly = topicsOnly,
    )
}

/**
 * Stateful topic-hub entry point. Route args are the source identity; the store
 * owns the single connector read and the reducer owns all transitions.
 */
@Composable
fun TopicHubScreen(
    sourceId: String,
    topicId: String,
    topicName: String,
    dependencies: TopicHubDependencies,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, sourceId, topicId) {
        TopicHubStore(
            dependencies = dependencies,
            scope = scope,
            initialState = TopicHubState(
                sourceId = sourceId,
                topicId = topicId,
                topicName = topicName,
                accent = SourceIdentityTable.accentFor(sourceId),
            ),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    TopicHubPage(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier,
        onBack = onBack,
    )
}

/** Minimal state for mounting [ThreadScreen] before the first read. */
fun threadInitialState(
    topicId: String,
    sourceId: String,
    sourceName: String,
    accent: ThreadSource,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
    channelName: String = "",
    variant: ThreadVariant = ThreadVariant.Discussion,
    privateMessage: Boolean = false,
    floor: Long? = null,
    postId: String? = null,
    poOnly: Boolean = false,
    reverse: Boolean = false,
    bookmarkId: String? = null,
    bookmarkFloor: Long? = null,
): ThreadState = ThreadState(
    header = ThreadHeader(
        topicId = topicId,
        sourceId = sourceId,
        sourceName = sourceName,
        accent = accent,
        channelName = channelName,
        variant = variant,
        privateMessage = privateMessage,
    ),
    dialect = threadDialect(capabilities),
    initialFloor = floor,
    initialPostId = postId,
    pendingFocusFloor = floor,
    // Both sources with a watermark field default to stamping (Tieba `pic_water_type=2`,
    // NMB reference `water=1`); a source without the field keeps the neutral off value.
    composer = ComposerState(water = capabilities.supportsWatermark),
    poOnly = poOnly,
    reverse = reverse,
    bookmarkId = bookmarkId,
    bookmarkFloor = bookmarkFloor,
)
