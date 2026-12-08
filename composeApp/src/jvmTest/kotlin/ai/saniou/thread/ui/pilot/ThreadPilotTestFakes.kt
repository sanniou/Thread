package ai.saniou.thread.ui.pilot

import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxPage
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.AppearanceRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.ReadLaterRepository
import androidx.paging.PagingData
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.channels.ChannelItemV2
import ai.saniou.thread.v2.channels.ChannelSourceV2
import ai.saniou.thread.v2.channels.ChannelTopicPageV2
import ai.saniou.thread.v2.channels.ChannelTopicV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceFailureV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import ai.saniou.thread.v2.thread.PostKindV2
import ai.saniou.thread.v2.thread.PostQuoteV2
import ai.saniou.thread.v2.thread.ThreadPollOptionV2
import ai.saniou.thread.v2.thread.ThreadPollV2
import ai.saniou.thread.v2.thread.ReplyDraftV2
import ai.saniou.thread.v2.thread.SetLikeV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.v2.thread.ThreadHeaderV2
import ai.saniou.thread.v2.thread.ThreadPageDataV2
import ai.saniou.thread.v2.thread.ThreadPostV2
import ai.saniou.thread.v2.thread.ThreadRequestV2
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** One real-shaped source for the pilot tests. */
internal val threadTestSource = ChannelSourceV2(
    id = "nmb",
    name = "A岛",
    accent = ThreadSourceV2.Nmbxd,
    capabilities = SourceCapabilities(supportsChannelCatalog = true),
    // The sort row only renders for a source whose connector honours a topic order.
    supportsChannelSort = true,
    // The in-forum search field only renders for a source that declared a search endpoint.
    supportsInChannelSearch = true,
)

internal val threadTestChannel = ChannelItemV2(
    id = "c1",
    name = "综合版",
    groupId = "g1",
    groupName = "综合",
    description = "闲聊与日常",
    topicCount = 120,
    postCount = 860,
    color = "#3B6CF6",
    emoji = "🦉",
)

internal fun threadTestTopic(id: String, title: String) = ChannelTopicV2(
    topicId = id,
    feed = FeedItemV2(
        id = "nmb:$id",
        sourceId = "nmb",
        sourceName = "A岛",
        channelName = "综合版",
        title = title,
        excerpt = "摘要：$title",
        authorName = "阿岛",
        replyCount = 2,
        timeLabel = "2 小时前",
        tags = listOf("讨论"),
    ),
)

internal fun threadTestTopicPage(
    topics: List<ChannelTopicV2> = listOf(threadTestTopic("t1", "真实主题标题")),
    nextToken: PageToken? = null,
) = ChannelTopicPageV2(items = topics, nextToken = nextToken, totalItems = topics.size.toLong())

/**
 * Channel port double. It records every topic read so a test can assert that selecting a
 * channel reached the real loader, and it can fail either read on demand.
 */
internal class WorkspaceChannelDependencies(
    private val channels: List<ChannelItemV2> = listOf(threadTestChannel),
    private val pages: Map<String, List<ChannelTopicPageV2>> = mapOf("c1" to listOf(threadTestTopicPage())),
    private val source: ChannelSourceV2 = threadTestSource,
    var catalogError: String? = null,
    var topicsError: String? = null,
) : ChannelDependenciesV2 {
    val topicRequests = mutableListOf<Triple<String, String, PageToken?>>()
    val sortRequests = mutableListOf<ChannelTopicSort?>()

    /** The sort chip is optimistic, so the save must succeed or the page re-reads the default. */
    override suspend fun saveChannelSort(
        sourceId: String,
        channelId: String,
        sort: ChannelTopicSort,
    ): Result<Unit> = Result.success(Unit)

    override suspend fun sources(): List<ChannelSourceV2> = listOf(source)

    override fun observeChannels(sourceId: String): Flow<List<ChannelItemV2>> = flowOf(channels)

    override suspend fun refreshChannels(sourceId: String): Result<Unit> =
        catalogError?.let { Result.failure(IllegalStateException(it)) } ?: Result.success(Unit)

    override suspend fun loadTopics(
        sourceId: String,
        channelId: String,
        token: PageToken?,
        sort: ai.saniou.thread.domain.source.ChannelTopicSort?,
        classifyId: String?,
    ): Result<ChannelTopicPageV2> {
        topicRequests += Triple(sourceId, channelId, token)
        sortRequests += sort
        topicsError?.let { return Result.failure(IllegalStateException(it)) }
        val channelPages = pages[channelId].orEmpty()
        val index = token?.value?.toIntOrNull()?.minus(1) ?: 0
        return Result.success(channelPages.getOrElse(index) { ChannelTopicPageV2(emptyList()) })
    }
}

/** A page with a real original floor and one reply, in the shape the v2 reader expects. */
internal fun threadTestThreadPage(topicId: String = "t1", postCount: Int = 2): ThreadPageDataV2 = ThreadPageDataV2(
    header = ThreadHeaderV2(
        topicId = topicId,
        sourceId = "nmb",
        sourceName = "A岛",
        accent = ThreadSourceV2.Nmbxd,
        channelId = "c1",
        channelName = "综合版",
        title = "真实主题标题",
        authorName = "阿岛",
        replyCount = (postCount - 1).toLong(),
        lastReplyLabel = "1 小时前",
        tags = listOf("讨论"),
    ),
    capabilities = SourceCapabilities(
        supportsReplies = true,
        hasUpvote = true,
        hasJumpPage = true,
        // A declared ceiling is what makes the dock print a character count.
        maxPostLength = 500,
    ),
    posts = threadTestFloors(topicId = topicId, postCount = postCount),
    totalItems = postCount.toLong(),
)

/** Floors 1..[postCount]: a real original plus replies with their own bodies and times. */
internal fun threadTestFloors(topicId: String = "t1", postCount: Int = 2): List<ThreadPostV2> {
    val floors = buildList {
        add(
            ThreadPostV2(
                id = "op-$topicId",
                topicId = topicId,
                kind = PostKindV2.Original,
                floor = 1,
                authorName = "阿岛",
                timeLabel = "3 小时前",
                body = "这是楼主的第一层正文，长度足够验证 68 字符的阅读行宽。",
                likeCount = 2,
                // Real payload shapes so the screenshot proves the blocks render, not just text.
                poll = threadTestPoll(),
                quote = threadTestQuote(),
            ),
        )
        for (floor in 2..postCount) {
            add(
                ThreadPostV2(
                    id = "$topicId-r$floor",
                    topicId = topicId,
                    kind = PostKindV2.Reply,
                    floor = floor.toLong(),
                    authorName = "岛友",
                    timeLabel = "1 小时前",
                    body = if (floor == 2) "这是第一层回复。" else "第 $floor 楼正文。",
                ),
            )
        }
    }
    return floors
}

/** A closed multi-option poll with real percentages, as a server payload would carry it. */
internal fun threadTestPoll() = ThreadPollV2(
    name = "poll-1",
    question = "你更喜欢哪款邮件工具？",
    options = listOf(
        ThreadPollOptionV2(id = "1", label = "Thunderbird", percent = 68f, votes = 87),
        ThreadPollOptionV2(id = "2", label = "Evolution", percent = 22f, votes = 28),
        ThreadPollOptionV2(id = "3", label = "其他", percent = 10f, votes = 13),
    ),
    totalVotes = 128,
    closed = true,
    voted = true,
    votedOptionIds = setOf("1"),
)

/** A quoted floor reference, the shape NMB `>>No.x` and Discourse quote blocks produce. */
internal fun threadTestQuote() = PostQuoteV2(
    postId = "t1-r9",
    authorName = "岛友",
    excerpt = "我用的是 Thunderbird，稳定可靠，支持多账号。",
    floor = 9,
)

/**
 * Feed port double: records the real aggregate reads and read writes.
 *
 * [loadGate] keeps the initial read suspended, which is the only way to assert the skeleton
 * state without inventing a delay in production code.
 */
internal class WorkspaceFeedDependencies(
    var sources: List<FeedSourceV2> = listOf(threadTestFeedSource),
    var page: (FeedQueryV2, Boolean) -> Result<FeedPageDataV2> = { _, _ ->
        Result.success(threadTestFeedPage())
    },
) : FeedDependenciesV2 {
    val loads = mutableListOf<ThreadFeedLoadCall>()
    val reads = mutableListOf<Pair<String, Boolean>>()
    var loadGate: CompletableDeferred<Unit>? = null

    override suspend fun sources(): List<FeedSourceV2> = sources

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        load(query, append = false)

    override suspend fun load(query: FeedQueryV2, append: Boolean): Result<FeedPageDataV2> {
        loads += ThreadFeedLoadCall(query = query, append = append)
        loadGate?.await()
        return page(query, append)
    }

    override suspend fun setRead(item: FeedItemV2, read: Boolean): Result<Unit> {
        reads += item.id to read
        return Result.success(Unit)
    }
}

/** One recorded `FeedDependenciesV2.load` call, query and paging direction included. */
internal data class ThreadFeedLoadCall(val query: FeedQueryV2, val append: Boolean)

internal val threadTestFeedSource = FeedSourceV2(
    id = "nmb",
    name = "A岛",
    accent = ThreadSourceV2.Nmbxd,
    capabilities = SourceCapabilities(
        feed = FeedCapabilities(
            filters = setOf(FeedFilter.LATEST, FeedFilter.NEW, FeedFilter.HOT),
        ),
    ),
)

/** A second source that declares fewer filters, so an aggregate read has a real restriction. */
internal val threadTestFeedSecondSource = FeedSourceV2(
    id = "tieba",
    name = "贴吧",
    accent = ThreadSourceV2.Tieba,
    capabilities = SourceCapabilities(
        feed = FeedCapabilities(filters = setOf(FeedFilter.LATEST, FeedFilter.NEW)),
    ),
)

internal fun threadTestFeedItem(
    id: String = "t1",
    title: String = "信息流里的真实主题",
    unread: Boolean = true,
    saved: Boolean = false,
    replyCountKnown: Boolean = true,
) = FeedItemV2(
    id = "nmb:$id",
    sourceId = "nmb",
    sourceName = "A岛",
    channelName = "综合版",
    title = title,
    excerpt = "摘要：$title",
    authorName = "阿岛",
    replyCount = 12,
    replyCountKnown = replyCountKnown,
    // A trend row carries heat instead of a count; the row must print this, not “0 回复”.
    hotLabel = if (replyCountKnown) null else "热度 8",
    timeLabel = "2 小时前",
    unread = unread,
    saved = saved,
)

internal fun threadTestFeedPage(
    items: List<FeedItemV2> = listOf(threadTestFeedItem()),
    hasMore: Boolean = false,
    failures: List<FeedSourceFailureV2> = emptyList(),
) = FeedPageDataV2(items = items, hasMore = hasMore, failures = failures)

/** A five-row list with every row state the screenshot and smoke tests need. */
internal fun threadTestFeedRows(): List<FeedItemV2> = listOf(
    threadTestFeedItem("t1", "信息流里的真实主题"),
    threadTestFeedItem("t2", "第二个主题：已读并收藏", unread = false, saved = true),
    threadTestFeedItem("t3", "没有回复数的榜单条目", replyCountKnown = false),
    threadTestFeedItem("t4", "第四个主题：也读数过", unread = false),
    threadTestFeedItem("t5", "第五个主题：刚发布"),
)

/**
 * Thread port double: records the real `loadThread` request, the posted reply and the
 * like call, so the test asserts on dependencies rather than pixels.
 */
internal class WorkspaceThreadDependencies(    var page: (ThreadRequestV2) -> Result<ThreadPageDataV2> = { request ->
        Result.success(threadTestThreadPage(request.topicId))
    },
) : ThreadDependenciesV2 {
    val requests = mutableListOf<ThreadRequestV2>()
    val replies = mutableListOf<ReplyDraftV2>()
    val likes = mutableListOf<SetLikeV2>()

    override suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2> {
        requests += request
        return page(request)
    }

    override suspend fun sendReply(draft: ReplyDraftV2): Result<ThreadPostV2?> {
        replies += draft
        return Result.success(
            ThreadPostV2(
                id = "sent-${replies.size}",
                topicId = draft.topicId,
                kind = PostKindV2.Reply,
                floor = 3,
                authorName = "我",
                body = draft.text,
            ),
        )
    }

    override suspend fun setPostLiked(request: SetLikeV2): Result<Long?> {
        likes += request
        return Result.success(3)
    }

    override suspend fun loadDraft(topicId: String): String? = null
}


/** One in-memory appearance document, so settings tests write and re-read the same value. */
internal class WorkspaceAppearanceRepository : AppearanceRepository {
    private val state = MutableStateFlow(AppearancePreferences())

    override fun observe() = state

    override suspend fun save(preferences: AppearancePreferences) {
        state.value = preferences
    }

    override suspend fun reset() {
        state.value = AppearancePreferences()
    }
}


/** Empty history: the home dashboard then shows its "no reading yet" state. */
internal class WorkspaceHistoryRepository : HistoryRepository {
    override fun getHistory(typeFilter: String?): kotlinx.coroutines.flow.Flow<PagingData<HistoryItem>> =
        flowOf(PagingData.empty())

    override fun observeRecent(limit: Int) = flowOf(emptyList<HistoryItem>())

    override suspend fun getHistoryPage(
        typeFilter: String?,
        request: PageRequest,
    ): Result<Page<HistoryItem>> = Result.success(Page(items = emptyList()))

    override suspend fun addToHistory(item: HistoryItem) = Unit

    override suspend fun clearHistory() = Unit
}

/** Empty inbox: the badge tests supply their own counts through the summary flow. */
internal class WorkspaceInboxRepository : InboxRepository {
    private val summary = MutableStateFlow(InboxSummary())

    override fun getInbox(filter: InboxFilter) = flowOf(PagingData.empty<InboxEvent>())

    override fun observeSummary() = summary

    override suspend fun upsert(event: InboxEvent) = Unit

    override suspend fun markRead(id: String, read: Boolean) = Unit

    override suspend fun markAllRead(filter: InboxFilter) = Unit

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean) = Unit

    override suspend fun delete(id: String) = Unit
}


/** Empty read-later store: the shelf then paints its own empty state. */
internal class WorkspaceReadLaterRepository : ReadLaterRepository {
    override suspend fun add(item: ReadLaterItem): Result<ReadLaterItem> = Result.success(item)

    override suspend fun remove(id: String): Result<Unit> = Result.success(Unit)

    override fun isSaved(sourceId: String, sourceType: String, targetId: String) = flowOf(false)

    override fun observeCount() = flowOf(0L)

    override suspend fun getPage(request: PageRequest): Result<Page<ReadLaterItem>> =
        Result.success(Page(items = emptyList()))

    override suspend fun clear(): Result<Unit> = Result.success(Unit)
}


/** Empty paged inbox; the keyset read answers a valid empty page. */
internal class WorkspaceInboxPagingRepository : InboxPagingRepository {
    override suspend fun getInboxPage(filter: InboxFilter, limit: Int, offset: Int) = InboxPage()

    override suspend fun getInboxPage(
        filter: InboxFilter,
        request: PageRequest,
    ): Result<Page<InboxEvent>> = Result.success(Page(items = emptyList()))

    override suspend fun getInboxFilterCounts() = InboxFilterCounts()

    override suspend fun getUnreadSourceIds(filter: InboxFilter) = emptyList<String>()

    override suspend fun getInboxEvent(id: String): InboxEvent? = null

    override fun observeMutedSourceIds() = flowOf(emptySet<String>())
}


/** In-memory settings document, typed by key, for the settings page tests. */
internal class WorkspaceSettingsRepository : SettingsRepository {
    private val values = MutableStateFlow<Map<String, Any>>(emptyMap())

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> saveValue(key: String, value: T?, type: kotlin.reflect.KType) {
        values.value = if (value == null) values.value - key else values.value + (key to value)
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: kotlin.reflect.KType): T? =
        values.value[key] as? T

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: kotlin.reflect.KType) =
        values.map { it[key] as? T }
}

/** No signed-in accounts; the account panel then shows its login action. */
internal class WorkspaceAccountRepository : AccountRepository {
    override fun getCurrentAccounts() = flowOf(emptyList<Account>())

    override fun getAccounts(sourceId: String) = flowOf(emptyList<Account>())

    override fun getCurrentAccount(sourceId: String) = flowOf(null)

    override suspend fun addAccount(account: Account) = Unit

    override suspend fun updateAccount(account: Account) = Unit

    override suspend fun deleteAccount(id: String) = Unit

    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}


/** Empty draft box; the shelf then paints its "no drafts" state. */
internal class WorkspaceDraftRepository : PostDraftRepository {
    override fun observeAll() = flowOf(emptyList<SavedPostDraft>())

    override suspend fun get(key: PostDraftKey): SavedPostDraft? = null

    override suspend fun save(draft: SavedPostDraft) = Unit

    override suspend fun discard(key: PostDraftKey) = Unit
}
