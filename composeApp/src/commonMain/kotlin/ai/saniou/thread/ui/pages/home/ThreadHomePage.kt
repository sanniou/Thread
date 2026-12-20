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
import ai.saniou.thread.domain.model.SourceCapabilities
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LaunchedEffect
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

internal const val OFFLINE_NOTICE =
    "当前离线：以上是本机缓存的推荐；恢复连接后会自动刷新。"

/** Everything the home dashboard reads; all of it is persisted user data. */
class ThreadHomeDependencies(
    val historyRepository: HistoryRepository,
    val inboxRepository: InboxRepository,
    /** Aggregated forum feed; null keeps Home on the local sections only. */
    val sourceRepository: SourceRepository? = null,
    /**
     * The source's own declarations, so a recommended row prints the same identity the
     * reader does (NMB = author hash, no portrait disc, no 无名氏/无标题 sentinels).
     *
     * Kept as a lookup rather than re-derived from a source id: the feed's rows carry the
     * source they came from, and the repository is the only object that knows its
     * capabilities.
     */
    val capabilitiesOf: (String) -> SourceCapabilities = { SourceCapabilities.Default },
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
    /**
     * The workspace's ⌘R / F5 counter. A new value re-reads the aggregate the hero is on,
     * exactly like 换一批, so the chord refreshes what is actually on screen.
     */
    refreshRequest: Int = 0,
    /**
     * The shell probe says the link is down. Home must not start an aggregate read that
     * would spin forever; it paints the last successful batch plus an honest notice.
     */
    isOffline: Boolean = false,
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
    // 换一批 is a real next batch: the hero holds a 1-based aggregate page cursor and asks
    // the repository for the next page, not a re-read of page 1. The read is keyed by the
    // click counter so settling the cursor can never trigger a second read of the same page.
    // A page that comes back empty is the end of the aggregate, so the batch wraps back to
    // page 1; if that wrap cannot produce rows different from the ones already on screen,
    // the hero says 没有更多推荐 instead of pretending another batch exists. The repository's
    // own `hasMore` is the third end-of-aggregate signal: when a settled page says there is
    // no further page, the hero stops offering 换一批 instead of asking for one more.
    var batchPage by remember { mutableStateOf(1) }
    var batchReads by remember { mutableStateOf(0) }
    var batchLoading by remember { mutableStateOf(false) }
    var noMoreBatches by remember { mutableStateOf(false) }
    // ⌘R: the same re-read 换一批 performs, so the hero reloads the page it is showing.
    LaunchedEffect(refreshRequest) {
        if (refreshRequest != 0 && !batchLoading) batchReads += 1
    }
    // Identity of the batch currently on screen, so "a different page" is a fact, not a hope.
    var shownBatch by remember { mutableStateOf<List<String>>(emptyList()) }
    // The last successful aggregate batch survives an offline switch; this is the cached
    // content the reader sees instead of a skeleton.
    var cachedTopics by remember { mutableStateOf<List<HomeTopic>>(emptyList()) }
    val recommended by produceState(
        initialValue = HomeTopics(),
        dependencies.sourceRepository,
        batchReads,
        isOffline,
    ) {
        if (isOffline) {
            batchLoading = false
            value = HomeTopics(
                topics = cachedTopics,
                error = OFFLINE_NOTICE,
                loading = false,
                hasMore = false,
            )
            return@produceState
        }
        val repository = dependencies.sourceRepository ?: return@produceState
        val requested = batchPage
        var served = requested
        var read = readTopics(dependencies.capabilitiesOf) {
            repository.getAggregatedFeed(page = requested)
        }
        // An empty page past the first wraps to page 1: the reader keeps a carousel instead
        // of an empty hero, and page 1 is a page the repository really answered.
        if (read.error == null && requested > 1 && read.topics.isEmpty()) {
            served = 1
            read = readTopics(dependencies.capabilitiesOf) {
                repository.getAggregatedFeed(page = 1)
            }
        }
        batchLoading = false
        val keys = read.topics.map { "${it.topic.sourceId}:${it.topic.id}" }
        noMoreBatches = read.error == null &&
            (keys.isEmpty() || keys == shownBatch || !read.hasMore)
        if (keys.isNotEmpty()) {
            shownBatch = keys
            cachedTopics = read.topics
        }
        // The cursor follows the page that was actually served, so a wrap continues at page
        // 2 rather than marching past pages the repository already refused.
        batchPage = if (noMoreBatches) 1 else served + 1
        value = read
    }
    val hot by produceState<HomeTopics?>(
        initialValue = null,
        tab,
        dependencies.sourceRepository,
        isOffline,
    ) {
        if (tab == HomeTab.Hot) {
            if (isOffline) {
                value = HomeTopics(error = OFFLINE_NOTICE, loading = false, hasMore = false)
                return@produceState
            }
            val repository = dependencies.sourceRepository ?: return@produceState
            value = readTopics(dependencies.capabilitiesOf) {
                repository.getAggregatedFeedFiltered(page = 1, filter = FeedFilter.HOT)
            }
        }
    }
    val topics = if (tab == HomeTab.Recommended) recommended else hot ?: HomeTopics()
    // 换一批 is only offered while a *different* page can still be asked for; once the
    // aggregate is exhausted the hero says 没有更多推荐 instead of re-reading the same rows.
    val onShuffle: (() -> Unit)? = when {
        isOffline || dependencies.sourceRepository == null || noMoreBatches -> null
        else -> {
            {
                if (!batchLoading) {
                    batchLoading = true
                    batchReads += 1
                }
            }
        }
    }
    // 推荐关注 needs a *real following source*: one that declares channel following **and**
    // whose catalog says the reader already follows something there. Suggestions are that
    // source's own not-yet-followed channels; a `null` follow state means the source did not
    // say, so it is never turned into a suggestion. No such source → the section is omitted.
    val suggestions by produceState(
        initialValue = emptyList<Channel>(),
        dependencies.sourceRepository,
    ) {
        val repository = dependencies.sourceRepository ?: return@produceState
        if (isOffline) return@produceState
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
                heroTopics = recommended.topics,
                shuffling = batchLoading,
                noMoreBatches = noMoreBatches,
                onShuffle = onShuffle,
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
                    heroTopics = recommended.topics,
                    shuffling = batchLoading,
                    noMoreBatches = noMoreBatches,
                    onShuffle = onShuffle,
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

/**
 * The scrolling reading column. It is one definition shared by both width branches so the
 * narrow and wide layouts can never drift apart.
 */
@Composable
private fun HomeMainColumn(
    tab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    topics: HomeTopics,
    heroTopics: List<HomeTopic>,
    shuffling: Boolean,
    noMoreBatches: Boolean,
    onShuffle: (() -> Unit)?,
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
    val listState = rememberLazyListState()
    // 推荐 and 热门 are different lists; carrying the old scroll offset into the new tab
    // lands the reader mid-list with no context.
    LaunchedEffect(tab) { listState.scrollToItem(0) }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(
            horizontal = spacing.s32,
            vertical = spacing.s24,
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.s20),
    ) {
        item {
            HomeHero(
                topics = heroTopics,
                onOpenTopic = dependencies.onOpenTopic,
                onShuffle = onShuffle,
                shuffling = shuffling,
                noMoreBatches = noMoreBatches,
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
                capabilitiesOf = dependencies.capabilitiesOf,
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

            else -> items(
                count = topics.topics.size,
                key = { index ->
                    val topic = topics.topics[index].topic
                    "${topic.sourceId}:${topic.id}"
                },
            ) { index ->
                val row = topics.topics[index]
                val topic = row.topic
                ThreadRow(
                    title = row.title,
                    meta = buildString {
                        // No portrait → the hash is the only place this row can name its author.
                        if (!row.showAuthorAvatar && row.authorName.isNotBlank()) {
                            append(row.authorName).append(" · ")
                        }
                        append(topic.sourceName)
                        if (topic.commentCountKnown) append(" · ${topic.commentCount} 回复")
                        val ago = relativeTimeLabel(
                            nowEpochMs = nowMs,
                            thenEpochMs = topic.createdAt.toEpochMilliseconds(),
                        )
                        if (!ago.isNullOrBlank()) append(" · $ago")
                    },
                    leading = {
                        if (row.showAuthorAvatar) {
                            ThreadAvatar(
                                name = row.authorName,
                                size = 32.dp,
                                url = row.authorAvatarUrl,
                            )
                        } else {
                            // No portrait from this source; keep the title's left edge stable.
                            Spacer(Modifier.size(32.dp))
                        }
                    },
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
            // Scrolls sideways instead of clipping when the window is narrower than the
            // three 180dp cards; fixed Row overflowed the page in the 900px breakpoint.
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.s12),
            ) {
                MetricCard("未读消息", unread, ThreadIconName.Inbox)
                MetricCard("全部消息", total, ThreadIconName.Chat)
                MetricCard("已静音", muted, ThreadIconName.Close)
            }
        }

        item { SectionHeader(title = "快捷入口") }
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.s12),
            ) {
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
