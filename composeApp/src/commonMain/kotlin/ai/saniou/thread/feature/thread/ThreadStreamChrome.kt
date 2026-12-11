package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val LOAD_MORE_DWELL_MS = 500L

/**
 * 更新收藏 strip.
 *
 * Shown only when the stored bookmark floor is behind a floor the reader really
 * loaded. 更新收藏 writes the new floor (and the newest loaded post id) into the
 * bookmark row; 不用了 dismisses the offer for this visit without writing.
 */
@Composable
internal fun ThreadBookmarkUpdateStrip(
    offer: BookmarkUpdateOffer,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceSunken)
            .padding(horizontal = spacing.s5, vertical = spacing.s2)
            .testTag("thread-thread-bookmark-update"),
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
            onClick = { onEvent(ThreadEvent.DismissBookmarkUpdate) },
            text = "不用了",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
        ThreadButton(
            onClick = { onEvent(ThreadEvent.UpdateBookmarkFloor) },
            text = "更新收藏",
            size = ThreadButtonSize.Compact,
        )
    }
}

/**
 * Stream chrome that sits around the rows: the reading progress hairline, the title block,
 * the paging footer, 相关话题, the banner and the locked notice.
 *
 * Split from [ThreadPageHeader] so the header's overflow menu and this stream furniture can
 * each stay inside the project's file budget.
 */
@Composable
internal fun ReadingProgress(state: ThreadState) {
    val fraction = if (state.usesServerWindows) {
        val highest = state.totalFloors?.coerceAtLeast(1)
        val current = state.focusPostId?.let { state.post(it)?.floor } ?: 1
        if (highest == null) 0f else (current.toFloat() / highest).coerceIn(0f, 1f)
    } else {
        val pages = state.totalPages
        val index = state.pageIndex
        if (pages == null || index == null || pages <= 0) {
            0f
        } else {
            (index.toFloat() / pages).coerceIn(0f, 1f)
        }
    }
    Box(Modifier.fillMaxWidth().height(2.dp).background(ThreadTheme.colors.hairline)) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .background(ThreadTheme.colors.accent),
        )
    }
}

@Composable
internal fun ThreadTitleBlock(state: ThreadState) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val header = state.header ?: return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = spacing.s7, bottom = spacing.s4),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        // A source whose blank title is the literal 无标题 (NMB) maps it to empty; drawing an
        // empty title row would leave a gap where the byline should start.
        if (header.title.isNotBlank()) {
            Text(
                text = header.title,
                style = typography.threadTitle,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        state.header?.assignment?.let { assignment ->
            if (assignment.isAssigned) {
                ThreadTag(
                    text = assignment.assignedTo?.let { "指派 $it" }
                        ?: assignment.assignedToGroup?.let { "指派 $it" }
                        ?: "已指派",
                    modifier = Modifier.testTag("thread-assignment-tag"),
                )
            }
        }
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

/** LazyColumn key of [ThreadFooter], so the footer can test its own visibility. */
internal const val THREAD_FOOTER_KEY: String = "thread-footer"

/**
 * Stream footer: the only place that asks for the next window.
 *
 * In window mode the next request is built from the stream (real post ids), so the dwell delay
 * simply gates when it fires. A failed later window is a retry row, not a replaced list.
 */
@Composable
internal fun ThreadFooter(
    state: ThreadState,
    listState: LazyListState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing

    // Only ask for the next page when this footer is actually on screen. The old effect fired
    // on every load regardless of scroll position, so a long topic paged itself to the end in
    // the background (an NMB thread with 990 replies walked pages 2…11 in a few seconds).
    val footerVisible by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.any { it.key == THREAD_FOOTER_KEY }
        }
    }
    LaunchedEffect(
        state.hasNext,
        state.loadingPage,
        state.pageErrors.size,
        state.windowError,
        footerVisible,
    ) {
        val blocked = state.windowError?.earlier == false ||
            state.pageErrors.any { it.page > (state.pageIndex ?: 0) }
        if (footerVisible && state.hasNext && state.loadingPage == null && !blocked) {
            delay(LOAD_MORE_DWELL_MS)
            onEvent(ThreadEvent.LoadNextPage)
        }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3)) {
        state.windowError?.takeIf { !it.earlier }?.let { failure ->
            ThreadBanner(
                message = "后续楼层加载失败：${failure.message}",
                actionLabel = "重试",
                onAction = { onEvent(ThreadEvent.RetryWindow(earlier = false)) },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            when {
                state.loadingPage == ThreadPageLoad.Next -> {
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
}

/**
 * 相关话题 footer（`suggested_topics`）。
 *
 * Renders nothing when the server offered none: a source that cannot suggest topics should
 * not show an empty "相关话题" heading. Each row is a real topic id, so tapping it opens the
 * same thread route any other entry uses.
 */
@Composable
internal fun ThreadSuggestedTopics(
    topics: List<ThreadSuggestedTopic>,
    onOpenTopic: (String) -> Unit,
) {
    if (topics.isEmpty()) return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s4)
            .testTag("thread-suggested-topics"),
    ) {
        Text(
            text = "相关话题",
            style = typography.label,
            color = colors.inkSecondary,
            modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s2),
        )
        topics.forEach { topic ->
            ThreadListRow(
                title = topic.title,
                meta = buildString {
                    if (topic.channelName.isNotBlank()) append(topic.channelName)
                    if (topic.replyCount > 0) {
                        if (isNotEmpty()) append(" · ")
                        append("${topic.replyCount} 回复")
                    }
                },
                onClick = { onOpenTopic(topic.topicId) },
                modifier = Modifier.testTag("thread-suggested-${topic.topicId}"),
            )
        }
    }
}

@Composable
internal fun ThreadBanner(
    message: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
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
internal fun ThreadLockedBanner() {
    val colors = ThreadTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(colors.surfaceSunken)
            .padding(horizontal = ThreadTheme.spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "本帖已锁定，无法回复",
            style = ThreadTheme.typography.uiBody,
            color = colors.inkSecondary,
        )
    }
}
