package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadSkeletonPost
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.block.BlockedRowsBannerV2
import ai.saniou.thread.v2.block.ProvideBlockRevealV2
import ai.saniou.thread.v2.block.rememberBlockRevealV2
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.primitives.rememberThreadTextInputFocusTrackerV2
import ai.saniou.coreui.v2.primitives.ThreadDivider
import kotlinx.coroutines.flow.distinctUntilChanged

private const val THREAD_PAGE_TAG = "v2-thread-page"
internal const val THREAD_STREAM_TAG = "v2-thread-stream"
private const val READING_MEASURE_MAX = 720

/**
 * T4 / Thread reader.
 *
 * Reading header 56 → sticky filter bar 44 → centered 720dp reading column
 * (title block, OP, replies, paging footer) → one composer dock. The floor rail
 * appears only on desktop; the dock appears only when the dialect supports
 * replies and the thread is not locked.
 *
 * The list scrolls through [ThreadStateV2.scrollRequest], not through a raw focus id, so
 * prepending an earlier window can restore the reader's anchor even when the anchor post did
 * not change. A loading or failed window never unmounts the loaded header/posts.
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
    /**
     * Opens a 相关话题. The host owns the route grammar, so the page only reports the topic id
     * the footer row carried; null keeps the footer rows inert rather than guessing a route.
     */
    onOpenTopic: ((String) -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val window = ThreadThemeV2.window
    val listState = rememberLazyListState()
    // The reading pane owns G / Shift+L, the two chords its own menu advertises.
    // Focus is requested on entry, and an unconsumed key still bubbles to the shell,
    // so ⌘K / Esc / F5 keep working while the pane sits under the pointer.
    val pageFocus = remember { FocusRequester() }
    val textInputFocus = rememberThreadTextInputFocusTrackerV2()
    LaunchedEffect(Unit) { runCatching { pageFocus.requestFocus() } }
    // A sheet takes focus when it opens, so closing it leaves focus nowhere: without
    // this the reader's `G` / `Shift+L` / arrow keys stop working after the first
    // dialog. Re-arm the page as soon as the last overlay is gone.
    val overlayOpen = state.jumpDialogOpen ||
        state.watchSheetOpen ||
        state.deleteTargetPostId != null ||
        state.boostComposer.open ||
        state.boostDeleteTarget != null ||
        state.boostFlagTarget != null
    LaunchedEffect(overlayOpen) {
        if (!overlayOpen) runCatching { pageFocus.requestFocus() }
    }
    val headerItems = streamHeaderItemCount(state)
    // One reveal state for the whole page: the banner's reveal-all and a single floor's
    // 显示 button drive the same holder, so the count and the rows can never disagree.
    val blockReveal = rememberBlockRevealV2()

    LaunchedEffect(state.scrollRequest?.nonce) {
        val request = state.scrollRequest ?: return@LaunchedEffect
        val index = state.posts.indexOfFirst { it.id == request.postId }
        if (index >= 0) listState.animateScrollToItem(index + headerItems)
    }
    LaunchedEffect(listState, state.posts.size, state.viewMode, state.topicSearch.active) {
        // The flat stream is not mounted in 树形 or result mode; indexing its rows from this
        // list would mark posts the reader cannot see.
        if (state.viewMode != ThreadViewModeV2.Flat || state.topicSearch.active) {
            return@LaunchedEffect
        }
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
            .focusRequester(pageFocus)
            .focusable()
            .onKeyEvent { event -> threadShortcutsV2(state, event, onEvent, textInputFocus.isFocused) }
            .testTag(THREAD_PAGE_TAG),
    ) {
        Column(Modifier.fillMaxSize()) {
            ThreadReadingHeaderV2(
                state = state,
                onEvent = onEvent,
                onBack = onBack,
                onOpenParticipants = onOpenParticipants,
            )
            if (state.sourceMode) ThreadSourceEditorTabV2(state = state, onEvent = onEvent)
            if (state.variant == ThreadVariantV2.Article) {
                ReadingProgressV2(state)
            }
            ThreadFilterBarV2(state = state, onEvent = onEvent)
            state.bookmarkUpdate?.let { offer ->
                ThreadBookmarkUpdateStripV2(offer = offer, onEvent = onEvent)
            }
            state.bannerMessage?.let { message ->
                ThreadBannerV2(
                    message = message,
                    actionLabel = "重试",
                    onAction = { onEvent(ThreadEventV2.Refresh) },
                )
            }
            BlockedRowsBannerV2(
                hidden = state.blockedCount,
                revealedAll = blockReveal.revealAll,
                onToggle = blockReveal::toggleAll,
            )
            Row(Modifier.weight(1f).fillMaxWidth()) {
                if (state.sourceMode) {
                    ThreadSourceActivityBarV2(state = state, onEvent = onEvent)
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    ProvideBlockRevealV2(blockReveal) {
                        ThreadStreamV2(
                            state = state,
                            listState = listState,
                            onEvent = onEvent,
                            onAuthorClick = onAuthorClick,
                            onOpenTopic = onOpenTopic,
                        )
                    }
                }
                if (window.isDesktop || window.isStudio) {
                    ThreadFloorRailV2(state = state, onEvent = onEvent)
                }
            }
            if (state.sourceMode) ThreadSourceStatusBarV2(state)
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
        if (state.watchSheetOpen) {
            ThreadWatchSheetV2(state = state, onEvent = onEvent)
        }
        state.deleteTargetPostId?.let { postId ->
            ThreadDeleteDialogV2(
                post = state.post(postId),
                onDismiss = { onEvent(ThreadEventV2.DismissDelete) },
                onConfirm = { onEvent(ThreadEventV2.ConfirmDeletePost(postId)) },
            )
        }

        // Boost overlays. They read their target from state by id, so a refresh that dropped
        // the row closes them instead of showing a ghost.
        val composer = state.boostComposer
        if (composer.open) {
            BoostComposerSheetV2(
                composer = composer,
                post = state.post(composer.postId),
                onTextChanged = { onEvent(ThreadEventV2.BoostTextChanged(it)) },
                onDismiss = { onEvent(ThreadEventV2.DismissBoostComposer) },
                onSubmit = { onEvent(ThreadEventV2.SubmitBoost) },
            )
        }
        state.boostDeleteTarget?.let { ref ->
            BoostDeleteDialogV2(
                boost = state.boost(ref),
                onDismiss = { onEvent(ThreadEventV2.DismissDeleteBoost) },
                onConfirm = { onEvent(ThreadEventV2.ConfirmDeleteBoost(ref)) },
            )
        }
        state.boostFlagTarget?.let { ref ->
            BoostFlagSheetV2(
                boost = state.boost(ref),
                reasons = state.boostFlagReasons,
                loading = state.boostFlagSending || state.boostFlagReasonsLoading,
                error = state.boostFlagError,
                onDismiss = { onEvent(ThreadEventV2.DismissBoostFlag) },
                onSubmit = { flagTypeId, message ->
                    onEvent(ThreadEventV2.SubmitBoostFlag(ref, flagTypeId, message))
                },
            )
        }
    }
}

@Composable
private fun ThreadStreamV2(
    state: ThreadStateV2,
    listState: LazyListState,
    onEvent: (ThreadEventV2) -> Unit,
    onAuthorClick: ((String) -> Unit)? = null,
    onOpenTopic: ((String) -> Unit)? = null,
) {
    val spacing = ThreadThemeV2.spacing
    when {
        // 搜索 / 树形是流级别的替代视图：它们自己加载与报错，不借用平铺流的分页骨架。
        state.topicSearch.active -> ThreadTopicSearchResultsV2(state = state, onEvent = onEvent)
        state.viewMode == ThreadViewModeV2.Tree -> ThreadTreeV2(
            state = state,
            listState = listState,
            onEvent = onEvent,
        )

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
            modifier = Modifier.fillMaxSize().testTag(THREAD_STREAM_TAG),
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
                        Column(Modifier.fillMaxWidth()) {
                            state.windowError?.takeIf { it.earlier }?.let { failure ->
                                ThreadBannerV2(
                                    message = "更早的楼层加载失败：${failure.message}",
                                    actionLabel = "重试",
                                    onAction = { onEvent(ThreadEventV2.RetryWindow(earlier = true)) },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                if (state.loadingPage == ThreadPageLoadV2.Previous) {
                                    ThreadSpinner(size = 16.dp)
                                } else {
                                    ThreadButton(
                                        onClick = { onEvent(ThreadEventV2.LoadPreviousPage) },
                                        text = "加载更早的楼层",
                                        variant = ThreadButtonVariant.Quiet,
                                        size = ThreadButtonSize.Compact,
                                    )
                                }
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
                    if (onOpenTopic != null) {
                        ThreadSuggestedTopicsV2(
                            topics = state.suggestedTopics,
                            onOpenTopic = onOpenTopic,
                        )
                    }
                }
            }
        }
    }
}

/** Centers the reading column and caps it at 720dp (42em). */
@Composable
internal fun ReadingColumnV2(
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

/** Title + divider + optional reverse marker + optional previous-window row. */
private fun streamHeaderItemCount(state: ThreadStateV2): Int {
    var count = 2
    if (state.reverseMarker != null) count += 1
    if (state.hasPrevious) count += 1
    return count
}

/**
 * 更新收藏 strip.
 *
 * Shown only when the stored bookmark floor is behind a floor the reader really
 * loaded. 更新收藏 writes the new floor (and the newest loaded post id) into the
 * bookmark row; 不用了 dismisses the offer for this visit without writing.
 */
@Composable
private fun ThreadBookmarkUpdateStripV2(
    offer: BookmarkUpdateOfferV2,
    onEvent: (ThreadEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceSunken)
            .padding(horizontal = spacing.s5, vertical = spacing.s2)
            .testTag("v2-thread-bookmark-update"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = "收藏停在 #${offer.storedFloor} 楼，最新 #${offer.newestFloor} 楼",
            style = typography.uiBody,
            color = colors.inkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = { onEvent(ThreadEventV2.DismissBookmarkUpdate) },
            text = "不用了",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
        ThreadButton(
            onClick = { onEvent(ThreadEventV2.UpdateBookmarkFloor) },
            text = "更新收藏",
            size = ThreadButtonSize.Compact,
        )
    }
}

/**
 * Reading-pane chords.
 *
 * [ThreadPageHeaderV2] advertises `G` (跳转楼层) and `Shift+L` (跳到首条未读) in its
 * overflow menu; before this handler existed the labels named keys nothing
 * listened for. Only unmodified (or shift-only) chords are taken, and never while
 * a text field is focused, so typing in the composer or the in-topic search field
 * is untouched. Everything else returns false and bubbles to the shell.
 */
private fun threadShortcutsV2(
    state: ThreadStateV2,
    event: KeyEvent,
    onEvent: (ThreadEventV2) -> Unit,
    textInputFocused: Boolean,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.isCtrlPressed || event.isMetaPressed) return false
    if (textInputFocused) return false
    return when {
        event.key == Key.J || event.key == Key.DirectionDown -> {
            onEvent(ThreadEventV2.FocusAdjacentPost(delta = 1))
            true
        }

        event.key == Key.K || event.key == Key.DirectionUp -> {
            onEvent(ThreadEventV2.FocusAdjacentPost(delta = -1))
            true
        }

        event.key == Key.MoveHome -> {
            onEvent(ThreadEventV2.FocusFirstPost)
            true
        }

        event.key == Key.MoveEnd -> {
            onEvent(ThreadEventV2.FocusLastPost)
            true
        }

        // Enter opens the focused floor's body (the spec's "focus/expand" on T).
        (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
            state.focusPostId != null -> {
            onEvent(ThreadEventV2.ToggleBodyExpanded(state.focusPostId))
            true
        }

        event.key == Key.G && !event.isShiftPressed -> {
            if (!state.dialect.supportsJump) return false
            onEvent(ThreadEventV2.OpenJumpDialog)
            true
        }

        event.key == Key.L && event.isShiftPressed -> {
            if (state.firstUnreadPostId == null) return false
            onEvent(ThreadEventV2.JumpToFirstUnread)
            true
        }

        else -> false
    }
}
