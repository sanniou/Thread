package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Reading header, filter bar, title block and the stream footer.
 *
 * These pieces never own loading state: the header survives every window/error transition, and
 * the footer only decides whether another window can be requested.
 */
@Composable
internal fun ThreadReadingHeaderV2(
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

    Column(modifier = Modifier.fillMaxWidth()) {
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
            // The bookmark always targets the OP, which a floor window may not have re-delivered.
            val op = state.posts.firstOrNull { it.kind == PostKindV2.Original }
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
                    // `discourse-assign`: only a reader the server allows sees an entry, and
                    // the one shown matches the topic's current state.
                    val assignment = state.header?.assignment
                    if (assignment != null && assignment.canAssign) {
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = if (assignment.isAssigned) "取消指派" else "认领此话题",
                                onClick = {
                                    if (assignment.isAssigned) {
                                        onEvent(ThreadEventV2.ReleaseTopic)
                                    } else {
                                        onEvent(ThreadEventV2.ClaimTopic)
                                    }
                                },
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
                    // 关注级别 / 标记未读 只在来源真的接了 `TopicTrackingConnector` 时出现：
                    // Tieba/NMB 没有服务端订阅级别，摆一个改不动的入口比不摆更糟。
                    if (state.dialect.supportsTracking) {
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = "关注级别：${state.header?.watchLevel?.label ?: "常规"}",
                                onClick = { onEvent(ThreadEventV2.OpenWatchSheet) },
                            ),
                        )
                        add(
                            ThreadPopoverEntryV2.Item(
                                label = "标记为未读",
                                onClick = { onEvent(ThreadEventV2.MarkTopicUnread) },
                            ),
                        )
                    }
                    add(ThreadPopoverEntryV2.Divider)
                    add(
                        ThreadPopoverEntryV2.Item(
                            label = if (state.sourceMode) "退出源码模式" else "源码模式",
                            onClick = { onEvent(ThreadEventV2.ToggleSourceMode) },
                        ),
                    )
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
        if (state.dialect.supportsTopicSearch) {
            ThreadTopicSearchHeaderV2(state = state, onEvent = onEvent)
        }
    }
}

@Composable
internal fun ReadingProgressV2(state: ThreadStateV2) {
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
internal fun ThreadTitleBlockV2(state: ThreadStateV2) {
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

/**
 * Stream footer: the only place that asks for the next window.
 *
 * In window mode the next request is built from the stream (real post ids), so the dwell delay
 * simply gates when it fires. A failed later window is a retry row, not a replaced list.
 */
@Composable
internal fun ThreadFooterV2(state: ThreadStateV2, onEvent: (ThreadEventV2) -> Unit) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing

    LaunchedEffect(state.hasNext, state.loadingPage, state.pageErrors.size, state.windowError) {
        val blocked = state.windowError?.earlier == false ||
            state.pageErrors.any { it.page > (state.pageIndex ?: 0) }
        if (state.hasNext && state.loadingPage == null && !blocked) {
            delay(LOAD_MORE_DWELL_MS)
            onEvent(ThreadEventV2.LoadNextPage)
        }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s3)) {
        state.windowError?.takeIf { !it.earlier }?.let { failure ->
            ThreadBannerV2(
                message = "后续楼层加载失败：${failure.message}",
                actionLabel = "重试",
                onAction = { onEvent(ThreadEventV2.RetryWindow(earlier = false)) },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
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
}

/**
 * 相关话题 footer（`suggested_topics`）。
 *
 * Renders nothing when the server offered none: a source that cannot suggest topics should
 * not show an empty "相关话题" heading. Each row is a real topic id, so tapping it opens the
 * same thread route any other entry uses.
 */
@Composable
internal fun ThreadSuggestedTopicsV2(
    topics: List<ThreadSuggestedTopicV2>,
    onOpenTopic: (String) -> Unit,
) {
    if (topics.isEmpty()) return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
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
internal fun ThreadBannerV2(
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
internal fun ThreadLockedBannerV2() {
    val colors = ThreadThemeV2.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(colors.surfaceSunken)
            .padding(horizontal = ThreadThemeV2.spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "本帖已锁定，无法回复",
            style = ThreadThemeV2.typography.uiBody,
            color = colors.inkSecondary,
        )
    }
}

private const val LOAD_MORE_DWELL_MS = 500L
