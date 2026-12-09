package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadEmptyKind
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSkeleton
import ai.saniou.coreui.design.primitives.ThreadSkeletonRow
import ai.saniou.coreui.design.primitives.ThreadPaneHeader
import ai.saniou.coreui.design.tokens.LocalThreadReadingWidth
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.threadReadingMeasure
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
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
fun ThreadReaderHost(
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
    testTag: String = ThreadChannelsTestTags.Reader,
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

    ThreadReaderPane(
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
fun ThreadReaderPane(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    testTag: String = ThreadChannelsTestTags.Reader,
    backContentDescription: String = "返回主题列表",
) {
    val colors = ThreadTheme.colors
    val motion = ThreadTheme.motion
    val header = state.header
    val shift = with(LocalDensity.current) { ThreadLayout.readerSwapShift.roundToPx() }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .testTag(testTag),
    ) {
        ReaderToolbar(
            // Board crumb: board / topic. The large title lives in the body, so the bar keeps
            // the reader oriented without repeating the 30sp heading.
            title = header?.channelName?.takeIf { it.isNotBlank() }
                ?: header?.sourceName?.takeIf { it.isNotBlank() }
                ?: "阅读",
            subtitle = header?.title?.takeIf { it.isNotBlank() },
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
            label = "thread-reader-topic",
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

            state.phase == ThreadPhaseV2.Error && state.posts.isEmpty() -> ThreadEmpty(
                title = "楼层读取失败",
                message = state.errorMessage ?: "来源没有返回内容，原因未知。",
                kind = ThreadEmptyKind.Error,
                actionLabel = "重试",
                onAction = { onEvent(ThreadEventV2.Retry) },
                modifier = Modifier.align(Alignment.Center),
            )

            state.header == null -> ThreadEmpty(
                title = "没有可读取的主题",
                message = "选择左侧的一个主题后再打开阅读栏。",
                modifier = Modifier.align(Alignment.Center),
            )

            state.posts.isEmpty() -> ThreadEmpty(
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
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // The rail owns this gutter, so no floor's actions can slide under it.
            contentPadding = PaddingValues(end = ThreadLayout.readerGutter),
        ) {
            item(key = "reader-title") { ReaderTitleBlock(state = state, onEvent = onEvent) }
            itemsIndexed(items = posts, key = { _, post -> post.id }) { index, post ->
                PostFloor(
                    post = post,
                    canReply = state.canCompose,
                    supportsLike = state.dialect.supportsLike,
                    likeLabel = state.dialect.likeLabel,
                    nested = state.visibleNested(post),
                    nestedTotal = state.nestedTotal(post),
                    canLoadNested = state.canLoadMoreNested(post),
                    onEvent = onEvent,
                )
                // The board separates floors with whitespace, not rules.
            }
            item(key = "reader-footer") { ReaderFooter(state = state, onEvent = onEvent) }
        }
        // Board keeps both, stacked at the right edge: the `12 / 38` capsule names the
        // current floor, the rail below it shows where that floor sits. The capsule prints
        // only server-declared totals.
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                // No fixed width: the capsule is wider than the 16dp rail, so the column
                // takes the capsule's width and centres the rail under it. The list's own
                // end padding is what keeps content clear of both.
                .padding(end = spacing.s12, top = spacing.s16, bottom = spacing.s24),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            FloorCounterPill(
                current = posts.getOrNull(visiblePosts.minOrNull() ?: 0)?.floor,
                total = state.totalFloors,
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

/** `12 / 38`: current floor over the total the source declared, `12` alone when it did not. */
@Composable
private fun FloorCounterPill(current: Long?, total: Long?, modifier: Modifier = Modifier) {
    if (current == null) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val label = if (total != null) "$current / $total" else "$current"
    BasicText(
        text = label,
        style = typography.meta.copy(
            color = colors.inkSecondary,
            fontFeatureSettings = "tnum",
        ),
        modifier = modifier
            .clip(RoundedCornerShape(radii.full))
            .background(colors.surfaceRaised.copy(alpha = 0.92f))
            .border(1.dp, colors.hairline, RoundedCornerShape(radii.full))
            .padding(horizontal = spacing.s12, vertical = spacing.s4),
        maxLines = 1,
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

@Composable
private fun ReaderSkeleton() {
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(spacing.s24),
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        ThreadSkeleton(width = 320.dp, height = spacing.s24)
        ThreadSkeleton(width = 200.dp, height = spacing.s12)
        repeat(4) { ThreadSkeletonRow() }
    }
}

/**
 * Title block of contract §7.2: 32 above, 24 below, body gutter 16. The byline is the real
 * avatar + author + the original floor's own relative time, plus the thread's post total when
 * the payload reported one — never a computed "N 分钟前".
 */
@Composable
private fun ReaderTitleBlock(state: ThreadStateV2, onEvent: (ThreadEventV2) -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val header = state.header ?: return
    // The persisted 阅读宽度, when set; the 68-character ceiling is the fallback inside
    // `threadReadingMeasure`, so a preview or a host without preferences is unchanged.
    val measure = threadReadingMeasure(width = LocalThreadReadingWidth.current)
    val original = state.posts.firstOrNull { it.kind == PostKindV2.Original }
    val bylineTime = original?.timeLabel?.takeIf { it.isNotBlank() }
        ?: header.lastReplyLabel.orEmpty()
    val floorTotal = state.totalItems
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Board hero: a soft top-down wash behind the title, not a photo and not a card.
            .background(
                Brush.verticalGradient(
                    listOf(colors.accentSoft.copy(alpha = 0.85f), colors.surface),
                ),
            )
            .padding(start = spacing.s24, end = spacing.s24, top = spacing.s24, bottom = spacing.s16),
        verticalArrangement = Arrangement.spacedBy(spacing.s16),
    ) {
        BasicText(
            text = header.title.ifBlank { "无标题主题" },
            style = typography.display.copy(color = colors.ink),
            modifier = Modifier.widthIn(max = measure),
        )
        // Byline row: real avatar, name, the source's own time, then the action capsules on
        // the right — the board keeps the counts next to the author, not next to the title.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s12),
        ) {
            ThreadAvatar(name = header.authorName, size = ThreadLayout.avatarMedium)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                BasicText(
                    text = header.authorName.ifBlank { "匿名" },
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    if (bylineTime.isNotBlank()) add(bylineTime)
                    if (header.channelName.isNotBlank()) add("来自 ${header.channelName}")
                    if (floorTotal != null) add("共 $floorTotal 楼")
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    BasicText(
                        text = meta,
                        style = typography.meta.copy(
                            color = colors.inkMuted,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (header.replyCount > 0) {
                ReaderPill(text = "回复 ${compactCountThread(header.replyCount)}")
            }
            header.viewCount?.let { views ->
                ReaderPill(text = "浏览 ${compactCountThread(views)}")
            }
            ReaderPill(
                text = if (original?.saved == true) "已收藏" else "收藏",
                active = original?.saved == true,
                onClick = original?.let { { onEvent(ThreadEventV2.ToggleSaved(it.id)) } },
            )
        }
        if (header.tags.isNotEmpty()) {
            Row(
                modifier = Modifier.widthIn(max = measure),
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
            ) {
                header.tags.take(4).forEach { tag ->
                    ThreadChip(label = "#$tag", variant = ThreadChipVariant.Tag)
                }
            }
        }
    }
}

/** Board capsule: translucent surface, 1dp hairline, 12 radius; never a Material button. */
@Composable
private fun ReaderPill(text: String, active: Boolean = false, onClick: (() -> Unit)? = null) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    BasicText(
        text = text,
        style = typography.meta.copy(
            color = if (active) colors.accent else colors.inkSecondary,
            fontFeatureSettings = "tnum",
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(radii.full))
            .background(colors.surfaceRaised.copy(alpha = 0.72f))
            .border(1.dp, colors.hairline, RoundedCornerShape(radii.full))
            .then(
                if (onClick == null) Modifier else Modifier.clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
            )
            .padding(horizontal = spacing.s12, vertical = spacing.s6),
    )
}

/** 1.2k style shortening; the value is real, only the formatting is compact. */
internal fun compactCountThread(value: Long): String = when {
    value >= 10_000 -> "${value / 1000}k"
    value >= 1_000 -> String.format("%.1fk", value / 1000.0).replace(".0k", "k")
    else -> value.toString()
}

@Composable
private fun ReaderFooter(state: ThreadStateV2, onEvent: (ThreadEventV2) -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        val loading = state.loadingPage != null
        when {
            loading -> ThreadSkeletonRow()

            state.errorMessage != null -> {
                BasicText(
                    text = state.errorMessage,
                    style = ThreadTheme.typography.meta.copy(color = colors.danger),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                ThreadButton(
                    text = "重试",
                    onClick = { onEvent(ThreadEventV2.Retry) },
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                )
            }

            state.hasNext -> ThreadButton(
                text = "加载下一页",
                onClick = { onEvent(ThreadEventV2.LoadNextPage) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )

            else -> BasicText(
                text = "已经到底了",
                style = ThreadTheme.typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}
