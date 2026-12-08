package ai.saniou.thread.v3.pages.channels

import ai.saniou.coreui.v3.primitives.V3Avatar
import ai.saniou.coreui.v3.primitives.V3Button
import ai.saniou.coreui.v3.primitives.V3ButtonSize
import ai.saniou.coreui.v3.primitives.V3ButtonVariant
import ai.saniou.coreui.v3.primitives.V3Empty
import ai.saniou.coreui.v3.primitives.V3EmptyKind
import ai.saniou.coreui.v3.primitives.V3Hairline
import ai.saniou.coreui.v3.primitives.V3IconButton
import ai.saniou.coreui.v3.primitives.V3IconButtonSize
import ai.saniou.coreui.v3.primitives.V3IconButtonVariant
import ai.saniou.coreui.v3.primitives.V3Skeleton
import ai.saniou.coreui.v3.primitives.V3SkeletonRow
import ai.saniou.coreui.v3.primitives.V3Toolbar
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.coreui.v3.tokens.v3ReadingMeasure
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.v2.thread.PostKindV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadEventV2
import ai.saniou.thread.v2.thread.ThreadPhaseV2
import ai.saniou.thread.v2.thread.ThreadStateV2
import ai.saniou.thread.v2.thread.ThreadStoreV2
import ai.saniou.thread.v2.threadInitialStateV2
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Right column: the real reader for the selected topic.
 *
 * Stateful wrapper around the v2 `ThreadStoreV2`: opening a topic is the same `loadThread`
 * read the v2 reader performs, liking calls the same `setPostLiked` port, and the dock posts
 * through the same `sendReply` path (`TopicRepository`/`PostActionConnector` behind
 * `DomainThreadDependenciesV2`).
 */
@Composable
fun ThreadV3ReaderHost(
    topicId: String,
    sourceId: String,
    sourceName: String,
    accent: ThreadSourceV2,
    capabilities: SourceCapabilities,
    channelName: String,
    dependencies: ThreadDependenciesV2,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    /** Pane tag; a page that composes the reader in its own workspace names it locally. */
    testTag: String = V3ChannelsTestTags.Reader,
    backContentDescription: String = "返回主题列表",
) {
    val scope = rememberCoroutineScope()
    val initialState = remember(topicId, sourceId, channelName, capabilities) {
        threadInitialStateV2(
            topicId = topicId,
            sourceId = sourceId,
            sourceName = sourceName,
            accent = accent,
            capabilities = capabilities,
            channelName = channelName,
        )
    }
    val store = remember(dependencies, initialState) {
        ThreadStoreV2(dependencies = dependencies, scope = scope, initialState = initialState)
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    V3ReaderPane(
        state = state,
        onEvent = store::dispatch,
        modifier = modifier,
        onBack = onBack,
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
fun V3ReaderPane(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    testTag: String = V3ChannelsTestTags.Reader,
    backContentDescription: String = "返回主题列表",
) {
    val colors = ThreadV3Theme.colors
    val motion = ThreadV3Theme.motion
    val header = state.header
    val shift = with(LocalDensity.current) { ThreadV3Layout.readerSwapShift.roundToPx() }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(colors.surface)
            .testTag(testTag),
    ) {
        ReaderToolbar(
            title = header?.channelName?.takeIf { it.isNotBlank() }
                ?: header?.sourceName?.takeIf { it.isNotBlank() }
                ?: "阅读",
            subtitle = header?.sourceName?.takeIf { it.isNotBlank() && it != header.channelName },
            onBack = onBack,
            onRefresh = { onEvent(ThreadEventV2.Refresh) },
            backContentDescription = backContentDescription,
        )
        AnimatedContent(
            targetState = state,
            // Same topic ⇒ same content, so a floor, a like or a keystroke never re-runs the
            // swap; a different topic is a new content key and gets the 180ms transition.
            contentKey = { frame -> frame.header?.topicId },
            modifier = Modifier.fillMaxWidth().weight(1f),
            transitionSpec = {
                if (motion.reducedMotion) {
                    val fade = tween<Float>(motion.fadeMs(motion.standardMs))
                    fadeIn(fade) togetherWith fadeOut(fade)
                } else {
                    val fade = motion.tweenSpec<Float>(motion.standardMs, motion.easeInOutCubic)
                    val slide = motion.tweenSpec<IntOffset>(motion.standardMs, motion.easeInOutCubic)
                    (fadeIn(fade) + slideInVertically(slide) { shift }) togetherWith fadeOut(fade)
                }
            },
            label = "v3-reader-topic",
        ) { current ->
            ReaderBody(state = current, onEvent = onEvent, modifier = Modifier.fillMaxSize())
        }
        when {
            state.canCompose -> ComposerDock(state = state, onEvent = onEvent)
            state.isLocked -> LockedNotice()
        }
    }
}

@Composable
private fun ReaderBody(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        when {
            state.isInitialLoading -> ReaderSkeleton()

            state.phase == ThreadPhaseV2.Error && state.posts.isEmpty() -> V3Empty(
                title = "楼层读取失败",
                message = state.errorMessage ?: "来源没有返回内容，原因未知。",
                kind = V3EmptyKind.Error,
                actionLabel = "重试",
                onAction = { onEvent(ThreadEventV2.Retry) },
                modifier = Modifier.align(Alignment.Center),
            )

            state.header == null -> V3Empty(
                title = "没有可读取的主题",
                message = "选择左侧的一个主题后再打开阅读栏。",
                modifier = Modifier.align(Alignment.Center),
            )

            state.posts.isEmpty() -> V3Empty(
                title = "这个主题还没有楼层",
                message = "来源返回了空的楼层列表。刷新会重新请求第一页。",
                actionLabel = "刷新",
                onAction = { onEvent(ThreadEventV2.Refresh) },
                modifier = Modifier.align(Alignment.Center),
            )

            else -> ReaderFloors(state = state, onEvent = onEvent)
        }
    }
}

@Composable
private fun ReaderFloors(state: ThreadStateV2, onEvent: (ThreadEventV2) -> Unit) {
    val spacing = ThreadV3Theme.spacing
    val motion = ThreadV3Theme.motion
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
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            item(key = "reader-title") { ReaderTitleBlock(state = state) }
            itemsIndexed(items = posts, key = { _, post -> post.id }) { index, post ->
                PostFloor(
                    post = post,
                    canReply = state.canCompose,
                    supportsLike = state.dialect.supportsLike,
                    likeLabel = state.dialect.likeLabel,
                    onEvent = onEvent,
                )
                if (index < posts.lastIndex) V3Hairline()
            }
            item(key = "reader-footer") { ReaderFooter(state = state, onEvent = onEvent) }
        }
        if (posts.size > 1) {
            V3FloorRail(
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
                    .align(Alignment.CenterEnd)
                    .padding(end = spacing.s4, top = spacing.s24, bottom = spacing.s24)
                    .testTag(V3ChannelsTestTags.FloorRail),
            )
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
    val colors = ThreadV3Theme.colors
    V3Toolbar(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        backContentDescription = backContentDescription,
        actions = if (onRefresh == null) {
            null
        } else {
            {
                V3IconButton(
                    contentDescription = "刷新主题",
                    onClick = onRefresh,
                    variant = V3IconButtonVariant.Plain,
                    size = V3IconButtonSize.Small,
                ) {
                    BasicText(
                        text = "↻",
                        style = ThreadV3Theme.typography.bodyStrong.copy(color = colors.inkSecondary),
                    )
                }
            }
        },
    )
}

@Composable
private fun ReaderSkeleton() {
    val spacing = ThreadV3Theme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(spacing.s24),
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        V3Skeleton(width = 320.dp, height = spacing.s24)
        V3Skeleton(width = 200.dp, height = spacing.s12)
        repeat(4) { V3SkeletonRow() }
    }
}

/**
 * Title block of contract §7.2: 32 above, 24 below, body gutter 16. The byline is the real
 * avatar + author + the original floor's own relative time, plus the thread's post total when
 * the payload reported one — never a computed "N 分钟前".
 */
@Composable
private fun ReaderTitleBlock(state: ThreadStateV2) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val header = state.header ?: return
    val measure = v3ReadingMeasure()
    val originalTime = state.posts.firstOrNull { it.kind == PostKindV2.Original }?.timeLabel.orEmpty()
    val bylineTime = originalTime.ifBlank { header.lastReplyLabel.orEmpty() }
    val floorTotal = state.totalItems
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = spacing.s16, end = spacing.s16, top = spacing.s32, bottom = spacing.s24),
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        BasicText(
            text = header.title.ifBlank { "无标题主题" },
            style = typography.title.copy(color = colors.ink),
            modifier = Modifier.widthIn(max = measure),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            V3Avatar(name = header.authorName, size = ThreadV3Layout.avatarSmall)
            BasicText(
                text = header.authorName.ifBlank { "匿名" },
                style = typography.bodyStrong.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (bylineTime.isNotBlank()) {
                BasicText(
                    text = "· $bylineTime",
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                )
            }
            if (floorTotal != null) {
                BasicText(
                    text = "· 共 $floorTotal 楼",
                    style = typography.meta.copy(
                        color = colors.inkMuted,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        }
        if (header.tags.isNotEmpty()) {
            BasicText(
                text = header.tags.joinToString("  ") { "#$it" },
                style = typography.meta.copy(color = colors.inkSecondary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ReaderFooter(state: ThreadStateV2, onEvent: (ThreadEventV2) -> Unit) {
    val colors = ThreadV3Theme.colors
    val spacing = ThreadV3Theme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        val loading = state.loadingPage != null
        when {
            loading -> V3SkeletonRow()

            state.errorMessage != null -> {
                BasicText(
                    text = state.errorMessage,
                    style = ThreadV3Theme.typography.meta.copy(color = colors.danger),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                V3Button(
                    text = "重试",
                    onClick = { onEvent(ThreadEventV2.Retry) },
                    variant = V3ButtonVariant.Secondary,
                    size = V3ButtonSize.Small,
                )
            }

            state.hasNext -> V3Button(
                text = "加载下一页",
                onClick = { onEvent(ThreadEventV2.LoadNextPage) },
                variant = V3ButtonVariant.Ghost,
                size = V3ButtonSize.Small,
            )

            else -> BasicText(
                text = "已经到底了",
                style = ThreadV3Theme.typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}
