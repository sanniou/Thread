package ai.saniou.thread.ui.pages.home

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.ui.shell.ThreadDestination
import ai.saniou.thread.feature.format.relativeTimeLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.flow.collect

/** Everything the home dashboard reads; all of it is persisted user data. */
class ThreadHomeDependencies(
    val historyRepository: HistoryRepository,
    val inboxRepository: InboxRepository,
    /** Aggregated forum feed; null keeps Home on the local sections only. */
    val sourceRepository: SourceRepository? = null,
    val onOpenDestination: (ThreadDestination) -> Unit,
    val onOpenSearch: (() -> Unit)? = null,
    /**
     * Opens one recommended topic in the Channels reader.
     *
     * A [Topic] already carries source, board and topic ids, so the host only has to route
     * it. Null keeps previews on the old destination switch instead of pretending a topic
     * was opened.
     */
    val onOpenTopic: ((Topic) -> Unit)? = null,
)

/**
 * 首页：继续阅读 + 未读概况 + 快捷入口。
 *
 * The cards are the reader's own history, not recommendations. When there is no
 * history the section says so instead of showing made-up topics.
 */
@Composable
fun ThreadHomePage(
    dependencies: ThreadHomeDependencies,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val recent by produceState(initialValue = emptyList<HistoryItem>()) {
        runCatching {
            dependencies.historyRepository.observeRecent(limit = 8).collect { value = it }
        }
    }
    val inbox by dependencies.inboxRepository.observeSummary()
        .collectAsState(initial = null)
    val recommended by produceState(initialValue = emptyList<Topic>()) {
        dependencies.sourceRepository?.let { sources ->
            runCatching { sources.getAggregatedFeed(page = 1) }.getOrNull()
                ?.onSuccess { value = it.topics }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = spacing.s32,
            vertical = spacing.s24,
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.s20),
    ) {
        item {
            HomeHero(
                topic = recommended.firstOrNull(),
                onOpenTopic = dependencies.onOpenTopic,
            )
        }

        if (recommended.isNotEmpty()) {
            item { SectionHeader(title = "推荐") }
            items(recommended.size) { index ->
                val topic = recommended[index]
                ThreadRow(
                    title = topic.title ?: "（无标题）",
                    meta = buildString {
                        append(topic.sourceName)
                        append(" · ")
                        append("${topic.commentCount} 回复")
                        append(" · ")
                        append(
                            relativeTimeLabel(
                                nowEpochMs = Clock.System.now().toEpochMilliseconds(),
                                thenEpochMs = topic.createdAt.toEpochMilliseconds(),
                            ) ?: "",
                        )
                    },
                    leading = { ThreadAvatar(name = topic.author.name, size = 32.dp) },
                    onClick = {
                        val open = dependencies.onOpenTopic
                        if (open != null) {
                            open(topic)
                        } else {
                            dependencies.onOpenDestination(ThreadDestination.Channels)
                        }
                    },
                )
            }
        }

        item {
            SectionHeader(
                title = "继续阅读",
                action = "全部历史",
                onAction = { dependencies.onOpenDestination(ThreadDestination.Library) },
            )
        }

        if (recent.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ThreadEmpty(
                        title = "还没有阅读记录",
                        message = "打开一个帖子或文章后，这里会出现继续阅读。",
                    )
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s12),
                ) {
                    recent.take(6).forEach { item ->
                        HistoryCard(
                            item = item,
                            onClick = { dependencies.onOpenDestination(ThreadDestination.Library) },
                        )
                    }
                }
            }
        }

        item {
            SectionHeader(title = "未读", action = "打开消息") {
                dependencies.onOpenDestination(ThreadDestination.Inbox)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s12)) {
                MetricCard("未读消息", inbox?.unread ?: 0, ThreadIconName.Inbox)
                MetricCard("全部消息", inbox?.total ?: 0, ThreadIconName.Chat)
                MetricCard("已静音", inbox?.muted ?: 0, ThreadIconName.Close)
            }
        }

        item { SectionHeader(title = "快捷入口") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s12)) {
                QuickTile("论坛目录", ThreadIconName.Channels) {
                    dependencies.onOpenDestination(ThreadDestination.Channels)
                }
                QuickTile("订阅更新", ThreadIconName.Feed) {
                    dependencies.onOpenDestination(ThreadDestination.Feed)
                }
                dependencies.onOpenSearch?.let { openSearch ->
                    QuickTile("搜索", ThreadIconName.Search, openSearch)
                }
                QuickTile("我的收藏", ThreadIconName.Library) {
                    dependencies.onOpenDestination(ThreadDestination.Library)
                }
                QuickTile("偏好", ThreadIconName.Settings) {
                    dependencies.onOpenDestination(ThreadDestination.Settings)
                }
            }
        }
        item { Spacer(Modifier.height(spacing.s24)) }
    }
}

/**
 * Board hero: the greeting over a real photo when the recommended feed carries one,
 * otherwise the original gradient wash.
 *
 * The photo is only ever `Topic.images.first().originalUrl` of the first recommended
 * topic — never a stock image, a generated illustration or a remote placeholder. When
 * there is no such image the gradient stays exactly as it was. A vertical wash from
 * transparent to the theme surface sits between the photo and the copy, so the greeting
 * keeps token colours and stays legible in every theme instead of inventing a white
 * overlay colour.
 */
@Composable
private fun HomeHero(
    topic: Topic?,
    onOpenTopic: ((Topic) -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val imageUrl = topic?.images?.firstOrNull()?.originalUrl?.takeIf { it.isNotBlank() }
    val openTopic: (() -> Unit)? = if (topic != null) {
        onOpenTopic?.let { open -> { open(topic) } }
    } else {
        null
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp)
            .clip(RoundedCornerShape(ThreadTheme.radius.lg))
            .then(
                if (openTopic != null) {
                    Modifier.clickable(role = Role.Button, onClick = openTopic)
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            Modifier.matchParentSize().background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(
                        colors.accentSoft,
                        colors.surfaceRaised,
                        colors.surfaceSunken,
                    ),
                ),
            ),
        )
        if (imageUrl != null) {
            ThreadRemoteImage(
                url = imageUrl,
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.matchParentSize().background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(
                            androidx.compose.ui.graphics.Color.Transparent,
                            colors.surface.copy(alpha = 0.92f),
                        ),
                    ),
                ),
            )
        }
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(spacing.s24),
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            BasicText("首页", style = typography.display.copy(color = colors.ink))
            BasicText(
                "发现更多有趣的内容 · 接着上次的阅读",
                style = typography.body.copy(color = colors.inkSecondary),
            )
            if (imageUrl != null) {
                BasicText(
                    text = "推荐 · ${topic?.title?.takeIf { it.isNotBlank() } ?: "（无标题）"}",
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(title, style = typography.heading.copy(color = colors.ink))
        Spacer(Modifier.weight(1f))
        if (action != null) {
            BasicText(
                action,
                style = typography.bodyStrong.copy(color = colors.accent),
                modifier = Modifier
                    .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun HistoryCard(item: HistoryItem, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val title: String = when (item) {
        is HistoryPost -> item.post.title
        is HistoryArticle -> item.article.title
        is HistoryReply -> item.topicTitle
    } ?: ""
    val source = when (item) {
        is HistoryPost -> item.post.sourceName
        is HistoryArticle -> item.sourceName
        is HistoryReply -> item.sourceId
    }
    val detail = when (item) {
        is HistoryPost -> item.position?.let { "读到第 $it 楼" } ?: "继续阅读"
        is HistoryArticle -> "阅读文章"
        is HistoryReply -> "我的回复"
    }
    val ago = relativeTimeLabel(
        nowEpochMs = Clock.System.now().toEpochMilliseconds(),
        thenEpochMs = item.accessTime.toEpochMilliseconds(),
    )

    ThreadSurface(
        modifier = Modifier.width(260.dp).clickable(onClick = onClick),
        level = ThreadSurfaceLevel.Raised,
        contentPadding = spacing.s16,
    ) {
        BasicText(
            title,
            style = typography.bodyStrong.copy(color = colors.ink),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(spacing.s12))
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                "$source · $detail",
                style = typography.meta.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            BasicText(ago, style = typography.meta.copy(color = colors.inkMuted))
        }
    }
}

@Composable
private fun MetricCard(label: String, value: Int, icon: ThreadIconName) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadSurface(
        modifier = Modifier.width(180.dp),
        level = ThreadSurfaceLevel.Raised,
        contentPadding = spacing.s16,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ThreadIcon(name = icon, size = 18.dp, tint = colors.accent)
            Spacer(Modifier.width(spacing.s8))
            BasicText(label, style = typography.meta.copy(color = colors.inkSecondary))
        }
        Spacer(Modifier.height(spacing.s8))
        BasicText(value.toString(), style = typography.display.copy(color = colors.ink))
    }
}

@Composable
private fun QuickTile(label: String, icon: ThreadIconName, onClick: () -> Unit) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    ThreadSurface(
        modifier = Modifier.width(140.dp).clickable(onClick = onClick),
        level = ThreadSurfaceLevel.Sunken,
        contentPadding = spacing.s16,
    ) {
        ThreadIcon(name = icon, size = 22.dp, tint = colors.accent)
        Spacer(Modifier.height(spacing.s8))
        BasicText(label, style = typography.bodyStrong.copy(color = colors.ink))
    }
}
