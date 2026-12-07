package ai.saniou.thread.v2

import ai.saniou.coreui.v2.primitives.ThreadMediaViewerHostV2
import ai.saniou.coreui.v2.primitives.ThreadToastHost
import ai.saniou.coreui.v2.primitives.rememberThreadToastHostState
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.channels.ChannelEventV2
import ai.saniou.thread.v2.channels.ChannelPageV2
import ai.saniou.thread.v2.channels.ChannelStateV2
import ai.saniou.thread.v2.channels.ChannelStoreV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.dialect.threadDialectV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedEventV2
import ai.saniou.thread.v2.feed.FeedPageV2
import ai.saniou.thread.v2.feed.FeedStoreV2
import ai.saniou.thread.v2.social.SocialDependenciesV2
import ai.saniou.thread.v2.social.SocialDetailStateV2
import ai.saniou.thread.v2.social.SocialDetailStoreV2
import ai.saniou.thread.v2.social.SocialInteractionBusV2
import ai.saniou.thread.v2.social.SocialPageV2
import ai.saniou.thread.v2.social.SocialPostPageV2
import ai.saniou.thread.v2.social.SocialSourcesSheetV2
import ai.saniou.thread.v2.social.SocialStoreV2
import ai.saniou.thread.v2.shell.WorkbenchRefreshEffectV2
import ai.saniou.thread.v2.thread.ReportOutcomeV2
import ai.saniou.thread.v2.thread.ReportReasonV2
import ai.saniou.thread.v2.thread.PmParticipantsEventV2
import ai.saniou.thread.v2.thread.PmParticipantsSheetV2
import ai.saniou.thread.v2.thread.PmParticipantsStoreV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadEventV2
import ai.saniou.thread.v2.thread.ThreadHeaderV2
import ai.saniou.thread.v2.thread.ThreadPageV2
import ai.saniou.thread.v2.thread.ThreadPostV2
import ai.saniou.thread.v2.thread.ThreadReportDialogV2
import ai.saniou.thread.v2.thread.ThreadStateV2
import ai.saniou.thread.v2.thread.ThreadStoreV2
import ai.saniou.thread.v2.thread.ThreadVariantV2
import ai.saniou.thread.v2.topichub.TopicHubDependenciesV2
import ai.saniou.thread.v2.topichub.TopicHubPageV2
import ai.saniou.thread.v2.topichub.TopicHubStateV2
import ai.saniou.thread.v2.topichub.TopicHubStoreV2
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
 * source read; the shell mounts this without touching [FeedPageV2] internals.
 */
@Composable
fun FeedScreenV2(
    dependencies: FeedDependenciesV2,
    modifier: Modifier = Modifier,
    /** 社交 scope entry; the host owns the social route and its dependencies. */
    onOpenSocial: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val toastHost = rememberThreadToastHostState()
    val store = remember(dependencies) {
        FeedStoreV2(dependencies = dependencies, scope = scope, toastHost = toastHost)
    }
    LaunchedEffect(store) { store.start() }
    WorkbenchRefreshEffectV2(store) { store.dispatch(FeedEventV2.Refresh) }
    val state by store.state.collectAsState()

    Box(modifier.fillMaxSize()) {
        FeedPageV2(state = state, onEvent = store::dispatch, onOpenSocial = onOpenSocial)
        ThreadToastHost(state = toastHost)
    }
}

/**
 * Stateful social timeline entry point (the Feed destination's 社交 scope).
 * The store owns the source scope, the offset paging and the connector sync; the
 * page stays stateless and every interaction is a [ai.saniou.thread.v2.social.SocialEventV2].
 */
@Composable
fun SocialScreenV2(
    dependencies: SocialDependenciesV2,
    modifier: Modifier = Modifier,
    /** Pops back to the forum feed; null keeps the surface entry-free (previews). */
    onBack: (() -> Unit)? = null,
    /**
     * Shared with the reading pane so an interaction made in either surface is
     * reflected in the other without a refresh. The host owns the instance; a
     * standalone screen gets a detached bus and stays self-contained.
     */
    interactionBus: SocialInteractionBusV2 = remember { SocialInteractionBusV2() },
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, interactionBus) {
        SocialStoreV2(
            dependencies = dependencies,
            scope = scope,
            interactionBus = interactionBus,
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    WorkbenchRefreshEffectV2(store) { store.dispatch(ai.saniou.thread.v2.social.SocialEventV2.Refresh) }
    val state by store.state.collectAsState()
    var managingSources by remember { mutableStateOf(false) }
    Box(modifier.fillMaxSize()) {
        SocialPageV2(
            state = state,
            onEvent = store::dispatch,
            onBack = onBack,
            onManageSources = { managingSources = true },
        )
        if (managingSources) {
            SocialSourcesSheetV2(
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
fun SocialPostScreenV2(
    sourceId: String,
    postId: String,
    dependencies: SocialDependenciesV2,
    modifier: Modifier = Modifier,
    /** Canonical URL the entry carried, so an uncached post can still open原帖. */
    link: String? = null,
    onBack: (() -> Unit)? = null,
    /** Same bus as the timeline, so a toggle here updates the list row. */
    interactionBus: SocialInteractionBusV2 = remember { SocialInteractionBusV2() },
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, sourceId, postId, link, interactionBus) {
        SocialDetailStoreV2(
            dependencies = dependencies,
            scope = scope,
            interactionBus = interactionBus,
            initialState = SocialDetailStateV2(
                sourceId = sourceId,
                postId = postId,
                link = link,
            ),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()
    SocialPostPageV2(state = state, onEvent = store::dispatch, modifier = modifier, onBack = onBack)
}

/**
 * Stateful thread entry point. [initialState] carries the header ids so the
 * first read can run before any window has loaded.
 */
@Composable
fun ThreadScreenV2(
    initialState: ThreadStateV2,
    dependencies: ThreadDependenciesV2,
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
        ThreadStoreV2(
            dependencies = dependencies,
            scope = scope,
            initialState = initialState,
            toastHost = toastHost,
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    WorkbenchRefreshEffectV2(store) { store.dispatch(ThreadEventV2.Refresh) }
    val state by store.state.collectAsState()

    // The report sheet lives here so the reducer keeps its pure "fire report"
    // transition: a menu report event opens the picker, and only the sheet's
    // submit button calls the chosen reason through the port.
    var reportTarget by remember(dependencies, initialState.header?.topicId) {
        mutableStateOf<ThreadPostV2?>(null)
    }
    var reportReasons by remember(dependencies) {
        mutableStateOf<List<ReportReasonV2>>(emptyList())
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
        PmParticipantsStoreV2(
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
        { pmStore.dispatch(PmParticipantsEventV2.Open) }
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

    val onPageEvent: (ThreadEventV2) -> Unit = { event ->
        if (event is ThreadEventV2.ReportPost) {
            val target = store.state.value.posts.firstOrNull { it.id == event.postId }
            if (target != null && !reportLoading) {
                // Clear the previous source's reasons before the sheet renders;
                // the effect below fills them for this topic.
                reportReasons = emptyList()
                reportError = null
                reportLoading = true
                reportTarget = target
                store.dispatch(ThreadEventV2.DismissMenu)
            }
        } else {
            store.dispatch(event)
        }
    }

    ThreadMediaViewerHostV2(modifier = Modifier.fillMaxSize()) {
        Box(modifier.fillMaxSize()) {
            ThreadPageV2(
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
            ThreadReportDialogV2(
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
                                    ReportOutcomeV2.Submitted -> toastHost.show("已提交举报")
                                    is ReportOutcomeV2.OpenExternal -> {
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
                PmParticipantsSheetV2(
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
fun ChannelScreenV2(
    dependencies: ChannelDependenciesV2,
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
        ChannelStoreV2(
            dependencies = dependencies,
            scope = scope,
            initialState = ChannelStateV2(selectedSourceId = sourceId),
        )
    }
    LaunchedEffect(store) { store.start() }
    LaunchedEffect(store, sourceId) {
        if (sourceId != null) store.dispatch(ChannelEventV2.SelectSource(sourceId))
    }
    LaunchedEffect(store, initialChannelId) {
        if (!initialChannelId.isNullOrBlank()) {
            store.dispatch(ChannelEventV2.SelectChannelById(initialChannelId))
        }
    }
    DisposableEffect(store) { onDispose { store.stop() } }
    WorkbenchRefreshEffectV2(store) { store.dispatch(ChannelEventV2.Refresh) }
    val state by store.state.collectAsState()

    ChannelPageV2(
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
fun TopicHubScreenV2(
    sourceId: String,
    topicId: String,
    topicName: String,
    dependencies: TopicHubDependenciesV2,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(dependencies, sourceId, topicId) {
        TopicHubStoreV2(
            dependencies = dependencies,
            scope = scope,
            initialState = TopicHubStateV2(
                sourceId = sourceId,
                topicId = topicId,
                topicName = topicName,
                accent = SourceIdentityTableV2.accentFor(sourceId),
            ),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    TopicHubPageV2(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier,
        onBack = onBack,
    )
}

/** Minimal state for mounting [ThreadScreenV2] before the first read. */
fun threadInitialStateV2(
    topicId: String,
    sourceId: String,
    sourceName: String,
    accent: ThreadSourceV2,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
    channelName: String = "",
    variant: ThreadVariantV2 = ThreadVariantV2.Discussion,
    privateMessage: Boolean = false,
    floor: Long? = null,
    postId: String? = null,
    poOnly: Boolean = false,
    reverse: Boolean = false,
    bookmarkId: String? = null,
    bookmarkFloor: Long? = null,
): ThreadStateV2 = ThreadStateV2(
    header = ThreadHeaderV2(
        topicId = topicId,
        sourceId = sourceId,
        sourceName = sourceName,
        accent = accent,
        channelName = channelName,
        variant = variant,
        privateMessage = privateMessage,
    ),
    dialect = threadDialectV2(capabilities),
    initialFloor = floor,
    initialPostId = postId,
    pendingFocusFloor = floor,
    poOnly = poOnly,
    reverse = reverse,
    bookmarkId = bookmarkId,
    bookmarkFloor = bookmarkFloor,
)
