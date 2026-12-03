package ai.saniou.thread.v2.topichub

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadPaneHeader
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeDot
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadChip
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.v2.format.compactCountLabelV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val TOPIC_HUB_PAGE_TAG = "v2-topic-hub-page"

/**
 * T3-adjacent / Topic aggregation. Reached from the Channels toolbar action and
 * from the real Tieba「话题」list; it renders only connector payload.
 */
@Composable
fun TopicHubPageV2(
    state: TopicHubStateV2,
    onEvent: (TopicHubEventV2) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(TOPIC_HUB_PAGE_TAG),
    ) {
        Column(Modifier.fillMaxSize()) {
            ThreadPaneHeader(
                title = state.title,
                count = state.hub?.discussCount?.let { "${compactCountLabelV2(it)} 讨论" },
                onBack = onBack,
                backContentDescription = "返回",
                actions = {
                    ThreadBadgeDot(tone = ThreadBadgeTone.Source, source = state.accent)
                },
                showDivider = true,
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.phase == TopicHubPhaseV2.Loading -> TopicHubLoadingV2()
                    state.phase == TopicHubPhaseV2.Unsupported -> ThreadEmptyState(
                        reason = ThreadEmptyReasonV2.NoContent,
                        title = "该来源不支持话题聚合",
                        body = "来源没有注册话题聚合连接器；这里不会显示占位内容。",
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    state.phase == TopicHubPhaseV2.Error -> ThreadErrorState(
                        title = "加载话题聚合失败",
                        message = state.error,
                        onRetry = { onEvent(TopicHubEventV2.Retry) },
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    state.isEmpty -> ThreadEmptyState(
                        reason = ThreadEmptyReasonV2.NoContent,
                        title = "话题不存在",
                        body = "连接器没有返回该话题的聚合内容。",
                        primaryAction = {
                            ThreadButton(
                                onClick = { onEvent(TopicHubEventV2.Retry) },
                                text = "重新读取",
                                size = ThreadButtonSize.Compact,
                            )
                        },
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )

                    state.hub != null -> TopicHubBodyV2(state = state, onEvent = onEvent)
                }
            }
        }
    }
}

@Composable
private fun TopicHubLoadingV2() {
    Column(
        modifier = Modifier.fillMaxSize().padding(ThreadThemeV2.spacing.s6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ThreadSpinner(size = 22.dp)
        Spacer(Modifier.height(ThreadThemeV2.spacing.s3))
        Text(
            text = "正在读取话题聚合…",
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
        )
    }
}

@Composable
private fun TopicHubBodyV2(
    state: TopicHubStateV2,
    onEvent: (TopicHubEventV2) -> Unit,
) {
    val hub = state.hub ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val gutter = ThreadThemeV2.window.pageGutter(spacing)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = spacing.s6),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        item(key = "hub-header") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
                verticalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                if (!hub.imageUrl.isNullOrBlank()) {
                    ThreadImageV2(
                        url = hub.imageUrl,
                        contentDescription = hub.name,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .clip(RoundedCornerShape(ThreadThemeV2.radii.md))
                            .testTag("topic-hub-image"),
                    )
                }
                Text(
                    text = hub.name,
                    style = typography.pageTitle,
                    color = colors.ink,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hub.description.isNotBlank()) {
                    Text(
                        text = hub.description,
                        style = typography.articleBody,
                        color = colors.inkSecondary,
                        modifier = Modifier.testTag("topic-hub-description"),
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    verticalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    ThreadTag(text = "话题 ${hub.id}")
                    hub.discussCount?.let {
                        ThreadTag(text = "${compactCountLabelV2(it)} 讨论")
                    }
                    if (hub.hasMore) ThreadTag(text = "还有更多")
                }
                state.error?.takeIf { it.isNotBlank() }?.let { message ->
                    Text(
                        text = message,
                        style = typography.meta,
                        color = colors.danger,
                    )
                }
            }
        }

        if (hub.relatedForums.isNotEmpty()) {
            item(key = "hub-forums-header") {
                ThreadSectionHeader(
                    title = "相关板块",
                    count = hub.relatedForums.size.toString(),
                    modifier = Modifier.padding(top = spacing.s4),
                )
            }
            item(key = "hub-forums") {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    verticalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    hub.relatedForums.forEach { forum ->
                        ThreadChip(
                            label = forum.name,
                            onClick = { onEvent(TopicHubEventV2.OpenForum(forum.channelId)) },
                        )
                    }
                }
            }
        }

        item(key = "hub-threads-header") {
            ThreadSectionHeader(
                title = "聚合帖子",
                count = hub.relatedThreads.size.takeIf { it > 0 }?.toString(),
                modifier = Modifier.padding(top = spacing.s4),
            )
        }
        if (hub.relatedThreads.isEmpty()) {
            item(key = "hub-threads-empty") {
                ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = "还没有聚合帖子",
                    body = "连接器没有返回该话题下的帖子。",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = gutter),
                )
            }
        } else {
            items(hub.relatedThreads, key = { it.topicId }) { thread ->
                TopicHubThreadRowV2(
                    thread = thread,
                    accent = state.accent,
                    onClick = { onEvent(TopicHubEventV2.OpenThread(thread.topicId)) },
                )
            }
        }
        item(key = "hub-divider") {
            Box(Modifier.padding(top = spacing.s2)) { ThreadDivider() }
        }
    }
}

@Composable
private fun TopicHubThreadRowV2(
    thread: TopicHubThreadV2,
    accent: ai.saniou.coreui.v2.theme.ThreadSourceV2,
    onClick: () -> Unit,
) {
    val meta = buildList {
        thread.channelName.takeIf { it.isNotBlank() }?.let(::add)
        thread.authorName.takeIf { it.isNotBlank() }?.let(::add)
        thread.timeLabel?.takeIf { it.isNotBlank() }?.let(::add)
    }.joinToString(" · ")

    ThreadListRow(
        title = thread.title.ifBlank { "未命名帖子" },
        meta = meta.ifBlank { thread.excerpt },
        onClick = onClick,
        avatarName = thread.authorName.takeIf { it.isNotBlank() },
        avatarSource = accent,
        badges = {
            thread.replyCount?.takeIf { it > 0 }?.let { count ->
                ThreadTag(text = "${compactCountLabelV2(count)} 回复")
            }
        },
        trailing = {
            thread.replyCount?.takeIf { it > 0 }?.let { count ->
                Text(
                    text = compactCountLabelV2(count),
                    style = ThreadThemeV2.typography.meta,
                    color = ThreadThemeV2.colors.inkMuted,
                )
            }
        },
    )
}
