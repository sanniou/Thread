package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadToastSink
import ai.saniou.thread.feature.channels.ChannelBatchSignSheet
import ai.saniou.thread.feature.channels.ChannelCatalogPhase
import ai.saniou.thread.feature.channels.ChannelDetailSheet
import ai.saniou.thread.feature.channels.ChannelRulesSheet
import ai.saniou.thread.feature.channels.ChannelRosterSheet
import ai.saniou.thread.feature.channels.ChannelDependencies
import ai.saniou.thread.feature.channels.ChannelEvent
import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.feature.channels.ChannelStore
import ai.saniou.thread.feature.channels.ChannelTopicsPhase
import ai.saniou.thread.feature.channels.PublishedTopic
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.ui.shell.ThreadShellClass
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** Test tags of the Channels workspace, one per pane plus the composer dock. */
object ThreadChannelsTestTags {
    const val Page: String = "thread-channels-page"

    /**
     * The left content column: the board's 推荐/关注 channel list. It replaces the old
     * permanent directory column, whose tag moved to the 版块目录 modal.
     */
    const val ChannelList: String = "thread-channels-channel-list"

    /** 版块目录 modal content; moved here from the old permanent third column. */
    const val Directory: String = "thread-channels-directory"

    const val TopicList: String = "thread-channels-topics"
    const val Reader: String = "thread-channels-reader"
    const val ComposerDock: String = "thread-composer-dock"
    const val FloorRail: String = "thread-floor-rail"
    const val FloorCounter: String = "thread-floor-counter"

    /** The reader's floor list; tests scroll it to prove auto-paging at the bottom. */
    const val ReaderFloors: String = "thread-reader-floors"

    /** Full-pane initial-load failure: title + the dependency's own message + 重试. */
    const val ReaderError: String = "thread-channels-reader-error"

    /** Full-pane empty state: no topic on the route, or the topic returned no floors. */
    const val ReaderEmpty: String = "thread-channels-reader-empty"
    const val ChannelBanner: String = "thread-channel-banner"

    /** 版块 button in the channel-list header; opens the directory modal. */
    const val DirectoryAction: String = "thread-channels-directory-action"

    /** The same 版块 action beside the reader (channel header of the topic list). */
    const val ReaderDirectory: String = "thread-channels-reader-directory"

    /** 发帖 action inside the channel header and the list header's `+`. */
    const val ComposeAction: String = "thread-channels-compose"

    /** Floating 560dp composer card over the live panes (medium/compact windows). */
    const val ComposeOverlay: String = "thread-channels-compose-overlay"
    const val ComposeCard: String = "thread-channels-compose-card"

    /** The same composer owning the whole pane at a wide window. */
    const val ComposeFullPane: String = "thread-channels-compose-full-pane"

    /** 我的关注 / 推荐 filter rows of the directory, present only with real follow data. */
    const val DirectoryScope: String = "thread-channels-directory-scope"
    const val DirectoryBanner: String = "thread-channels-directory-banner"

    fun directoryScopeRow(id: String): String = "thread-channels-directory-scope-$id"

    /** Text + chevron 推荐/关注 scope popup. */
    const val ScopeControl: String = "thread-channels-scope"

    /** Primary search entry that opens the global Search surface. */
    const val GlobalSearch: String = "thread-channels-global-search"

    /** Secondary catalog filter toggle beside the search entry. */
    const val FilterToggle: String = "thread-channels-filter-toggle"

    /** 板块详情 / 版规 / 吧务名单 overflow in the board header. */
    const val ChannelMore: String = "thread-channels-channel-more"

    /** 吧内搜索 entry in the channel header; opens the source's in-forum search field. */
    const val ChannelSearch: String = "thread-channels-channel-search"

    /** 关注 / 取消关注 in the channel header's primary action row. */
    const val ChannelFollow: String = "thread-channels-channel-follow"

    /** The topic rows list; tests scroll it to prove the channel's auto-paging. */
    const val TopicRows: String = "thread-channels-topic-rows"

    /** The single 精华 selector in the sort row (opens the classify bucket list). */
    const val ChannelClassify: String = "thread-channels-channel-classify"

    /** Draggable pane dividers; widths persist through AppearancePreferences. */
    const val ChannelDivider: String = "thread-channels-channel-divider"
    const val TopicDivider: String = "thread-channels-topic-divider"

    fun channelRow(channelId: String): String = "thread-channel-row-$channelId"

    fun channelStats(channelId: String): String = "thread-channel-stats-$channelId"
}

/**
 * The Channels workspace of the m30298 board: two live columns plus one overlay.
 *
 * Left is the real channel list (推荐/关注 over the source catalog, then the selected
 * channel's real topic page); right is the real thread reader; the 版块目录 is a modal
 * drawn over both, not a third column. Everything is driven by the shell stores
 * (`ChannelStore` for catalog + topic paging, `ThreadStore` for floors + composer),
 * so paging, retry and posting keep the behaviour the product already ships; only the
 * chrome is thread.
 *
 * A compact window keeps the drill-down: channel list → topic list → reader, one at a
 * time. Any wider window always shows list + reader and never a permanent directory.
 *
 * @param pendingOpen a topic another page asked to open. It is handed to [selection]
 * and applied once the catalog has selected the request's source, the board's topics have
 * settled, and the reader can be opened. A topic absent from the loaded page still opens
 * the reader with its id: the reader loads the topic by id, so the list is only a shortcut.
 * @param onPendingConsumed called once after [pendingOpen] was applied (or proven
 * unopenable because the source no longer exists), so the host can clear its request and
 * a later recomposition cannot reopen the same topic.
 */
@Composable
fun ThreadChannelsPage(
    channelDependencies: ChannelDependencies,
    threadDependencies: ThreadDependencies,
    /** Workspace toast host handed to the reader store, so its Notify effects are painted. */
    toastHost: ThreadToastSink? = null,
    shellClass: ThreadShellClass,
    modifier: Modifier = Modifier,
    pendingOpen: PendingTopicOpen? = null,
    onPendingConsumed: () -> Unit = {},
    /** A board another page asked to open (search channel hit). */
    pendingChannelOpen: PendingChannelOpen? = null,
    onPendingChannelConsumed: () -> Unit = {},
    paneWidths: ThreadChannelsPaneWidths = ThreadChannelsPaneWidths(),
    onPaneWidthsChange: (ThreadChannelsPaneWidths) -> Unit = {},
    onOpenSearch: (() -> Unit)? = null,
    /**
     * A 发帖 request from the workspace's ⌘N handler. The page owns the composer, so the
     * chord is a one-shot request here instead of a second composer implementation.
     */
    composeRequest: Boolean = false,
    onComposeRequestConsumed: () -> Unit = {},
    /**
     * A refresh request from the workspace's ⌘R handler (F5 / ⌘R). Only the mounted page
     * knows which of its columns is the one on screen, so the chord is a counter here.
     */
    refreshRequest: Int = 0,
    /** A topic the server accepted; the host toasts 发布成功 and routes it. */
    onTopicPublished: (PublishedTopic) -> Unit = {},
    /** Opens the real profile surface as (sourceId, userId); null keeps author taps inert. */
    onOpenProfile: ((String, String) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val store = remember(channelDependencies) {
        ChannelStore(dependencies = channelDependencies, scope = scope)
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()
    val selection = remember { ThreadChannelsSelection() }
    val currentOnPendingConsumed by rememberUpdatedState(onPendingConsumed)
    val currentOnPendingChannelConsumed by rememberUpdatedState(onPendingChannelConsumed)

    // A catalog refresh that drops the selected channel must not keep a dead selection.
    LaunchedEffect(state.groups) {
        selection.retainChannels(state.groups.flatMap { group -> group.channels }.allChannelIds())
    }

    // One-shot input, not selection state: copy it in, then consume it below so a
    // recomposition cannot restart an already-applied open.
    LaunchedEffect(pendingOpen) {
        if (pendingOpen != null) selection.requestOpen(pendingOpen)
    }

    LaunchedEffect(
        selection.pendingOpen,
        state.sources,
        state.selectedSourceId,
        state.catalogPhase,
        state.selectedChannelId,
        state.topicsPhase,
        state.topics,
    ) {
        val pending = selection.pendingOpen ?: return@LaunchedEffect
        if (state.sources.isEmpty()) return@LaunchedEffect

        // A source that is no longer wired cannot be opened. Consume the request so the
        // page does not retry forever; the destination switch alone is the honest result.
        if (state.sources.none { it.id == pending.sourceId }) {
            selection.consumePendingOpen()
            currentOnPendingConsumed()
            return@LaunchedEffect
        }

        if (state.selectedSourceId != pending.sourceId) {
            store.dispatch(ChannelEvent.SelectSource(pending.sourceId))
            return@LaunchedEffect
        }

        val channelId = pending.channelId
        if (channelId != null) {
            val channelInCatalog = state.channel(channelId) != null
            if (!channelInCatalog) {
                // Wait for the catalog before deciding the board is gone: an empty group
                // list here otherwise reads as "unknown board" while it is still loading.
                if (state.catalogPhase == ChannelCatalogPhase.Loading ||
                    state.catalogPhase == ChannelCatalogPhase.Refreshing
                ) {
                    return@LaunchedEffect
                }
            } else {
                if (state.selectedChannelId != channelId) {
                    selection.selectChannel(channelId)
                    store.dispatch(ChannelEvent.SelectChannel(channelId))
                    return@LaunchedEffect
                }
                when (state.topicsPhase) {
                    ChannelTopicsPhase.Idle -> {
                        store.dispatch(ChannelEvent.SelectChannel(channelId))
                        return@LaunchedEffect
                    }

                    ChannelTopicsPhase.Loading,
                    ChannelTopicsPhase.Refreshing,
                    ChannelTopicsPhase.LoadingMore -> return@LaunchedEffect

                    // Ready or Error: either way the reader is opened by topic id. A read
                    // failure is not a reason to hide a topic the reader can still fetch.
                    ChannelTopicsPhase.Ready -> Unit
                }
            }
        }

        val boardIsOpen = channelId != null &&
            state.channel(channelId) != null &&
            state.selectedChannelId == channelId
        if (boardIsOpen) {
            selection.selectTopic(pending.topicId)
        } else {
            // The board is unknown/absent or the request named none. Seed the reader with
            // the id only; the existing ThreadReaderHost loads the topic from its source.
            selection.openWithoutChannel(pending.topicId)
        }
        selection.consumePendingOpen()
        currentOnPendingConsumed()
    }

    val selectChannel: (String) -> Unit = { channelId ->
        selection.selectChannel(channelId)
        store.dispatch(ChannelEvent.SelectChannel(channelId))
    }

    // One-shot board request from Search: select the source, wait for the catalog when the
    // board is not there yet, then select the channel and let the normal topic read start.
    LaunchedEffect(
        pendingChannelOpen,
        state.sources,
        state.selectedSourceId,
        state.catalogPhase,
        state.selectedChannelId,
    ) {
        val pending = pendingChannelOpen ?: return@LaunchedEffect
        if (state.sources.isEmpty()) return@LaunchedEffect
        if (state.sources.none { it.id == pending.sourceId }) {
            currentOnPendingChannelConsumed()
            return@LaunchedEffect
        }
        if (state.selectedSourceId != pending.sourceId) {
            store.dispatch(ChannelEvent.SelectSource(pending.sourceId))
            return@LaunchedEffect
        }
        if (state.selectedChannelId != pending.channelId) {
            if (state.channel(pending.channelId) == null &&
                (state.catalogPhase == ChannelCatalogPhase.Loading ||
                    state.catalogPhase == ChannelCatalogPhase.Refreshing)
            ) {
                return@LaunchedEffect
            }
            selectChannel(pending.channelId)
        }
        currentOnPendingChannelConsumed()
    }
    val selectTopic: (String) -> Unit = { topicId -> selection.selectTopic(topicId) }
    // While the reader is open the board label must come from the selection. Falling back
    // to the store's channel here would label a topic opened from Inbox/Library (which
    // name no board) with whatever board happened to be selected before.
    val selectedChannelId = if (selection.stage == ThreadChannelsStage.Reader) {
        selection.channelId
    } else {
        selection.channelId ?: state.selectedChannelId
    }
    val selectedChannel = selectedChannelId?.let { state.channel(it) }

    // 发帖 is offered only where the host holds a posting port, the source declares topic
    // creation, and the board did not refuse it. `canCreateTopic == null` means the source
    // reported no flag at all, so the source's declaration is the only promise there is.
    val composeSource = state.selectedSource
    val composeChannel = selectedChannel
    val canCompose = channelDependencies.supportsComposing &&
        composeSource != null &&
        composeChannel != null &&
        composeSource.capabilities.supportsTopicCreation &&
        composeChannel.canCreateTopic != false
    // Keyed on the source so switching sources closes a form that was being written for the
    // previous one, instead of carrying its text into another site's board.
    var composing by remember(state.selectedSourceId) { mutableStateOf(false) }
    // A refresh that drops the board or the source must close the composer rather than leave
    // an overlay that could publish to a selection which no longer exists.
    LaunchedEffect(canCompose) { if (!canCompose) composing = false }

    // ⌘N / ⌘R arrive from the workspace key handler; the page turns them into its own
    // composer state and its own column refresh.
    ThreadChannelsHostRequests(
        composeRequest = composeRequest,
        canCompose = canCompose,
        catalogPhase = state.catalogPhase,
        onCompose = { composing = true },
        onComposeConsumed = onComposeRequestConsumed,
        refreshRequest = refreshRequest,
        stage = selection.stage,
        onRefresh = store::dispatch,
    )

    // 版块目录 is an overlay, not a column; it stays open across a catalog refresh.
    var directoryOpen by remember { mutableStateOf(false) }
    // 最近访问 is read on open, not held forever: the server's own list is what the
    // section shows, and a source without a history connector keeps it absent.
    var recentChannels by remember(state.selectedSourceId) {
        mutableStateOf<List<ChannelItem>>(emptyList())
    }
    LaunchedEffect(directoryOpen, state.selectedSourceId) {
        if (!directoryOpen) return@LaunchedEffect
        val sourceId = state.selectedSourceId ?: return@LaunchedEffect
        channelDependencies.recentChannels(sourceId)
            .onSuccess { channels -> recentChannels = channels }
    }
    // 推荐/关注 is presentation state of the list column, reset when the source changes.
    var channelScope by remember(state.selectedSourceId) {
        mutableStateOf(ThreadChannelScope.Recommended)
    }

    val channelList: @Composable (Modifier) -> Unit = { paneModifier ->
        ThreadChannelListPane(
            state = state,
            onEvent = store::dispatch,
            selectedChannelId = selectedChannelId,
            onSelectChannel = selectChannel,
            onOpenDirectory = { directoryOpen = true },
            scope = channelScope,
            onScopeChange = { channelScope = it },
            onOpenSearch = onOpenSearch,
            modifier = paneModifier,
        )
    }
    val topics: @Composable (Modifier, (() -> Unit)?) -> Unit = { paneModifier, onBack ->
        ThreadTopicListPane(
            state = state,
            onEvent = store::dispatch,
            selectedTopicId = selection.topicId,
            onSelectTopic = selectTopic,
            modifier = paneModifier,
            onBack = onBack,
            onOpenDirectory = { directoryOpen = true },
        )
    }
    val reader: @Composable (Modifier, (() -> Unit)?) -> Unit = { paneModifier, onBack ->
        ReaderSlot(
            state = state,
            selection = selection,
            threadDependencies = threadDependencies,
            toastHost = toastHost,
            channel = selectedChannel,
            modifier = paneModifier,
            onBack = onBack,
            onOpenProfile = onOpenProfile,
            // A `>>No.N` reference can name another topic: reuse the one-shot pending-open
            // route so the source/board selection is resolved before the reader switches.
            onOpenTopic = { sourceId, topicId ->
                selection.requestOpen(
                    PendingTopicOpen(sourceId = sourceId, channelId = null, topicId = topicId),
                )
            },
        )
    }

    val composeAffordance: ChannelComposeAffordance? = if (canCompose) {
        ChannelComposeAffordance { composing = true }
    } else {
        null
    }

    CompositionLocalProvider(
        LocalChannelComposeAffordance provides composeAffordance,
    ) {
        Box(modifier = modifier.fillMaxSize().testTag(ThreadChannelsTestTags.Page)) {
            ThreadChannelsPaneLayout(
                shellClass = shellClass,
                stage = selection.stage,
                channelList = channelList,
                topics = topics,
                reader = reader,
                widths = paneWidths,
                onWidthsChange = onPaneWidthsChange,
                onBackToDirectory = { selection.showDirectory() },
                onBackToTopics = { selection.closeTopic() },
            )

            // The 版块目录 floats over the workspace; it owns the source switcher and the
            // real 加入 action, so neither lives in the list header any more.
            ThreadChannelDirectoryModal(
                visible = directoryOpen,
                state = state,
                onEvent = store::dispatch,
                selectedChannelId = selectedChannelId,
                onSelectChannel = { channelId ->
                    directoryOpen = false
                    selectChannel(channelId)
                },
                onDismiss = { directoryOpen = false },
                recentChannels = recentChannels,
            )

            // The reducer requires a confirmation before unfollowing; the modal's 已加入
            // routes here so that request can never become a silent dead end.
            val followConfirmId = state.followConfirmChannelId
            ThreadChannelFollowConfirmDialog(
                visible = followConfirmId != null,
                channelName = followConfirmId?.let { channelId -> state.channel(channelId)?.title },
                onConfirm = { store.dispatch(ChannelEvent.ConfirmChannelFollow) },
                onCancel = { store.dispatch(ChannelEvent.CancelChannelFollow) },
            )

            if (state.forums.isRulesOpen) {
                ChannelRulesSheet(state = state, onEvent = store::dispatch)
            }
            if (state.forums.isRosterOpen) {
                ChannelRosterSheet(state = state, onEvent = store::dispatch)
            }
            if (state.forums.isBatchSignOpen) {
                ChannelBatchSignSheet(state = state, onEvent = store::dispatch)
            }
            if (state.detailChannelId != null) {
                ChannelDetailSheet(state = state, onEvent = store::dispatch)
            }

            // The composer is a full-pane overlay, not a fourth column: one window keeps two
            // panes, and 发帖 is a task that temporarily owns the workspace.
            if (composing && composeSource != null && composeChannel != null) {
                ThreadChannelsComposeCard(
                    channelDependencies = channelDependencies,
                    source = composeSource,
                    channel = composeChannel,
                    shellClass = shellClass,
                    onPublished = { published ->
                        composing = false
                        // The new topic exists on the server; re-read the board's first page
                        // instead of inserting a row the client would have had to invent.
                        store.dispatch(ChannelEvent.RefreshTopics)
                        // The workspace toast names the real topic the server created and
                        // routes it; the page only forwards the address it was handed.
                        onTopicPublished(published)
                    },
                    onCancel = { composing = false },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(ThreadChannelsTestTags.ComposeOverlay),
                )
            }
        }
    }
}

private fun List<ChannelItem>.allChannelIds(): Set<String> =
    flatMapTo(HashSet()) { channel -> listOf(channel.id) + channel.children.allChannelIds() }
