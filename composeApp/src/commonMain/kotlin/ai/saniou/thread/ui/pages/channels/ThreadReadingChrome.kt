package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadSegmented
import ai.saniou.coreui.design.primitives.ThreadSurface
import androidx.compose.foundation.verticalScroll
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.dialect.PostIdentity
import ai.saniou.thread.feature.thread.BookmarkUpdateOffer
import ai.saniou.thread.feature.thread.SetThreadViewFilter
import ai.saniou.thread.feature.thread.ThreadEvent
import ai.saniou.thread.feature.thread.ThreadOrder
import ai.saniou.thread.feature.thread.ThreadReadingState
import ai.saniou.thread.feature.thread.ThreadReadingTypeScaleState
import ai.saniou.thread.feature.thread.ThreadState
import ai.saniou.thread.feature.thread.ThreadTopicView
import ai.saniou.thread.feature.thread.ThreadViewFilter
import ai.saniou.thread.feature.thread.ThreadViewMode
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal const val TOC_PANEL_TAG = "thread-toc-panel"
internal const val TOC_FAB_TAG = "thread-toc-fab"
internal const val TOC_PANEL_MIN_WIDTH_DP = 1336
internal const val TYPE_SCALE_DOWN_TAG = "thread-type-scale-down"
internal const val TYPE_SCALE_VALUE_TAG = "thread-type-scale-value"
internal const val TYPE_SCALE_UP_TAG = "thread-type-scale-up"
internal const val LIVE_NEW_REPLIES_TAG = "thread-live-new-replies"
internal const val LIVE_NOTICE_TAG = "thread-live-notice"
internal const val THREAD_TREE_TAG = "thread-thread-tree"
internal const val THREAD_TOPIC_SEARCH_TAG = "thread-thread-topic-search"
internal const val TOPIC_SEARCH_FIELD_TAG = "thread-topic-search-field"
internal const val THREAD_STREAM_TAG = "thread-thread-stream"

/**
 * 目录: the DiscoTOC outline of the OP's headings.
 *
 * A tap asks the page to scroll to the OP and marks the heading in the body; the body is one
 * rendered text run, so the outline can only jump to the post, never to a text offset.
 */
@Composable
internal fun ThreadTocPanel(
    headings: List<ai.saniou.thread.feature.thread.ThreadHeading>,
    activeHeading: ai.saniou.thread.feature.thread.ThreadHeading?,
    onSelect: (ai.saniou.thread.feature.thread.ThreadHeading) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadSurface(
        modifier = modifier.width(232.dp).testTag(TOC_PANEL_TAG),
        level = ThreadSurfaceLevel.Raised,
        contentPadding = spacing.s12,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = "目录",
                style = typography.label.copy(color = colors.ink),
            )
            ThreadChip(
                label = "${headings.size} 节",
                variant = ThreadChipVariant.Tag,
            )
            Spacer(Modifier.weight(1f))
            ThreadIconButton(
                contentDescription = "收起目录",
                onClick = onClose,
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Small,
            ) {
                ThreadIcon(name = ThreadIconName.Close, size = ThreadLayout.iconSmall)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            headings.forEach { heading ->
                val active = heading == activeHeading
                BasicText(
                    text = heading.text,
                    style = (if (heading.level <= 2) typography.meta else typography.label).copy(
                        color = if (active) colors.accent else colors.inkSecondary,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                        .background(if (active) colors.accentSoft else colors.surface)
                        .clickable(role = Role.Button) { onSelect(heading) }
                        .padding(
                            start = spacing.s8 + ((heading.level - 1).coerceIn(0, 4) * 10).dp,
                            end = spacing.s8,
                            top = spacing.s6,
                            bottom = spacing.s6,
                        ),
                )
            }
        }
    }
}

/** The TOC entry point when the window is too narrow for the side panel. */
@Composable
internal fun ThreadTocFab(
    headings: List<ai.saniou.thread.feature.thread.ThreadHeading>,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreadIconButton(
        contentDescription = "目录，共 ${headings.size} 节",
        onClick = onOpen,
        variant = ThreadIconButtonVariant.Tonal,
        size = ThreadIconButtonSize.Medium,
        modifier = modifier.testTag(TOC_FAB_TAG),
    ) {
        ThreadIcon(name = ThreadIconName.Toc, size = ThreadLayout.iconSmall)
    }
}

/**
 * Filter bar above the stream: reply count, the dialect's own filters, the Q&A order switch,
 * the reading-scope type scale, immersive mode and the jump chip.
 */
@Composable
internal fun ThreadFilterBar(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    reading: ThreadReadingState,
    onToggleImmersive: () -> Unit,
    readingTypeScale: ThreadReadingTypeScaleState?,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val dialect = state.dialect
    val focusFloor = state.focusPostId?.let { state.post(it)?.floor }
    val flatStream = !dialect.supportsNestedTree || state.viewMode == ThreadViewMode.Flat

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.s16),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        BasicText(
            text = "全部回复 ${state.header?.replyCount ?: 0}",
            style = typography.label.copy(color = colors.inkSecondary),
            maxLines = 1,
        )
        if (dialect.supportsNestedTree) {
            ThreadSegmented(
                items = ThreadViewMode.entries.map {
                    ThreadTabItem(
                        id = it.name,
                        label = when (it) {
                            ThreadViewMode.Flat -> "平铺"
                            ThreadViewMode.Tree -> "树形"
                        },
                    )
                },
                selectedId = state.viewMode.name,
                onSelect = { id ->
                    val mode = ThreadViewMode.entries.firstOrNull { it.name == id }
                    if (mode != null) onEvent(ThreadEvent.SetViewMode(mode))
                },
                modifier = Modifier.width(148.dp),
            )
        }
        if (flatStream) {
            if (dialect.showsNestedReplies) {
                ThreadChip(
                    label = "含楼中楼",
                    selected = state.nestedVisible,
                    onClick = { onEvent(ThreadEvent.ToggleNestedVisible) },
                )
            }
            if (dialect.supportsVoteOrder && state.isQa) {
                ThreadOrder.entries.forEach { order ->
                    ThreadChip(
                        label = order.label,
                        selected = state.voteOrder == order,
                        onClick = { onEvent(ThreadEvent.SetVoteOrder(order)) },
                    )
                }
            }
            if (dialect.supportsTopicViewFilters) {
                ThreadChip(
                    label = "热门回复",
                    selected = state.viewFilter.mode == ThreadTopicView.Hot,
                    onClick = {
                        onEvent(
                            SetThreadViewFilter(
                                if (state.viewFilter.mode == ThreadTopicView.Hot) {
                                    ThreadViewFilter.All
                                } else {
                                    ThreadViewFilter(ThreadTopicView.Hot)
                                },
                            ),
                        )
                    },
                )
                ThreadChip(
                    label = "只看顶层",
                    selected = state.viewFilter.mode == ThreadTopicView.TopLevel,
                    onClick = {
                        onEvent(
                            SetThreadViewFilter(
                                if (state.viewFilter.mode == ThreadTopicView.TopLevel) {
                                    ThreadViewFilter.All
                                } else {
                                    ThreadViewFilter(ThreadTopicView.TopLevel)
                                },
                            ),
                        )
                    },
                )
                if (state.viewFilter.mode == ThreadTopicView.User) {
                    ThreadChip(
                        label = state.viewFilter.label,
                        selected = true,
                        onClick = { onEvent(SetThreadViewFilter(ThreadViewFilter.All)) },
                    )
                }
            }
            ThreadChip(
                label = "沉浸",
                selected = reading.immersive,
                onClick = onToggleImmersive,
            )
            if (dialect.supportsJump) {
                val label = if (state.identity == PostIdentity.ThreadNo) {
                    val page = state.pageIndex ?: 1
                    state.totalPages?.takeIf { it > 0 }?.let { "第 $page/$it 页" }
                        ?: "第 $page 页"
                } else {
                    val floor = focusFloor ?: 1
                    state.totalFloors?.let { total -> "#$floor / $total" } ?: "跳到第 $floor 楼"
                }
                ThreadChip(
                    label = label,
                    onClick = { onEvent(ThreadEvent.OpenJumpDialog) },
                )
            }
        }
        if (readingTypeScale != null) {
            val scale = readingTypeScale.scale
            BasicText(
                text = "字号",
                style = typography.meta.copy(color = colors.inkMuted),
                maxLines = 1,
            )
            ThreadChip(
                label = "A−",
                onClick = { readingTypeScale.step(-1) },
                enabled = scale.canDecrease,
                modifier = Modifier.testTag(TYPE_SCALE_DOWN_TAG),
            )
            ThreadChip(
                label = scale.label,
                onClick = readingTypeScale::reset,
                enabled = scale.canReset,
                modifier = Modifier.testTag(TYPE_SCALE_VALUE_TAG),
            )
            ThreadChip(
                label = "A+",
                onClick = { readingTypeScale.step(1) },
                enabled = scale.canIncrease,
                modifier = Modifier.testTag(TYPE_SCALE_UP_TAG),
            )
        }
    }
}

/** 更新收藏 strip: shown only when the stored bookmark floor is behind a loaded floor. */
@Composable
internal fun ThreadBookmarkUpdateStrip(
    offer: BookmarkUpdateOffer,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceSunken)
            .padding(horizontal = spacing.s16, vertical = spacing.s8)
            .testTag("thread-thread-bookmark-update"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        BasicText(
            text = "收藏停在 #${offer.storedFloor} 楼，最新 #${offer.newestFloor} 楼",
            style = typography.body.copy(color = colors.inkSecondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = { onEvent(ThreadEvent.DismissBookmarkUpdate) },
            text = "不用了",
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
        )
        ThreadButton(
            onClick = { onEvent(ThreadEvent.UpdateBookmarkFloor) },
            text = "更新收藏",
            size = ThreadButtonSize.Small,
        )
    }
}

/** The live-channel strip above the composer: new replies, refresh notice, typing roster. */
@Composable
internal fun ThreadLiveStrip(
    newReplies: Int,
    notice: String?,
    typingLabel: String?,
    onJumpToNewest: () -> Unit,
    onRefresh: () -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    if (newReplies <= 0 && notice == null && typingLabel == null) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        if (newReplies > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s16)
                    .testTag(LIVE_NEW_REPLIES_TAG),
                horizontalArrangement = Arrangement.Center,
            ) {
                ThreadButton(
                    onClick = onJumpToNewest,
                    text = "$newReplies 条新回复 · 跳到最新",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                )
            }
        }
        if (notice != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s16)
                    .testTag(LIVE_NOTICE_TAG),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                BasicText(
                    text = notice,
                    style = typography.meta.copy(color = colors.inkSecondary),
                    modifier = Modifier.weight(1f),
                )
                ThreadButton(
                    onClick = onRefresh,
                    text = "刷新",
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
                ThreadButton(
                    onClick = onDismissNotice,
                    text = "忽略",
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                )
            }
        }
        if (typingLabel != null) {
            BasicText(
                text = typingLabel,
                style = typography.meta.copy(color = colors.inkMuted),
                modifier = Modifier.padding(horizontal = spacing.s16),
            )
        }
    }
}

/** Explicit "later replies are not loaded" affordance for server-window sources. */
@Composable
internal fun ThreadGapPill(
    count: Long,
    onJump: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (count <= 0) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ThreadTheme.spacing.s16),
        horizontalArrangement = Arrangement.Center,
    ) {
        ThreadButton(
            onClick = onJump,
            text = "还有 $count 楼未加载 · 跳到最新",
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
        )
    }
}

/** A visible way out of immersive mode; without it the mode would look like missing chrome. */
@Composable
internal fun ThreadImmersiveBanner(onExit: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.TopCenter) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(
                text = "沉浸阅读 · 仅楼主",
                style = typography.meta.copy(color = colors.inkMuted),
            )
            ThreadButton(
                onClick = onExit,
                text = "退出沉浸",
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }
    }
}

/** Page-level banner (e.g. bannerMessage) with an optional retry. */
@Composable
internal fun ReaderBanner(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.warningSoft)
            .padding(horizontal = spacing.s16),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        BasicText(
            text = message,
            style = typography.body.copy(color = colors.warning),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            ThreadButton(
                onClick = onAction,
                text = actionLabel,
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
            )
        }
    }
}

/**
 * Blocked rows banner: the page-level reveal-all control.
 *
 * Rows and banner read the same [ai.saniou.thread.feature.block.BlockReveal] holder, so the
 * count and the placeholders always agree.
 */
@Composable
internal fun ReaderBlockedBanner(
    hidden: Int,
    revealedAll: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (hidden <= 0) return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(colors.surfaceSunken)
            .padding(horizontal = spacing.s16),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        BasicText(
            text = if (revealedAll) {
                "已显示被屏蔽的 $hidden 条"
            } else {
                "已按你的屏蔽规则隐藏 $hidden 条"
            },
            style = typography.body.copy(color = colors.inkSecondary),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = onToggle,
            text = if (revealedAll) "收起" else "显示",
            variant = ThreadButtonVariant.Ghost,
            size = ThreadButtonSize.Small,
        )
    }
}
