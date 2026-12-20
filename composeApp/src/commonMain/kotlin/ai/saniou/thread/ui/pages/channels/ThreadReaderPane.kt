package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadPaneHeader
import ai.saniou.coreui.design.primitives.ThreadToastSink
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.feature.dialect.PostIdentity
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.thread.ThreadViewMode
import ai.saniou.thread.feature.thread.ThreadReferenceSheet
import ai.saniou.thread.feature.thread.ThreadStore
import ai.saniou.thread.feature.thread.ShowNotice
import ai.saniou.thread.feature.thread.OpenReference
import ai.saniou.thread.feature.thread.DismissReference
import ai.saniou.thread.feature.thread.CopyReferenceNumber
import ai.saniou.thread.feature.thread.RetryReference
import ai.saniou.thread.feature.threadInitialState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Right column: the real reader for the selected topic.
 *
 * Stateful wrapper around the `ThreadStore`: opening a topic is the same `loadThread`
 * read the reader performs, liking calls the same `setPostLiked` port, and the dock posts
 * through the same `sendReply` path (`TopicRepository`/`PostActionConnector` behind
 * `DomainThreadDependencies`).
 */
@Composable
fun ThreadReaderHost(
    topicId: String,
    sourceId: String,
    sourceName: String,
    accent: ThreadSource,
    capabilities: SourceCapabilities,
    channelName: String,
    dependencies: ThreadDependencies,
    /** The workspace toast host; null keeps notifications local to the store (tests/previews). */
    toastHost: ThreadToastSink? = null,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    /** Opens a real user profile as (sourceId, userId); null keeps author taps inert. */
    onOpenProfile: ((String, String) -> Unit)? = null,
    /** Opens a referenced topic as (sourceId, topicId); null keeps 打开原帖 absent. */
    onOpenTopic: ((String, String) -> Unit)? = null,
    /** Pane tag; a page that composes the reader in its own workspace names it locally. */
    testTag: String = ThreadChannelsTestTags.Reader,
    backContentDescription: String = "返回主题列表",
) {
    val scope = rememberCoroutineScope()
    val initialState = remember(topicId, sourceId, channelName, capabilities) {
        threadInitialState(
            topicId = topicId,
            sourceId = sourceId,
            sourceName = sourceName,
            accent = accent,
            capabilities = capabilities,
            channelName = channelName,
        )
    }
    val store = remember(dependencies, initialState, toastHost) {
        ThreadStore(
            dependencies = dependencies,
            scope = scope,
            initialState = initialState,
            toastHost = toastHost,
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    // In-body `>>No.N` chips resolve through the same reference path as the quote chip.
    // NMB's number is a post id, so it must never reach the page validator.
    val openReference: (Long) -> Unit = remember(dependencies, store, scope) {
        { ref ->
            val snapshot = store.state.value
            val sourceId = snapshot.header?.sourceId.orEmpty()
            when {
                dependencies.resolvesReferences(sourceId) ->
                    // The reducer fetches and owns the sheet state; a loaded same-topic row
                    // is still revealed directly by ReferenceLoaded.
                    store.dispatch(OpenReference(ref))

                snapshot.identity == PostIdentity.ThreadNo ->
                    store.dispatch(ShowNotice("引用不可用：该来源没有引用接口"))

                else -> store.dispatch(ThreadEvent.JumpToFloor(ref.toString()))
            }
        }
    }

    ThreadReaderPane(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier,
        onBack = onBack,
        onOpenProfile = onOpenProfile,
        onOpenReference = openReference,
        onOpenTopic = onOpenTopic,
        testTag = testTag,
        backContentDescription = backContentDescription,
    )
}

/**
 * Stateless reader of contract §7.2: title block, floors separated by hairlines, body capped
 * at the 68-character measure, a floor rail on the right edge and one composer dock.
 *
 * Switching topics is a 180ms fade plus 6dp of vertical travel (contract §5); under reduced
 * motion it is opacity only, capped at 80ms, with no displacement.
 */
@Composable
fun ThreadReaderPane(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenProfile: ((String, String) -> Unit)? = null,
    /** In-body `>>No.N` chips; null keeps them prose (screenshots, isolated previews). */
    onOpenReference: ((Long) -> Unit)? = null,
    /** Opens a referenced topic as (sourceId, topicId); null hides 打开原帖. */
    onOpenTopic: ((String, String) -> Unit)? = null,
    testTag: String = ThreadChannelsTestTags.Reader,
    backContentDescription: String = "返回主题列表",
) {
    val colors = ThreadTheme.colors
    val motion = ThreadTheme.motion
    val header = state.header
    // Wide workspaces compose the reader beside live lists and pass no back action; the
    // compact drill-down always supplies one. Wide drops the 56dp bar so the title appears
    // exactly once, in the body.
    val wide = onBack == null
    val shift = with(LocalDensity.current) { ThreadLayout.readerSwapShift.roundToPx() }
    Box(
        modifier = modifier
            .fillMaxHeight()
            .testTag(testTag),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!wide) {
                ReaderToolbar(
                    // Compact crumb: board / topic. The large title lives in the body, so
                    // the bar keeps the reader oriented without repeating the heading.
                    title = header?.channelName?.takeIf { it.isNotBlank() }
                        ?: header?.sourceName?.takeIf { it.isNotBlank() }
                        ?: "阅读",
                    subtitle = header?.title?.takeIf { it.isNotBlank() },
                    onBack = onBack,
                    onRefresh = { onEvent(ThreadEvent.Refresh) },
                    backContentDescription = backContentDescription,
                )
            }
            AnimatedContent(
                targetState = state,
                // Same topic ⇒ same content, so a floor, a like or a keystroke never re-runs
                // the swap; a different topic is a new content key and gets the transition.
                contentKey = { frame -> frame.header?.topicId },
                modifier = Modifier.fillMaxWidth().weight(1f),
                transitionSpec = {
                    if (motion.reducedMotion) {
                        val fade = tween<Float>(motion.fadeMs(motion.standardMs))
                        fadeIn(fade) togetherWith fadeOut(fade)
                    } else {
                        val fade =
                            motion.tweenSpec<Float>(motion.standardMs, motion.easeInOutCubic)
                        val slide =
                            motion.tweenSpec<IntOffset>(motion.standardMs, motion.easeInOutCubic)
                        (fadeIn(fade) +
                            slideInVertically(slide) { shift }) togetherWith fadeOut(fade)
                    }
                },
                label = "thread-reader-topic",
            ) { current ->
                // The viewer pages the whole loaded thread, the way TiebaLite hands it
                // `threadInfo.media`: one deduped list in reading order, with each floor's
                // own run mapped onto it so a tap lands on the picture that was clicked.
                val gallery = remember(current.posts) { threadImageCollection(current.posts) }
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalThreadImageCollection provides gallery,
                ) {
                    ReaderBody(
                        state = current,
                        onEvent = onEvent,
                        onOpenProfile = onOpenProfile,
                        onOpenReference = onOpenReference,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            when {
                state.canCompose -> ComposerDock(state = state, onEvent = onEvent)
                state.isLocked -> LockedNotice()
            }
        }
        // The reader's page-level dialogs. The reducer owns each flow; without these hosts a
        // menu event would change a flag nobody draws (a delete that could never be confirmed,
        // a report that went out with the server's first reason, a watch level that never saved).
        if (state.jumpDialogOpen) {
            ReaderJumpDialog(state = state, onEvent = onEvent)
        }
        state.deleteTargetPostId?.let { targetId ->
            ReaderDeleteDialog(
                post = state.post(targetId),
                onDismiss = { onEvent(ThreadEvent.DismissDelete) },
                onConfirm = { onEvent(ThreadEvent.ConfirmDeletePost(targetId)) },
            )
        }
        if (state.report.open) {
            val report = state.report
            ReaderReportDialog(
                authorLine = report.authorLine,
                reasons = report.reasons,
                loading = report.loading || report.submitting,
                error = report.error,
                onDismiss = { onEvent(ThreadEvent.DismissReport) },
                onSubmit = { reasonId, message ->
                    report.postId?.let { id ->
                        onEvent(ThreadEvent.SubmitReport(id, reasonId, message))
                    }
                },
                requiresReason = report.requiresReason,
            )
        }
        if (state.watchSheetOpen) {
            ReaderWatchDialog(state = state, onEvent = onEvent)
        }
        // A `>>No.N` reference to another topic (or an unloaded page) keeps its real content
        // here instead of refusing with 引用不可用.
        if (state.reference.open) {
            val sourceId = state.header?.sourceId.orEmpty()
            ThreadReferenceSheet(
                state = state.reference,
                onDismiss = { onEvent(DismissReference) },
                onCopy = { onEvent(CopyReferenceNumber) },
                onRetry = { onEvent(RetryReference) },
                onOpenTopic = onOpenTopic?.let { open ->
                    {
                        onEvent(DismissReference)
                        state.reference.reference?.topicId?.takeIf { it.isNotBlank() }?.let {
                            open(sourceId, it)
                        }
                    }
                },
            )
        }
    }
}

@Composable
internal fun ReaderFloors(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    onOpenProfile: ((String, String) -> Unit)? = null,
    onOpenReference: ((Long) -> Unit)? = null,
) {
    val spacing = ThreadTheme.spacing
    val motion = ThreadTheme.motion
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val posts = state.posts
    // Item 0 is the title block, so a post index is the list index minus one.
    val visiblePosts by remember(listState, posts.size) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo
                .mapNotNull { info -> (info.index - 1).takeIf { it in posts.indices } }
                .toSet()
        }
    }
    // The reducer records the row a jump/reveal landed on; the list has to honour it.
    // Without this a page jump replaced the rows while the viewport stayed on the old
    // index, which read as "jumping to page 3 does nothing".
    // End-of-list prefetch: the footer button is the manual retry, but normal scrolling must
    // continue the thread by itself. The key is the page (or the appended row count when the
    // source has no page index), so each page fires once; `loadingPage` is the in-flight
    // guard and a recorded page error stops the automatic path until the reader retries.
    val autoLoadKey = state.pageIndex ?: posts.size
    var autoLoadedKey by remember(listState) { mutableStateOf<Int?>(null) }
    val nearBottom by remember(listState, posts.size) {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            lastVisible >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearBottom, state.hasNext, state.loadingPage, autoLoadKey, state.pageErrors.size) {
        if (!nearBottom || !state.hasNext || state.loadingPage != null) return@LaunchedEffect
        if (state.pageErrors.any { it.page >= (state.pageIndex ?: 1) }) return@LaunchedEffect
        if (autoLoadedKey == autoLoadKey) return@LaunchedEffect
        autoLoadedKey = autoLoadKey
        delay(200)
        onEvent(ThreadEvent.LoadNextPage)
    }
    val scrollRequest = state.scrollRequest
    LaunchedEffect(scrollRequest?.nonce) {
        val target = scrollRequest ?: return@LaunchedEffect
        val index = posts.indexOfFirst { it.id == target.postId }
        if (index < 0) return@LaunchedEffect
        if (motion.reducedMotion) {
            listState.scrollToItem(index + 1)
        } else {
            listState.animateScrollToItem(index + 1)
        }
    }
    // Reading position and 已读: the row the reader actually landed on becomes the anchor (so
    // re-entry resumes there) and the visible floors are reported once. Only the flat stream
    // reports — a tree or an in-topic search hit list has no floor index to resume into.
    val canReportRead = state.viewMode == ThreadViewMode.Flat && !state.topicSearch.active
    LaunchedEffect(listState, canReportRead) {
        if (!canReportRead) return@LaunchedEffect
        snapshotFlow<Pair<Int, List<Int>>?> {
            val info = listState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()?.index ?: return@snapshotFlow null
            val indices = info.visibleItemsInfo.map { it.index - 1 }
            (first - 1) to indices.filter { it in posts.indices }
        }
            .distinctUntilChanged()
            .collect { snapshot ->
                val (firstIndex, visible) = snapshot ?: return@collect
                val firstPost = posts.getOrNull(firstIndex)
                if (firstPost != null && state.anchorPostId != firstPost.id) {
                    onEvent(ThreadEvent.AnchorChanged(firstPost.id))
                }
                val unread = visible.mapNotNull { posts.getOrNull(it)?.id }
                    .filterNot { it in state.readPostIds }
                    .toSet()
                if (unread.isNotEmpty()) onEvent(ThreadEvent.MarkRead(unread))
            }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag(ThreadChannelsTestTags.ReaderFloors),
            // The rail owns this gutter, so no floor's actions can slide under it.
            contentPadding = PaddingValues(end = ThreadLayout.readerGutter),
        ) {
            item(key = "reader-title") {
                ReaderTitleBlock(state = state, onEvent = onEvent, onOpenProfile = onOpenProfile)
            }
            itemsIndexed(items = posts, key = { _, post -> post.id }) { index, post ->
                PostFloor(
                    post = post,
                    supportsLike = state.dialect.supportsLike,
                    likeLabel = state.dialect.likeLabel,
                    // The gutter keeps `#<floor>` on floor sources (including the OP row in
                    // previews) and the source's own `No.<id>` where there is no floor.
                    identityLabel = post.postLabel
                        ?: post.floor?.takeIf { it > 0 }?.let { "#$it" },
                    canReply = state.canCompose,
                    showsAuthorAvatar = state.dialect.supportsAuthorAvatars,
                    supportsPollVoting = state.dialect.supportsPollVoting,
                    supportsReport = state.dialect.supportsReport,
                    canQuote = state.canCompose && state.dialect.supportsQuote,
                    supportsNestedActions = state.dialect.supportsNestedActions,
                    nested = state.visibleNested(post),
                    nestedTotal = state.nestedTotal(post),
                    canLoadNested = state.canLoadMoreNested(post),
                    onOpenProfile = { authorId ->
                        state.header?.sourceId?.let { sourceId ->
                            onOpenProfile?.invoke(sourceId, authorId)
                        }
                    },
                    onQuoteRef = onOpenReference,
                    onEvent = onEvent,
                )
                // The board separates floors with whitespace, not rules.
            }
            item(key = "reader-footer") { ReaderFooter(state = state, onEvent = onEvent) }
        }
        // Board keeps both, stacked at the right edge: the `12 / 38` capsule names the
        // current floor (or page on a no-floor source), the rail below it shows where that
        // position sits. Neither the capsule nor the rail derives a position from a post id.
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                // The rail gets a fixed width so a wider label can never shift the track
                // sideways; the pill is capped to the same width below.
                .width(CounterColumnWidth)
                .padding(end = spacing.s12, top = spacing.s16, bottom = spacing.s24),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            FloorCounterPill(
                state = state,
                currentPost = posts.getOrNull(visiblePosts.minOrNull() ?: 0),
                // The counter names where the reader is; tapping it opens the same jump
                // dialog the filters and the `G` chord use. A source without jump support
                // keeps it as a plain label instead of a dead control.
                onOpen = if (state.dialect.supportsJump &&
                    state.jumpCapability?.accuracy != JumpAccuracy.UNSUPPORTED
                ) {
                    { onEvent(ThreadEvent.OpenJumpDialog) }
                } else {
                    null
                },
                modifier = Modifier.testTag(ThreadChannelsTestTags.FloorCounter),
            )
            if (posts.size > 1) {
                ThreadFloorRail(
                    posts = posts,
                    visibleIndices = visiblePosts,
                    onJump = { index ->
                        scope.launch {
                            if (motion.reducedMotion) {
                                listState.scrollToItem(index + 1)
                            } else {
                                listState.animateScrollToItem(index + 1)
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag(ThreadChannelsTestTags.FloorRail),
                )
            }
        }
    }
}

@Composable
internal fun ReaderToolbar(
    title: String,
    subtitle: String?,
    onBack: (() -> Unit)?,
    onRefresh: (() -> Unit)?,
    backContentDescription: String = "返回主题列表",
) {
    val colors = ThreadTheme.colors
    ThreadPaneHeader(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        backContentDescription = backContentDescription,
        showHairline = true,
        actions = if (onRefresh == null) {
            null
        } else {
            {
                ThreadIconButton(
                    contentDescription = "刷新主题",
                    onClick = onRefresh,
                    variant = ThreadIconButtonVariant.Plain,
                    size = ThreadIconButtonSize.Small,
                ) {
                    ThreadIcon(name = ThreadIconName.Refresh)
                }
            }
        },
    )
}
