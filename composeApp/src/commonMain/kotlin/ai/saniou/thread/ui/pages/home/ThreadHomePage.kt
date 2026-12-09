package ai.saniou.thread.ui.pages.home

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.primitives.ThreadTabs
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.ui.shell.ThreadDestination
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.flow.first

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
    /**
     * Opens one channel of the rail's 推荐关注 section.
     *
     * The rows are a real following source's own `isFollowed == false` channels — the ones
     * the reader has not joined yet — so this only has to route. Null keeps the row static: a
     * host without a channel route must not offer a button that cannot go anywhere.
     */
    val onOpenChannel: ((Channel) -> Unit)? = null,
)

/** Home's two topic reads: the aggregated feed, and the same feed through 热门. */
private enum class HomeTab(val id: String, val label: String) {
    Recommended("recommended", "推荐"),
    Hot("hot", "热门"),
}

/** One settled topic read; [error] carries the repository's own failure text. */
private class HomeTopics(
    val topics: List<Topic> = emptyList(),
    val error: String? = null,
    val loading: Boolean = true,
)

/**
 * 首页：继续阅读 + 推荐 / 热门 + 未读概况 + 快捷入口，宽窗口加一条右栏。
 *
 * Every section reads persisted data. The continue-reading grid only shows rows that really
 * carry a thumbnail — a history row without one is skipped rather than given invented art —
 * and the rail's 推荐关注 exists only when a source declares channel following **and** its
 * catalog shows the reader already follows something there.
 */
@Composable
fun ThreadHomePage(
    dependencies: ThreadHomeDependencies,
    modifier: Modifier = Modifier,
) {
    var tab by remember { mutableStateOf(HomeTab.Recommended) }
    val recent by produceState(initialValue = emptyList<HistoryItem>()) {
        try {
            dependencies.historyRepository.observeRecent(limit = 12).collect { value = it }
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // A store read that fails leaves the grid empty; an invented row would be worse.
        }
    }
    val inbox by dependencies.inboxRepository.observeSummary()
        .collectAsState(initial = null)
    // 推荐 is read once and also feeds the rail; 热门 is the same aggregate through the
    // sources' own HOT filter and is only read when that tab is selected.
    val recommended by produceState(
        initialValue = HomeTopics(),
        dependencies.sourceRepository,
    ) {
        val repository = dependencies.sourceRepository ?: return@produceState
        value = readTopics { repository.getAggregatedFeed(page = 1) }
    }
    val hot by produceState<HomeTopics?>(
        initialValue = null,
        tab,
        dependencies.sourceRepository,
    ) {
        if (tab == HomeTab.Hot) {
            val repository = dependencies.sourceRepository ?: return@produceState
            value = readTopics {
                repository.getAggregatedFeedFiltered(page = 1, filter = FeedFilter.HOT)
            }
        }
    }
    val topics = if (tab == HomeTab.Recommended) recommended else hot ?: HomeTopics()
    // 推荐关注 needs a *real following source*: one that declares channel following **and**
    // whose catalog says the reader already follows something there. Suggestions are that
    // source's own not-yet-followed channels; a `null` follow state means the source did not
    // say, so it is never turned into a suggestion. No such source → the section is omitted.
    val suggestions by produceState(
        initialValue = emptyList<Channel>(),
        dependencies.sourceRepository,
    ) {
        val repository = dependencies.sourceRepository ?: return@produceState
        value = runCatching {
            repository.getAvailableSources()
                .filter { it.capabilities.supportsChannelFollow }
                .map { source -> source.observeChannels().first() }
                .filter { channels -> channels.any { it.isFollowed == true } }
                .flatMap { channels -> channels.filter { it.isFollowed == false } }
                .distinctBy { "${it.sourceId}:${it.id}" }
                .take(5)
        }.getOrDefault(emptyList())
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        if (maxWidth < ThreadLayout.breakpointHomeRail) {
            HomeMainColumn(
                tab = tab,
                onSelectTab = { tab = it },
                topics = topics,
                heroTopic = recommended.topics.firstOrNull(),
                recent = recent,
                unread = inbox?.unread ?: 0,
                total = inbox?.total ?: 0,
                muted = inbox?.muted ?: 0,
                dependencies = dependencies,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Row(Modifier.fillMaxSize()) {
                HomeMainColumn(
                    tab = tab,
                    onSelectTab = { tab = it },
                    topics = topics,
                    heroTopic = recommended.topics.firstOrNull(),
                    recent = recent,
                    unread = inbox?.unread ?: 0,
                    total = inbox?.total ?: 0,
                    muted = inbox?.muted ?: 0,
                    dependencies = dependencies,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                Box(
                    Modifier
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(ThreadTheme.colors.hairline),
                )
                HomeRail(
                    topics = recommended.topics,
                    suggestions = suggestions,
                    onOpenTopic = dependencies.onOpenTopic,
                    onOpenChannel = dependencies.onOpenChannel,
                    modifier = Modifier
                        .width(ThreadLayout.homeRailWidth)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

/** Turns one repository read into settled state; the failure text is the repository's. */
private suspend fun readTopics(
    read: suspend () -> Result<ai.saniou.thread.domain.model.feed.AggregatedFeedPage>,
): HomeTopics = read().fold(
    onSuccess = { page -> HomeTopics(topics = page.topics, loading = false) },
    onFailure = { failure ->
        HomeTopics(
            error = failure.message?.takeIf { it.isNotBlank() } ?: "读取失败",
            loading = false,
        )
    },
)

/**
 * The scrolling reading column. It is one definition shared by both width branches so the
 * narrow and wide layouts can never drift apart.
 */
@Composable
private fun HomeMainColumn(
    tab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    topics: HomeTopics,
    heroTopic: Topic?,
    recent: List<HistoryItem>,
    unread: Int,
    total: Int,
    muted: Int,
    dependencies: ThreadHomeDependencies,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    val nowMs = remember(recent, topics) { Clock.System.now().toEpochMilliseconds() }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            horizontal = spacing.s32,
            vertical = spacing.s24,
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.s20),
    ) {
        item {
            HomeHero(
                topic = heroTopic,
                onOpenTopic = dependencies.onOpenTopic,
            )
        }

        item {
            SectionHeader(
                title = "继续阅读",
                action = "全部历史",
                onAction = { dependencies.onOpenDestination(ThreadDestination.Library) },
            )
        }
        item {
            ContinueReadingGrid(
                items = recent,
                // A stored forum topic opens in the reader; anything else (an article, a
                // reply row) has no reader route here, so it lands on the shelf that holds it.
                onOpen = { item ->
                    val openTopic = dependencies.onOpenTopic
                    val post = item as? HistoryPost
                    if (post != null && openTopic != null) {
                        openTopic(post.post)
                    } else {
                        dependencies.onOpenDestination(ThreadDestination.Library)
                    }
                },
            )
        }

        item {
            ThreadTabs(
                items = HomeTab.entries.map { ThreadTabItem(it.id, it.label) },
                selectedId = tab.id,
                onSelect = { id -> onSelectTab(HomeTab.entries.first { it.id == id }) },
                stretch = false,
            )
        }

        when {
            topics.error != null -> item {
                SectionNotice(
                    title = "推荐读取失败",
                    message = topics.error,
                    tone = colors.danger,
                )
            }

            topics.loading -> item {
                BasicText(
                    text = "正在读取…",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }

            topics.topics.isEmpty() -> item {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ThreadEmpty(
                        title = if (tab == HomeTab.Hot) "来源没有提供热门" else "还没有推荐内容",
                        message = if (tab == HomeTab.Hot) {
                            "已接入的来源都没有声明「热门」筛选，切回「推荐」查看最新话题。"
                        } else {
                            "登录来源并刷新后，聚合信息流会出现在这里。"
                        },
                    )
                }
            }

            else -> items(topics.topics.size) { index ->
                val topic = topics.topics[index]
                ThreadRow(
                    title = topic.title?.takeIf { it.isNotBlank() } ?: "（无标题）",
                    meta = buildString {
                        append(topic.sourceName)
                        if (topic.commentCountKnown) append(" · ${topic.commentCount} 回复")
                        val ago = relativeTimeLabel(
                            nowEpochMs = nowMs,
                            thenEpochMs = topic.createdAt.toEpochMilliseconds(),
                        )
                        if (!ago.isNullOrBlank()) append(" · $ago")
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
            SectionHeader(title = "未读", action = "打开消息") {
                dependencies.onOpenDestination(ThreadDestination.Inbox)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s12)) {
                MetricCard("未读消息", unread, ThreadIconName.Inbox)
                MetricCard("全部消息", total, ThreadIconName.Chat)
                MetricCard("已静音", muted, ThreadIconName.Close)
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
