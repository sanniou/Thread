package ai.saniou.forum.workflow.topicdetail

import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.content.ContentEdge
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.ChannelRepository
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.ContentGraphRepository
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.ReactionRepository
import ai.saniou.thread.domain.repository.ReportRepository
import ai.saniou.thread.domain.repository.SubscriptionRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import ai.saniou.thread.domain.service.ImageUrlResolver
import ai.saniou.thread.domain.source.ReportHandle
import ai.saniou.thread.domain.source.ReportTarget
import androidx.paging.PagingData
import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlin.time.Instant

internal const val TEST_SOURCE_ID = "tieba"
internal const val TEST_TOPIC_ID = "12345"

internal fun testAuthor(
    id: String = "author-1",
    name: String = "Alice",
): Author = Author(id = id, name = name)

internal fun testTopicMetadata(
    id: String = TEST_TOPIC_ID,
    channelId: String = "42",
    channelName: String = "测试吧",
    title: String = "Topic title",
    sourceUrl: String = "https://tieba.baidu.com/p/$id",
    totalPages: Int? = null,
): TopicMetadata = TopicMetadata(
    id = id,
    channelId = channelId,
    channelName = channelName,
    title = title,
    author = testAuthor(),
    createdAt = Instant.fromEpochSeconds(0),
    commentCount = 0,
    sourceName = "Tieba",
    sourceUrl = sourceUrl,
    totalPages = totalPages,
)

internal fun testTopic(id: String = TEST_TOPIC_ID): Topic = Topic(
    id = id,
    channelId = "42",
    channelName = "测试吧",
    title = "Topic title",
    content = "Topic body",
    summary = null,
    author = testAuthor(),
    createdAt = Instant.fromEpochSeconds(0),
    commentCount = 0,
    sourceId = TEST_SOURCE_ID,
    sourceName = "Tieba",
    sourceUrl = "https://tieba.baidu.com/p/$id",
)

internal fun testComment(
    id: String,
    content: String = "comment $id",
    title: String? = null,
    author: Author = testAuthor(),
): Comment = Comment(
    id = id,
    topicId = TEST_TOPIC_ID,
    author = author,
    createdAt = Instant.fromEpochSeconds(0),
    title = title,
    content = content,
    isAdmin = false,
    floor = 2,
)

internal fun testComments(count: Int): List<Comment> = List(count) { testComment("c$it") }

internal data class MetadataCall(
    val sourceId: String,
    val topicId: String,
    val forceRefresh: Boolean,
)

internal data class PagerCall(
    val sourceId: String,
    val topicId: String,
    val isPoOnly: Boolean,
    val isReverse: Boolean,
    val startPage: Int,
)

internal data class SubCommentsCall(
    val sourceId: String,
    val topicId: String,
    val commentId: String,
    val page: Int,
)

internal data class LastReadCall(
    val sourceId: String,
    val topicId: String,
    val replyId: String,
)

internal class FakeTopicRepository : TopicRepository {
    val metadataCalls = mutableListOf<MetadataCall>()
    val pagerCalls = mutableListOf<PagerCall>()
    val subCommentsCalls = mutableListOf<SubCommentsCall>()
    val lastReadCalls = mutableListOf<LastReadCall>()
    val topicDetailCalls = mutableListOf<Triple<String, String, Boolean>>()

    var metadataHandler: (MetadataCall) -> Flow<TopicMetadata> =
        { flowOf(testTopicMetadata()) }
    var pagerHandler: (PagerCall) -> Flow<PagingData<Comment>> =
        { flowOf(PagingData.empty()) }
    var subCommentsHandler: suspend (SubCommentsCall) -> Result<SubCommentPage> =
        { Result.success(SubCommentPage(emptyList(), hasMore = false)) }
    var topicDetailFlow: Flow<Topic> = flowOf(testTopic())

    override fun getTopicDetail(
        sourceId: String,
        id: String,
        forceRefresh: Boolean,
    ): Flow<Topic> {
        topicDetailCalls += Triple(sourceId, id, forceRefresh)
        return topicDetailFlow
    }

    override fun getTopicMetadata(
        sourceId: String,
        id: String,
        forceRefresh: Boolean,
    ): Flow<TopicMetadata> {
        val call = MetadataCall(sourceId, id, forceRefresh)
        metadataCalls += call
        return metadataHandler(call)
    }

    override fun getTopicCommentsPager(
        sourceId: String,
        topicId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        startPage: Int,
    ): Flow<PagingData<Comment>> {
        val call = PagerCall(sourceId, topicId, isPoOnly, isReverse, startPage)
        pagerCalls += call
        return pagerHandler(call)
    }

    override suspend fun getSubComments(
        sourceId: String,
        topicId: String,
        commentId: String,
        page: Int,
    ): Result<SubCommentPage> {
        val call = SubCommentsCall(sourceId, topicId, commentId, page)
        subCommentsCalls += call
        return subCommentsHandler(call)
    }

    override fun getTopicImages(sourceId: String, threadId: String): Flow<List<Image>> =
        emptyFlow()

    override suspend fun fetchTopicImagePage(
        sourceId: String,
        threadId: String,
        channelId: String,
        channelName: String,
        picId: String,
        picIndex: String,
        seeLz: Boolean,
        forward: Boolean,
        batchSize: Int,
    ): Result<List<Image>> = Result.success(emptyList())

    override fun getTopicComments(
        sourceId: String,
        topicId: String,
        isPoOnly: Boolean,
    ): Flow<List<Comment>> = emptyFlow()

    override suspend fun updateTopicLastReadCommentId(
        sourceId: String,
        threadId: String,
        replyId: String,
    ) {
        lastReadCalls += LastReadCall(sourceId, threadId, replyId)
    }
}

internal class FakeSubscriptionRepository : SubscriptionRepository {
    var activeKey: String? = "subscription-key"
    val isSubscribedFlow = MutableStateFlow(false)
    val toggleCalls = mutableListOf<Triple<String, String, Boolean>>()
    var toggleHandler: suspend (key: String, id: String, subscribed: Boolean) -> Result<String> =
        { _, _, _ -> Result.success("已订阅") }

    override suspend fun getActiveSubscriptionKey(): String? = activeKey

    override fun observeActiveSubscriptionKey(): Flow<String?> = flowOf(activeKey)

    override fun getSubscriptionFeed(subscriptionKey: String): Flow<PagingData<Topic>> =
        flowOf(PagingData.empty())

    override suspend fun toggleSubscription(
        subscriptionKey: String,
        subscriptionId: String,
        isSubscribed: Boolean,
    ): Result<String> {
        toggleCalls += Triple(subscriptionKey, subscriptionId, isSubscribed)
        return toggleHandler(subscriptionKey, subscriptionId, isSubscribed)
    }

    override fun isSubscribed(subscriptionKey: String, postId: String): Flow<Boolean> =
        isSubscribedFlow

    override suspend fun syncLocalSubscriptions(subscriptionKey: String) = Unit

    override suspend fun hasLocalSubscriptions(subscriptionKey: String): Boolean = false

    override fun getSubscriptionKeys(): Flow<List<String>> = flowOf(emptyList())

    override suspend fun addSubscriptionKey(key: String) = Unit

    override suspend fun setActiveSubscriptionKey(key: String) = Unit

    override fun generateRandomSubscriptionId(): String = "random-id"
}

internal class FakeBookmarkRepository : BookmarkRepository {
    val added = mutableListOf<Bookmark>()

    override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> =
        error("not used")

    override suspend fun addBookmark(bookmark: Bookmark) {
        added += bookmark
    }

    override suspend fun removeBookmark(id: String) = Unit

    override fun isBookmarked(id: String): Flow<Boolean> = flowOf(false)
}

internal class FakeChannelRepository : ChannelRepository {
    val nameCalls = mutableListOf<Pair<String, String>>()
    var nameFlow: Flow<String?> = flowOf("测试吧")

    override fun getChannels(sourceId: String): Flow<List<Channel>> = flowOf(emptyList())

    override fun getRecentChannels(sourceId: String, limit: Long): Flow<List<Channel>> =
        flowOf(emptyList())

    override suspend fun fetchChannels(sourceId: String, forceRefresh: Boolean): Result<Unit> =
        Result.success(Unit)

    override fun getChannelTopicsPaging(
        sourceId: String,
        channelId: String,
        isTimeline: Boolean,
        initialPage: Int,
    ): Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    override fun getChannelName(sourceId: String, channelId: String): Flow<String?> {
        nameCalls += sourceId to channelId
        return nameFlow
    }

    override fun getChannelDetail(sourceId: String, channelId: String): Flow<Channel?> = flowOf(null)

    override suspend fun saveLastOpenedChannel(channel: Channel?) = Unit

    override suspend fun getLastOpenedChannel(): Channel? = null

    override suspend fun setFallbackMode(sourceId: String, channelId: String, enabled: Boolean) =
        Unit
}

internal class FakeReactionRepository : ReactionRepository {
    val upvoteCalls = mutableListOf<Pair<String, String>>()
    val downvoteCalls = mutableListOf<Pair<String, String>>()
    var upvoteResult: Result<Unit> = Result.success(Unit)
    var downvoteResult: Result<Unit> = Result.success(Unit)
    var upvoteHandler: (suspend (sourceId: String, topicId: String) -> Result<Unit>)? = null
    var downvoteHandler: (suspend (sourceId: String, topicId: String) -> Result<Unit>)? = null

    override suspend fun upvoteTopic(sourceId: String, topicId: String): Result<Unit> {
        upvoteCalls += sourceId to topicId
        return upvoteHandler?.invoke(sourceId, topicId) ?: upvoteResult
    }

    override suspend fun downvoteTopic(sourceId: String, topicId: String): Result<Unit> {
        downvoteCalls += sourceId to topicId
        return downvoteHandler?.invoke(sourceId, topicId) ?: downvoteResult
    }

    override suspend fun submitNotInterested(
        sourceId: String,
        topicId: String,
        channelId: String?,
        reasonIds: String,
        extra: String,
        clickTimeMs: Long,
    ): Result<String> = Result.success("")
}

internal data class ReportCall(val sourceId: String, val target: ReportTarget)

internal class FakeReportRepository : ReportRepository {
    val calls = mutableListOf<ReportCall>()
    var handler: suspend (ReportCall) -> Result<ReportHandle> =
        { Result.success(ReportHandle(url = "https://report.example/1")) }

    override suspend fun prepareReport(
        sourceId: String,
        target: ReportTarget,
    ): Result<ReportHandle> {
        val call = ReportCall(sourceId, target)
        calls += call
        return handler(call)
    }
}

internal class FakeContentBlockRepository : ContentBlockRepository {
    val blocks = MutableStateFlow<List<ContentBlock>>(emptyList())
    val added = mutableListOf<ContentBlock>()

    override fun observeBlocks(): Flow<List<ContentBlock>> = blocks

    override suspend fun getBlocks(): List<ContentBlock> = blocks.value

    override suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope,
    ): ContentBlock {
        val block = ContentBlock(type = ContentBlockType.KEYWORD, keywords = keywords, scope = scope)
        added += block
        return block
    }

    override suspend fun addUserRule(
        userId: String?,
        userName: String?,
        scope: ContentBlockScope,
    ): ContentBlock {
        val block = ContentBlock(
            type = ContentBlockType.USER,
            userId = userId,
            userName = userName,
            scope = scope,
        )
        added += block
        return block
    }

    override suspend fun removeBlock(id: Long) = Unit

    override suspend fun clearBlocks() = Unit
}

internal class FakeHistoryRepository : HistoryRepository {
    val added = mutableListOf<HistoryItem>()

    override fun getHistory(typeFilter: String?): Flow<PagingData<HistoryItem>> =
        flowOf(PagingData.empty())

    override fun observeRecent(limit: Int): Flow<List<HistoryItem>> = flowOf(emptyList())

    override suspend fun addToHistory(item: HistoryItem) {
        added += item
    }

    override suspend fun clearHistory() = Unit
}

internal class FakeImageUrlResolver : ImageUrlResolver {
    val resolved = mutableListOf<Image>()

    override suspend fun initialize(): Boolean = true

    override fun resolveOriginal(image: Image): String {
        resolved += image
        return "orig:${image.originalUrl}"
    }
}

internal class FakeContentGraphRepository : ContentGraphRepository {
    val relatedReferences = mutableListOf<ContentReference>()
    val rebuildReferences = mutableListOf<ContentReference>()
    val relatedFlow: Flow<PagingData<RelatedContent>> = flowOf(PagingData.empty())

    override suspend fun upsert(edge: ContentEdge) = Unit

    override suspend fun removeFor(reference: ContentReference) = Unit

    override fun getRelated(reference: ContentReference): Flow<PagingData<RelatedContent>> {
        relatedReferences += reference
        return relatedFlow
    }

    override suspend fun rebuild(reference: ContentReference): Int {
        rebuildReferences += reference
        return 0
    }
}

internal class FakeWorkspaceSessionRepository(
    initial: WorkspaceSession = WorkspaceSession(),
) : WorkspaceSessionRepository {
    val session = MutableStateFlow(initial)
    val updates = mutableListOf<WorkspaceSession>()

    override fun observe(): Flow<WorkspaceSession> = session

    override suspend fun get(): WorkspaceSession = session.value

    override suspend fun save(session: WorkspaceSession) {
        this.session.value = session
    }

    override suspend fun update(transform: (WorkspaceSession) -> WorkspaceSession) {
        val updated = transform(session.value)
        session.value = updated
        updates += updated
    }
}

/** Collects holder effects so tests can assert one-shot messages without Compose resources. */
internal fun TestScope.collectEffects(store: TopicDetailStore): List<TopicDetailEffect> {
    val effects = mutableListOf<TopicDetailEffect>()
    backgroundScope.launch { store.effects.collect { effects += it } }
    return effects
}

/**
 * Follows [TopicRepliesStateHolder.state] and eagerly collects whichever pager is current so
 * fake repository pager-request calls are recorded, mirroring the UI `collectAsLazyPagingItems`.
 */
internal fun TestScope.observeReplies(holder: TopicRepliesStateHolder) {
    backgroundScope.launch {
        holder.state
            .map { it.replies }
            .distinctUntilChanged()
            .collectLatest { pager -> pager.collect { } }
    }
}