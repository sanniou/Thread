package ai.saniou.thread.v3.pages.channels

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
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadEventV2
import ai.saniou.thread.v2.thread.ThreadPhaseV2
import ai.saniou.thread.v2.thread.ThreadPostV2
import ai.saniou.thread.v2.thread.ThreadStateV2
import ai.saniou.thread.v2.thread.ThreadStoreV2
import ai.saniou.thread.v2.threadInitialStateV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Right column: the real reader for the selected topic.
 *
 * Stateful wrapper around the v2 `ThreadStoreV2`: opening a topic is the same
 * `loadThread` read the v2 reader performs, liking calls the same `setPostLiked`
 * port, and the dock posts through the same `sendReply` path
 * (`TopicRepository`/`PostActionConnector` behind `DomainThreadDependenciesV2`).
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
    )
}

/**
 * Stateless reader of contract §7.2: title block, floors separated by hairlines, body
 * capped at the 68-character measure, and one composer dock at the bottom.
 */
@Composable
fun V3ReaderPane(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadV3Theme.colors
    val header = state.header
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(colors.surface)
            .testTag(V3ChannelsTestTags.Reader),
    ) {
        ReaderToolbar(
            title = header?.channelName?.takeIf { it.isNotBlank() }
                ?: header?.sourceName?.takeIf { it.isNotBlank() }
                ?: "阅读",
            subtitle = header?.sourceName?.takeIf { it.isNotBlank() && it != header.channelName },
            onBack = onBack,
            onRefresh = { onEvent(ThreadEventV2.Refresh) },
        )
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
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

                header == null -> V3Empty(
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

                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    item(key = "reader-title") { ReaderTitleBlock(state = state) }
                    itemsIndexed(
                        items = state.posts,
                        key = { _, post -> post.id },
                    ) { index, post ->
                        PostFloor(
                            post = post,
                            position = index,
                            canReply = state.canCompose,
                            supportsLike = state.dialect.supportsLike,
                            onEvent = onEvent,
                        )
                        V3Hairline()
                    }
                    item(key = "reader-footer") { ReaderFooter(state = state, onEvent = onEvent) }
                }
            }
        }
        when {
            state.canCompose -> ComposerDock(state = state, onEvent = onEvent)
            state.isLocked -> LockedNotice()
        }
    }
}

@Composable
internal fun ReaderToolbar(
    title: String,
    subtitle: String?,
    onBack: (() -> Unit)?,
    onRefresh: (() -> Unit)?,
) {
    val colors = ThreadV3Theme.colors
    V3Toolbar(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        backContentDescription = "返回主题列表",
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

@Composable
private fun ReaderTitleBlock(state: ThreadStateV2) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val header = state.header ?: return
    val meta = listOfNotNull(
        header.authorName.takeIf { it.isNotBlank() },
        "${header.replyCount} 回复",
        header.lastReplyLabel?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s24, vertical = spacing.s20),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        BasicText(
            text = header.title.ifBlank { "无标题主题" },
            style = typography.title.copy(color = colors.ink),
        )
        BasicText(
            text = meta,
            style = typography.meta.copy(color = colors.inkMuted, fontFeatureSettings = "tnum"),
        )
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
private fun PostFloor(
    post: ThreadPostV2,
    position: Int,
    canReply: Boolean,
    supportsLike: Boolean,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s24, vertical = spacing.s16),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            if (post.floor != null) {
                BasicText(
                    text = "#${post.floor}",
                    style = typography.meta.copy(
                        color = colors.inkMuted,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
            BasicText(
                text = post.authorName.ifBlank { "匿名" },
                style = typography.bodyStrong.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            post.identityBadges.forEach { badge ->
                BasicText(
                    text = badge.label,
                    style = typography.label.copy(color = colors.accent),
                )
            }
            BasicText(
                text = post.timeLabel,
                style = typography.meta.copy(color = colors.inkMuted),
                maxLines = 1,
            )
            Spacer(modifier = Modifier.weight(1f))
            if (supportsLike) {
                V3Button(
                    text = if (post.likeCount > 0) "赞 ${post.likeCount}" else "赞",
                    onClick = { onEvent(ThreadEventV2.ToggleLike(post.id)) },
                    variant = if (post.liked) V3ButtonVariant.Secondary else V3ButtonVariant.Ghost,
                    size = V3ButtonSize.Small,
                )
            }
        }
        if (post.isDeleted) {
            BasicText(
                text = "该楼层已被删除。",
                style = typography.body.copy(color = colors.inkMuted),
            )
        } else {
            BasicText(
                text = post.body.ifBlank { "（空内容）" },
                style = typography.body.copy(color = colors.ink),
                modifier = Modifier.widthIn(max = ThreadV3Layout.readingMeasure),
            )
        }
        if (canReply) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
                V3Button(
                    text = "回复",
                    onClick = { onEvent(ThreadEventV2.ReplyTo(post.id)) },
                    variant = V3ButtonVariant.Ghost,
                    size = V3ButtonSize.Small,
                )
            }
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
