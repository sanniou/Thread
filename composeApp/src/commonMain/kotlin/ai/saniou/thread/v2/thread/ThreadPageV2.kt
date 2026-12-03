package ai.saniou.thread.v2.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.People
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSkeletonPost
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.primitives.ThreadTextFieldAppearanceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

private const val THREAD_PAGE_TAG = "v2-thread-page"
private const val LOAD_MORE_DWELL_MS = 500L
private const val READING_MEASURE_MAX = 720

/**
 * T4 / Thread reader.
 *
 * Reading header 56 → sticky filter bar 44 → centered 720dp reading column
 * (title block, OP, replies, paging footer) → one composer dock. The floor rail
 * appears only on desktop; the dock appears only when the dialect supports
 * replies and the thread is not locked.
 */
@Composable
fun ThreadPageV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onAuthorClick: ((String) -> Unit)? = null,
    /** Non-null only for PM topics on a source that can manage recipients. */
    onOpenParticipants: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val window = ThreadThemeV2.window
    val listState = rememberLazyListState()
    val headerItems = streamHeaderItemCount(state)

    LaunchedEffect(state.focusPostId) {
        val postId = state.focusPostId ?: return@LaunchedEffect
        val index = state.posts.indexOfFirst { it.id == postId }
        if (index >= 0) listState.animateScrollToItem(index + headerItems)
    }
    LaunchedEffect(listState, state.posts.size) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { index ->
                val post = state.posts.getOrNull(index - headerItems) ?: return@collect
                onEvent(ThreadEventV2.AnchorChanged(post.id))
                if (post.id !in state.readPostIds) {
                    onEvent(ThreadEventV2.MarkRead(setOf(post.id)))
                }
            }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(THREAD_PAGE_TAG),
    ) {
        Column(Modifier.fillMaxSize()) {
            ThreadReadingHeaderV2(
                state = state,
                onEvent = onEvent,
                onBack = onBack,
                onOpenParticipants = onOpenParticipants,
            )
            if (state.variant == ThreadVariantV2.Article) {
                ReadingProgressV2(state)
            }
            ThreadFilterBarV2(state = state, onEvent = onEvent)
            state.bannerMessage?.let { message ->
                ThreadBannerV2(
                    message = message,
                    actionLabel = "重试",
                    onAction = { onEvent(ThreadEventV2.Refresh) },
                )
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    ThreadStreamV2(
                        state = state,
                        listState = listState,
                        onEvent = onEvent,
                        onAuthorClick = onAuthorClick,
                    )
                }
                if (window.isDesktop || window.isStudio) {
                    ThreadFloorRailV2(state = state, onEvent = onEvent)
                }
            }
            when {
                state.isLocked -> ThreadLockedBannerV2()
                state.variant != ThreadVariantV2.Article &&
                    state.dialect.supportsComposer &&
                    state.header != null -> ComposerDockV2(state = state, onEvent = onEvent)
            }
        }

        if (state.jumpDialogOpen) {
            ThreadJumpDialogV2(state = state, onEvent = onEvent)
        }
        state.deleteTargetPostId?.let { postId ->
            ThreadDeleteDialogV2(
                post = state.post(postId),
                onDismiss = { onEvent(ThreadEventV2.DismissDelete) },
                onConfirm = { onEvent(ThreadEventV2.ConfirmDeletePost(postId)) },
            )
        }
    }
}

@Composable
private fun ThreadStreamV2(
    state: ThreadStateV2,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onEvent: (ThreadEventV2) -> Unit,
    onAuthorClick: ((String) -> Unit)? = null,
) {
    val spacing = ThreadThemeV2.spacing
    when {
        state.isInitialLoading -> Column(
            modifier = Modifier.fillMaxSize().padding(vertical = spacing.s4),
        ) {
            repeat(3) { ThreadSkeletonPost(modifier = Modifier.padding(horizontal = spacing.s5)) }
        }

        state.phase == ThreadPhaseV2.Error -> ThreadErrorState(
            title = "帖子加载失败",
            message = state.errorMessage,
            onRetry = { onEvent(ThreadEventV2.Retry) },
            modifier = Modifier.fillMaxWidth().padding(top = spacing.s8),
        )

        else -> LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = spacing.s5),
        ) {
            item(key = "thread-title") {
                ReadingColumnV2(state = state) {
                    ThreadTitleBlockV2(state = state)
                }
            }
            item(key = "thread-title-divider") { ThreadDivider() }
            val marker = state.reverseMarker
            if (marker != null) {
                item(key = "thread-reverse-marker") {
                    ReadingColumnV2(state = state) {
                        Text(
                            text = marker,
                            style = ThreadThemeV2.typography.micro,
                            color = ThreadThemeV2.colors.inkMuted,
                            modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
                        )
                    }
                }
            }
            if (state.hasPrevious) {
                item(key = "thread-load-previous") {
                    ReadingColumnV2(state = state) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            if (state.loadingPage == ThreadPageLoadV2.Previous) {
                                ThreadSpinner(size = 16.dp)
                            } else {
                                ThreadButton(
                                    onClick = { onEvent(ThreadEventV2.LoadPreviousPage) },
                                    text = "加载上一页",
                                    variant = ThreadButtonVariant.Quiet,
                                    size = ThreadButtonSize.Compact,
                                )
                            }
                        }
                    }
                }
            }
            items(state.posts, key = { it.id }) { post ->
                ReadingColumnV2(state = state) {
                    ThreadPostItemV2(
                        post = post,
                        state = state,
                        onEvent = onEvent,
                        onAuthorClick = onAuthorClick,
                    )
                }
            }
            if (state.posts.size <= 1 && !state.isInitialLoading) {
                item(key = "thread-empty-replies") {
                    ReadingColumnV2(state = state) {
                        ThreadEmptyState(
                            reason = ThreadEmptyReasonV2.NoContent,
                            title = "还没有回复",
                            body = if (state.poOnly) "只看楼主时没有更多楼层。" else "来抢沙发。",
                            primaryAction = if (state.canCompose && !state.poOnly) {
                                {
                                    ThreadButton(
                                        onClick = { onEvent(ThreadEventV2.StartReply) },
                                        text = "回复",
                                        size = ThreadButtonSize.Compact,
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
            state.pageErrors.forEach { failure ->
                item(key = "thread-page-error-${failure.page}") {
                    ReadingColumnV2(state = state) {
                        ThreadBannerV2(
                            message = "第 ${failure.page} 页加载失败：${failure.message}",
                            actionLabel = "重试",
                            onAction = { onEvent(ThreadEventV2.RetryPage(failure.page)) },
                        )
                    }
                }
            }
            item(key = "thread-footer") {
                ReadingColumnV2(state = state) {
                    ThreadFooterV2(state = state, onEvent = onEvent)
                }
            }
        }
    }
}

@Composable
private fun ThreadReadingHeaderV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
    onBack: (() -> Unit)?,
    onOpenParticipants: (() -> Unit)?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val header = state.header
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (onBack != null) {
            ThreadIconButton(
                contentDescription = "返回",
                onClick = onBack,
                size = ThreadIconButtonSizeV2.Compact,
            ) { Text("‹", style = typography.sectionTitle, color = colors.ink) }
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            if (header != null) {
                ThreadBadgeDot(tone = ThreadBadgeTone.Source, source = header.accent)
                Text(
                    text = header.sourceName,
                    style = typography.meta,
                    color = colors.inkSecondary,
                    maxLines = 1,
                )
                if (header.channelName.isNotBlank()) {
                    Text("›", style = typography.meta, color = colors.inkMuted)
                    Text(
                        text = header.channelName,
                        style = typography.meta,
                        color = colors.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("›", style = typography.meta, color = colors.inkMuted)
                Text(
                    text = header.title,
                    style = typography.label,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val op = state.posts.firstOrNull()
        if (op != null) {
            ThreadIconButton(
                contentDescription = if (op.saved) "取消收藏" else "收藏",
                onClick = { onEvent(ThreadEventV2.ToggleSaved(op.id)) },
                selected = op.saved,
                size = ThreadIconButtonSizeV2.Compact,
            ) { Text(if (op.saved) "★" else "☆", style = typography.sectionTitle) }
        }
        if (onOpenParticipants != null) {
            ThreadIconButton(
                contentDescription = "会话参与者",
                onClick = onOpenParticipants,
                size = ThreadIconButtonSizeV2.Compact,
                modifier = Modifier.testTag("pm-participants-button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.People,
                    contentDescription = null,
                    tint = colors.inkSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        ThreadIconButton(
            contentDescription = "分享",
            onClick = { onEvent(ThreadEventV2.ShareThread) },
            size = ThreadIconButtonSizeV2.Compact,
        ) { Text("⤴", style = typography.sectionTitle) }
        ThreadIconButton(
            contentDescription = "刷新",
            onClick = { onEvent(ThreadEventV2.Refresh) },
            loading = state.loadingPage == ThreadPageLoadV2.Refresh,
            size = ThreadIconButtonSizeV2.Compact,
        ) { Text("↻", style = typography.sectionTitle) }
        ThreadPopoverMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            items = buildList {
                if (state.firstUnreadPostId != null) {
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = "跳到首条未读",
                            onClick = { onEvent(ThreadEventV2.JumpToFirstUnread) },
                            shortcut = "Shift+L",
                        ),
                    )
                }
                if (state.dialect.supportsJump) {
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = "跳转楼层",
                            onClick = { onEvent(ThreadEventV2.OpenJumpDialog) },
                            shortcut = "G",
                        ),
                    )
                }
                if (state.dialect.showsNestedReplies) {
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = if (state.nestedVisible) "隐藏楼中楼" else "显示楼中楼",
                            onClick = { onEvent(ThreadEventV2.ToggleNestedVisible) },
                        ),
                    )
                }
            },
            anchor = {
                ThreadIconButton(
                    contentDescription = "更多操作",
                    onClick = { menuOpen = true },
                    size = ThreadIconButtonSizeV2.Compact,
                ) { Text("⋯", style = typography.sectionTitle) }
            },
        )
    }
}

@Composable
private fun ReadingProgressV2(state: ThreadStateV2) {
    val fraction = (state.page.toFloat() / state.totalPages.coerceAtLeast(1)).coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(2.dp).background(ThreadThemeV2.colors.hairline)) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .background(ThreadThemeV2.colors.accent),
        )
    }
}

@Composable
private fun ThreadFilterBarV2(
    state: ThreadStateV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val dialect = state.dialect
    val focusFloor = state.focusPostId?.let { state.post(it)?.floor }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ThreadThemeV2.window.panes.filterBarHeight)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = "全部回复 ${state.header?.replyCount ?: 0}",
            style = typography.label,
            color = colors.inkSecondary,
            maxLines = 1,
        )
        if (dialect.supportsPoOnly) {
            ThreadChip(
                label = "只看楼主",
                selected = state.poOnly,
                onClick = { onEvent(ThreadEventV2.TogglePoOnly) },
            )
        }
        if (dialect.supportsReverse) {
            ThreadChip(
                label = "倒序",
                selected = state.reverse,
                onClick = { onEvent(ThreadEventV2.ToggleReverse) },
            )
        }
        if (dialect.showsNestedReplies) {
            ThreadChip(
                label = "含楼中楼",
                selected = state.nestedVisible,
                onClick = { onEvent(ThreadEventV2.ToggleNestedVisible) },
            )
        }
        Spacer(Modifier.width(spacing.s4))
        if (dialect.supportsJump) {
            ThreadChip(
                label = "#${focusFloor ?: 1} / ${state.totalFloors}",
                onClick = { onEvent(ThreadEventV2.OpenJumpDialog) },
            )
        }
    }
}

@Composable
private fun ThreadTitleBlockV2(state: ThreadStateV2) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val header = state.header ?: return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.s7, bottom = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = header.title,
            style = typography.threadTitle,
            color = colors.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(
                text = header.authorName,
                style = typography.meta,
                color = colors.inkSecondary,
                maxLines = 1,
            )
            Text("·", style = typography.meta, color = colors.inkMuted)
            Text(
                text = "${header.replyCount} 回复",
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
            header.viewCount?.let { views ->
                Text("·", style = typography.meta, color = colors.inkMuted)
                Text(
                    text = "$views 浏览",
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
            header.lastReplyLabel?.let { last ->
                Text("·", style = typography.meta, color = colors.inkMuted)
                Text(
                    text = "最后回复 $last",
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (header.tags.isNotEmpty() || state.poOnly || state.reverse) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                header.tags.take(4).forEach { ThreadTag(text = it) }
                if (state.poOnly) ThreadTag(text = "只看楼主")
                if (state.reverse) ThreadTag(text = "倒序")
            }
        }
    }
}

@Composable
private fun ThreadFooterV2(state: ThreadStateV2, onEvent: (ThreadEventV2) -> Unit) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    LaunchedEffect(state.page, state.hasNext, state.loadingPage, state.pageErrors.size) {
        val blocked = state.pageErrors.any { it.page == state.page + 1 }
        if (state.hasNext && state.loadingPage == null && !blocked) {
            delay(LOAD_MORE_DWELL_MS)
            onEvent(ThreadEventV2.LoadNextPage)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(vertical = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when {
            state.loadingPage == ThreadPageLoadV2.Next -> {
                ThreadSpinner(size = 16.dp)
                Spacer(Modifier.width(spacing.s3))
                Text("加载中…", style = typography.meta, color = colors.inkMuted)
            }

            state.hasNext -> Text(
                text = "上拉加载更多",
                style = typography.meta,
                color = colors.inkMuted,
            )

            else -> Text("没有更多回复了", style = typography.meta, color = colors.inkMuted)
        }
    }
}

@Composable
private fun ThreadJumpDialogV2(state: ThreadStateV2, onEvent: (ThreadEventV2) -> Unit) {
    ThreadSheetScaffold(
        title = "跳转楼层",
        subtitle = "第 1–${state.totalFloors} 楼",
        onDismiss = { onEvent(ThreadEventV2.DismissJumpDialog) },
        actions = {
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.DismissJumpDialog) },
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = { onEvent(ThreadEventV2.SubmitJump) },
                text = "跳转",
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        ThreadTextField(
            value = state.jumpInput,
            onValueChange = { onEvent(ThreadEventV2.JumpInputChanged(it)) },
            label = "楼层",
            placeholder = "#12",
            error = state.jumpError,
            singleLine = true,
            imeAction = ImeAction.Go,
            onImeAction = { onEvent(ThreadEventV2.SubmitJump) },
            appearance = ThreadTextFieldAppearanceV2.Boxed,
        )
    }
}

@Composable
private fun ThreadDeleteDialogV2(
    post: ThreadPostV2?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    ThreadSheetScaffold(
        title = "删除这条回复？",
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
            ThreadButton(
                onClick = onConfirm,
                text = "删除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        Text(
            text = post?.let { "${it.authorName} · ${it.floor?.toString()?.let { floor -> "#$floor" } ?: "回复"}" }
                ?: "该回复",
            style = ThreadThemeV2.typography.uiBody,
            color = colors.inkSecondary,
            modifier = Modifier.padding(vertical = spacing.s3),
        )
    }
}

/**
 * C18 report sheet: the server's flag reasons plus an optional message.
 *
 * The thread reducer is untouched: `ThreadScreenV2` intercepts the post-menu
 * report event and opens this sheet instead of firing the report effect, so the
 * reader can choose a reason. A source that exposes no reasons still submits
 * with the server default (the adapter falls back to its first flag reason).
 */
@Composable
internal fun ThreadReportDialogV2(
    post: ThreadPostV2?,
    reasons: List<ReportReasonV2>,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (reasonId: Int?, message: String) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    var selectedId by remember(reasons) { mutableStateOf(reasons.firstOrNull()?.id) }
    var message by remember { mutableStateOf("") }
    val selectedReason = reasons.firstOrNull { it.id == selectedId }
    val messageRequired = selectedReason?.requiresMessage == true && message.isBlank()

    ThreadSheetScaffold(
        title = "举报",
        subtitle = post?.let {
            it.authorName + " · " + (it.floor?.let { floor -> "#$floor" } ?: "回复")
        },
        onDismiss = onDismiss,
        actions = {
            ThreadButton(
                onClick = onDismiss,
                text = "取消",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !loading,
            )
            ThreadButton(
                onClick = { onSubmit(selectedId, message) },
                text = "提交举报",
                size = ThreadButtonSize.Compact,
                loading = loading,
                enabled = !messageRequired,
            )
        },
    ) {
        Text(
            text = "举报理由",
            style = typography.uiBody,
            color = colors.inkSecondary,
            modifier = Modifier.padding(top = spacing.s3, bottom = spacing.s1),
        )
        if (loading && reasons.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                modifier = Modifier.padding(vertical = spacing.s2),
            ) {
                ThreadSpinner(size = 16.dp)
                Text(
                    text = "正在加载举报理由…",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        } else if (reasons.isEmpty()) {
            Text(
                text = "该来源未提供举报理由，提交后将由服务器选择默认理由。",
                style = typography.meta,
                color = colors.inkMuted,
                modifier = Modifier.padding(vertical = spacing.s2),
            )
        } else {
            reasons.forEach { reason ->
                ThreadChip(
                    label = reason.label,
                    onClick = { selectedId = reason.id },
                    selected = selectedId == reason.id,
                    enabled = !loading,
                    modifier = Modifier.padding(vertical = spacing.s1),
                )
            }
        }
        ThreadTextField(
            value = message,
            onValueChange = { message = it },
            label = if (selectedReason?.requiresMessage == true) "补充说明" else "补充说明（可选）",
            placeholder = "说明举报原因",
            helper = if (selectedReason?.requiresMessage == true) "该理由需要补充说明" else null,
            singleLine = false,
            enabled = !loading,
            maxLength = 500,
            appearance = ThreadTextFieldAppearanceV2.Boxed,
            modifier = Modifier.padding(top = spacing.s3),
        )
        error?.let { text ->
            Text(
                text = text,
                style = typography.meta,
                color = colors.danger,
                modifier = Modifier.padding(top = spacing.s2),
            )
        }
    }
}

@Composable
private fun ThreadBannerV2(
    message: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.warnSoft)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.uiBody,
            color = colors.warn,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            ThreadButton(
                onClick = onAction,
                text = actionLabel,
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

@Composable
private fun ThreadLockedBannerV2() {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(colors.surfaceSunken)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "本帖已锁定，无法回复",
            style = ThreadThemeV2.typography.uiBody,
            color = colors.inkSecondary,
        )
    }
}

/** Centers the reading column and caps it at 720dp (42em). */
@Composable
private fun ReadingColumnV2(
    state: ThreadStateV2,
    content: @Composable () -> Unit,
) {
    val gutter = if (ThreadThemeV2.window.isPhone) {
        ThreadThemeV2.spacing.gutterPagePhone
    } else {
        ThreadThemeV2.spacing.s8
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = READING_MEASURE_MAX.dp)
                .fillMaxWidth()
                .padding(horizontal = gutter),
        ) {
            content()
        }
    }
}

/** Title + divider + optional reverse marker + optional previous-page row. */
private fun streamHeaderItemCount(state: ThreadStateV2): Int {
    var count = 2
    if (state.reverseMarker != null) count += 1
    if (state.hasPrevious) count += 1
    return count
}
