package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadPaneHeader
import ai.saniou.coreui.components.primitives.ThreadToastHostState
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.feature.dialect.PostIdentity
import ai.saniou.thread.feature.thread.ThreadDependencies
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadPost
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.thread.ThreadJumpDialog
import ai.saniou.thread.feature.thread.ThreadStore
import ai.saniou.thread.feature.thread.ShowNotice
import ai.saniou.thread.feature.thread.openThreadReference
import ai.saniou.thread.feature.threadInitialState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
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
    toastHost: ThreadToastHostState? = null,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    /** Opens a real user profile as (sourceId, userId); null keeps author taps inert. */
    onOpenProfile: ((String, String) -> Unit)? = null,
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
                    openThreadReference(
                        dependencies = dependencies,
                        state = { store.state.value },
                        scope = scope,
                        refId = ref,
                        onEvent = store::dispatch,
                    )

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
                ReaderBody(
                    state = current,
                    onEvent = onEvent,
                    onOpenProfile = onOpenProfile,
                    onOpenReference = onOpenReference,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            when {
                state.canCompose -> ComposerDock(state = state, onEvent = onEvent)
                state.isLocked -> LockedNotice()
            }
        }
        // The title menu's jump reuses the reducer's own dialog; without this host it would
        // be an event that changed a flag nobody draws.
        if (state.jumpDialogOpen) {
            ThreadJumpDialog(state = state, onEvent = onEvent)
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
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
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

/**
 * Compact `12 / 38` current floor over its declared total, or `3/52` on a source whose
 * replies have no floor (NMB). The pill slot is ~36dp wide, so no `页` suffix is drawn;
 * [readerCounterDescription] carries the full wording for talkback/tooltip. The label
 * never prints a post id as a number.
 */
private val CounterColumnWidth = 64.dp

internal fun readerCounterLabel(state: ThreadState, currentPost: ThreadPost?): String? =
    if (state.identity == PostIdentity.ThreadNo) {
        val page = state.pageIndex ?: return null
        state.totalPages?.takeIf { it > 0 }?.let { "$page/$it" } ?: "$page"
    } else {
        val floor = currentPost?.floor?.takeIf { it > 0 } ?: return null
        state.totalFloors?.let { "$floor / $it" } ?: "$floor"
    }

/** Full spoken wording of [readerCounterLabel]; the pill prints the compact form. */
internal fun readerCounterDescription(state: ThreadState, currentPost: ThreadPost?): String? =
    if (state.identity == PostIdentity.ThreadNo) {
        val page = state.pageIndex ?: return null
        state.totalPages?.takeIf { it > 0 }?.let { "第 $page 页，共 $it 页" } ?: "第 $page 页"
    } else {
        val floor = currentPost?.floor?.takeIf { it > 0 } ?: return null
        state.totalFloors?.let { "第 $floor 楼，共 $it 楼" } ?: "第 $floor 楼"
    }

@Composable
private fun FloorCounterPill(
    state: ThreadState,
    currentPost: ThreadPost?,
    modifier: Modifier = Modifier,
) {
    val label = readerCounterLabel(state, currentPost) ?: return
    val description = readerCounterDescription(state, currentPost) ?: label
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    BasicText(
        text = label,
        style = typography.meta.copy(
            color = colors.inkSecondary,
            fontFeatureSettings = "tnum",
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            // The compact label fits the 36dp slot the fixed column leaves; the full
            // wording (`第 3 页，共 52 页`) stays available as the tooltip/talkback label.
            .semantics { contentDescription = description }
            // A stable cap: a wider label must never widen the column and move the rail.
            .widthIn(max = CounterColumnWidth)
            .clip(RoundedCornerShape(radii.full))
            .background(colors.surfaceRaised.copy(alpha = 0.92f))
            .border(1.dp, colors.hairline, RoundedCornerShape(radii.full))
            .padding(horizontal = spacing.s8, vertical = spacing.s4),
    )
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
