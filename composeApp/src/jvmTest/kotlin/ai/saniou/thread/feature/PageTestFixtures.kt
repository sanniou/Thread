package ai.saniou.thread.feature

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.repository.GlobalSearchRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant

internal const val PAGE_TEST_SOURCE_ID = "tieba"
internal const val PAGE_TEST_TOPIC_ID = "12345"
internal const val PAGE_TEST_USER_HASH = "user-1"

internal fun <T : Any> staticPagingData(items: List<T>): Flow<PagingData<T>> =
    Pager(PagingConfig(pageSize = items.size.coerceAtLeast(1))) {
        StaticPagingSource(items)
    }.flow

internal fun pageTestAuthor(
    id: String = "author-1",
    name: String = "Alice",
): Author = Author(id = id, name = name)

internal fun pageTestChannel(
    id: String = "42",
    name: String = "Test Channel",
): Channel = Channel(
    id = id,
    name = name,
    displayName = name,
    description = "Channel description",
    descriptionText = null,
    groupId = "group-1",
    groupName = "Group",
    sourceName = "Tieba",
    sort = 0,
    topicCount = 0,
    postCount = 0,
    autoDelete = 0,
)

internal fun pageTestTopic(
    id: String = PAGE_TEST_TOPIC_ID,
    title: String = "Topic title",
    content: String = "Topic body",
): Topic = Topic(
    id = id,
    channelId = "42",
    channelName = "Test Channel",
    title = title,
    content = content,
    summary = null,
    author = pageTestAuthor(),
    createdAt = Instant.fromEpochSeconds(0),
    commentCount = 1,
    sourceId = PAGE_TEST_SOURCE_ID,
    sourceName = "Tieba",
    sourceUrl = "https://example.test/t/$id",
)

internal fun pageTestTopicMetadata(
    id: String = PAGE_TEST_TOPIC_ID,
    title: String = "Topic title",
    channelName: String = "Test Channel",
    totalPages: Int? = null,
): TopicMetadata = TopicMetadata(
    id = id,
    channelId = "42",
    channelName = channelName,
    title = title,
    author = pageTestAuthor(),
    createdAt = Instant.fromEpochSeconds(0),
    commentCount = 2,
    sourceName = "Tieba",
    sourceUrl = "https://example.test/t/$id",
    totalPages = totalPages,
)

internal fun pageTestComment(
    id: String,
    content: String = "reply $id",
    floor: Long = 2,
    topicId: String = PAGE_TEST_TOPIC_ID,
): Comment = Comment(
    id = id,
    topicId = topicId,
    author = pageTestAuthor(),
    createdAt = Instant.fromEpochSeconds(0),
    title = null,
    content = content,
    isAdmin = false,
    floor = floor,
)

internal fun pageTestSource(
    id: String = PAGE_TEST_SOURCE_ID,
    name: String = "Tieba",
    capabilities: SourceCapabilities = SourceCapabilities(),
): Source = object : Source {
    override val id: String = id
    override val name: String = name
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = capabilities
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "test")

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not used"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

internal class PageTestSourceRepository(
    private val sources: List<Source> = emptyList(),
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.failure(UnsupportedOperationException("not used"))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

internal class PageTestWorkspaceSessionRepository(
    initial: WorkspaceSession = WorkspaceSession(),
) : WorkspaceSessionRepository {
    val session = MutableStateFlow(initial)
    private val updateLog = CopyOnWriteArrayList<WorkspaceSession>()

    /** Snapshot-iterating view so `waitUntil`/assertions never race the caller coroutine. */
    val updates: List<WorkspaceSession> get() = updateLog

    override fun observe(): Flow<WorkspaceSession> = session

    override suspend fun get(): WorkspaceSession = session.value

    override suspend fun save(session: WorkspaceSession) {
        this.session.value = session
        updateLog += session
    }

    override suspend fun update(transform: (WorkspaceSession) -> WorkspaceSession) {
        val updated = transform(session.value)
        session.value = updated
        updateLog += updated
    }
}

internal class PageTestGlobalSearchRepository(
    var results: List<GlobalSearchResult> = emptyList(),
) : GlobalSearchRepository {
    private val searchLog = CopyOnWriteArrayList<Pair<String, Set<GlobalSearchType>>>()

    /** Snapshot-iterating view so `waitUntil`/assertions never race the caller coroutine. */
    val searches: List<Pair<String, Set<GlobalSearchType>>> get() = searchLog

    override suspend fun search(
        query: String,
        types: Set<GlobalSearchType>,
        limitPerType: Long,
    ): GlobalSearchResponse {
        searchLog += query to types
        return GlobalSearchResponse(
            query = query,
            results = results,
            topicCount = results.count { it.type == GlobalSearchType.TOPIC }.toLong(),
            commentCount = results.count { it.type == GlobalSearchType.COMMENT }.toLong(),
            articleCount = results.count { it.type == GlobalSearchType.ARTICLE }.toLong(),
        )
    }
}

/**
 * Topic repository fake shared by the detail/trend/hub page tests.
 *
 * The reply pager returns [comments] through a real [Pager] so empty and content surfaces
 * render through the same paging state machine as production.
 */
internal class PageTestTopicRepository : TopicRepository {
    private val metadataCallLog = CopyOnWriteArrayList<Triple<String, String, Boolean>>()
    private val pagerCallLog = CopyOnWriteArrayList<Pair<String, String>>()

    /** Snapshot-iterating views so `waitUntil`/assertions never race the caller coroutine. */
    val metadataCalls: List<Triple<String, String, Boolean>> get() = metadataCallLog
    val pagerCalls: List<Pair<String, String>> get() = pagerCallLog

    var metadata: (sourceId: String, topicId: String) -> Flow<TopicMetadata> =
        { _, topicId -> flowOf(pageTestTopicMetadata(id = topicId)) }
    var comments: List<Comment> = emptyList()
    var commentsFailure: Throwable? = null

    override fun getTopicDetail(
        sourceId: String,
        id: String,
        forceRefresh: Boolean,
    ): Flow<Topic> = flowOf(pageTestTopic(id = id))

    override fun getTopicMetadata(
        sourceId: String,
        id: String,
        forceRefresh: Boolean,
    ): Flow<TopicMetadata> {
        metadataCallLog += Triple(sourceId, id, forceRefresh)
        return metadata(sourceId, id)
    }

    override fun getTopicCommentsPager(
        sourceId: String,
        topicId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        startPage: Int,
    ): Flow<PagingData<Comment>> {
        pagerCallLog += sourceId to topicId
        commentsFailure?.let { failure -> return failingPagingFlow(failure) }
        return staticPagingData(comments)
    }

    override suspend fun getSubComments(
        sourceId: String,
        topicId: String,
        commentId: String,
        page: Int,
    ): Result<SubCommentPage> = Result.success(SubCommentPage(emptyList(), hasMore = false))

    override fun getTopicImages(sourceId: String, threadId: String): Flow<List<Image>> =
        flowOf(emptyList())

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
    ): Flow<List<Comment>> = flowOf(comments)

    override suspend fun updateTopicLastReadCommentId(
        sourceId: String,
        threadId: String,
        replyId: String,
    ) = Unit
}

private fun failingPagingFlow(error: Throwable): Flow<PagingData<Comment>> =
    Pager(PagingConfig(pageSize = 1)) { FailingCommentPagingSource(error) }.flow

private class FailingCommentPagingSource(
    private val error: Throwable,
) : androidx.paging.PagingSource<Int, Comment>() {
    override fun getRefreshKey(state: androidx.paging.PagingState<Int, Comment>): Int? = null

    override suspend fun load(
        params: LoadParams<Int>,
    ): LoadResult<Int, Comment> = LoadResult.Error(error)
}
