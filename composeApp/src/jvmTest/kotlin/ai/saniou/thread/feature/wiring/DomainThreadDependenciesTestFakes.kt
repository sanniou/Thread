package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.platform.AttachmentPicker
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockScopeKind
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.bookmark.BookmarkEntry
import ai.saniou.thread.domain.model.bookmark.BookmarkMutation
import ai.saniou.thread.domain.model.bookmark.BookmarkTarget
import ai.saniou.thread.domain.model.bookmark.BookmarkableType
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.PollChartType
import ai.saniou.thread.domain.model.forum.PostFlagReason
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.PostReport
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicWindow
import ai.saniou.thread.domain.model.forum.TopicWindowRequest
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.paging.SubCommentCursor
import ai.saniou.thread.data.paging.PagingProfileRegistry
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.source.BookmarkConnector
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.model.chat.PmParticipant
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.PrivateMessageConnector
import ai.saniou.thread.domain.source.PostActionConnector
import ai.saniou.thread.domain.source.SubCommentConnector
import ai.saniou.thread.domain.source.TopicStreamConnector
import ai.saniou.thread.domain.source.TopicTrackingConnector
import ai.saniou.thread.feature.thread.ReplyDraft
import ai.saniou.thread.feature.thread.SetLike
import ai.saniou.thread.feature.thread.ThreadRequest
import ai.saniou.thread.feature.thread.ThreadWatchLevel
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Fakes for the thread adapter suites: a topic repository, a source/catalog pair, the
 * stream and the per-feature connectors the adapter asks for.
 *
 * Kept apart from the assertions so both test files stay readable.
 */
internal class FakePmParticipants(
    override val sourceId: String = "discourse",
) : PrivateMessageConnector {
    override val supportsParticipantManagement: Boolean = true
    val added = mutableListOf<Pair<String, String>>()
    val removed = mutableListOf<Pair<String, String>>()

    override suspend fun participants(topicId: String): Result<List<PmParticipant>> =
        Result.success(listOf(PmParticipant(userId = "2", username = "bob", name = "Bob")))

    override suspend fun addParticipant(topicId: String, username: String): Result<Unit> {
        added += topicId to username
        return Result.success(Unit)
    }

    override suspend fun removeParticipant(topicId: String, username: String): Result<Unit> {
        removed += topicId to username
        return Result.success(Unit)
    }
}

internal fun threadTopic(): Topic = Topic(
    id = "t1",
    channelId = "c1",
    channelName = "开发",
    title = "主题",
    content = "主楼",
    summary = null,
    author = Author(id = "a1", name = "楼主"),
    createdAt = Instant.fromEpochMilliseconds(0),
    commentCount = 2,
    sourceId = "discourse",
    sourceName = "Discourse",
    sourceUrl = "https://example.com/t1",
)

internal fun threadMetadata(): TopicMetadata = TopicMetadata(
    id = "t1",
    channelId = "c1",
    channelName = "开发",
    title = "主题",
    author = Author(id = "a1", name = "楼主"),
    createdAt = Instant.fromEpochMilliseconds(0),
    commentCount = 2,
    sourceName = "Discourse",
    sourceUrl = "https://example.com/t1",
    capabilities = SourceCapabilities(
        supportsReplies = true,
        supportsReport = true,
        supportsPostActions = true,
        supportsTopicWindow = true,
        supportsTopicViewFilters = true,
    ),
)

internal fun threadComment(
    id: String,
    authorId: String,
    floor: Long,
): Comment = Comment(
    id = id,
    topicId = "t1",
    author = Author(id = authorId, name = "用户 $authorId"),
    createdAt = Instant.fromEpochMilliseconds(floor * 1_000),
    title = null,
    content = "回复 $id",
    isAdmin = false,
    floor = floor,
    sourceId = "discourse",
)

internal class FakeThreadTopicRepository : TopicRepository {
    var topic: Topic = threadTopic()
    var metadata: TopicMetadata = threadMetadata()
    var comments: List<Comment> = listOf(
        threadComment("p2", "a2", 2),
        threadComment("p3", "a3", 3),
    )
    val lastReadUpdates = mutableListOf<Triple<String, String, String>>()
    val tokenPageRequests = mutableListOf<PageRequest>()
    var tokenPageResult: ((PageRequest) -> Result<Page<Comment>>)? = null

    override suspend fun getTopicCommentsPage(
        sourceId: String,
        topicId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        request: PageRequest,
    ): Result<Page<Comment>> {
        tokenPageRequests += request
        tokenPageResult?.let { return it(request) }
        return Result.success(
            Page(
                items = comments,
                totalItems = comments.size.toLong(),
                pageIndex = 1,
            ),
        )
    }

    override fun getTopicDetail(sourceId: String, id: String, forceRefresh: Boolean): Flow<Topic> =
        flowOf(topic)

    override fun getTopicMetadata(
        sourceId: String,
        id: String,
        forceRefresh: Boolean,
    ): Flow<TopicMetadata> = flowOf(metadata)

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

    val lastAccessUpdates = mutableListOf<Triple<String, String, Long?>>()

    override suspend fun updateTopicLastAccessTime(
        sourceId: String,
        topicId: String,
        visitedAt: Long?,
    ): Result<Unit> {
        lastAccessUpdates += Triple(sourceId, topicId, visitedAt)
        return Result.success(Unit)
    }

    override suspend fun updateTopicLastReadCommentId(
        sourceId: String,
        threadId: String,
        replyId: String,
    ) {
        lastReadUpdates += Triple(sourceId, threadId, replyId)
    }
}

internal class FakeThreadSourceRepository(
    private val capabilities: SourceCapabilities = SourceCapabilities(
        supportsReplies = true,
        supportsTopicWindow = true,
        supportsTopicViewFilters = true,
    ),
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = emptyList()

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(emptyList())

    override fun getSource(sourceId: String): Source = FakeThreadSource(sourceId, capabilities)
}

internal class FakeThreadSource(
    override val id: String,
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsReplies = true,
        supportsTopicWindow = true,
        supportsTopicViewFilters = true,
    ),
) : Source {
    override val name: String = "来源 $id"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Manual(
        title = "登录",
        description = "",
        fields = emptyList(),
    )

    override fun pagingProfile(surface: String): PagingProfile =
        PagingProfileRegistry.pagingProfile("discourse", surface)

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

internal class FakeTopicStream(
    override val sourceId: String = "discourse",
) : TopicStreamConnector {
    val requests = mutableListOf<TopicWindowRequest>()
    val postIdReads = mutableListOf<List<String>>()

    override suspend fun getTopicWindow(request: TopicWindowRequest): Result<TopicWindow> {
        requests += request
        return Result.success(
            TopicWindow(
                topic = threadTopic(),
                posts = listOf(threadComment("p1", "a1", 1), threadComment("p2", "a2", 2)),
            ),
        )
    }

    override suspend fun getPostWindow(
        topicId: String,
        postIds: List<String>,
        postNumber: Int?,
        ascending: Boolean,
        includeSuggested: Boolean,
    ): Result<TopicWindow> {
        postIdReads += postIds
        return Result.success(
            TopicWindow(
                topic = threadTopic(),
                posts = listOf(threadComment("p1", "a1", 1), threadComment("p2", "a2", 2)),
            ),
        )
    }

    override suspend fun getPostByNumber(topicId: String, postNumber: Int): Result<Comment> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))
}

internal class FakePostActions(override val sourceId: String) : PostActionConnector {
    val likes = mutableListOf<String>()
    val unlikes = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    val recovered = mutableListOf<String>()
    var recoverResult: Result<Unit> = Result.success(Unit)
    val edits = mutableListOf<Pair<String, String>>()
    var editResult: Result<Unit> = Result.success(Unit)
    val reports = mutableListOf<PostReport>()
    var reasons: List<PostFlagReason> = listOf(PostFlagReason(7, "垃圾内容"))
    var reasonsResult: Result<List<PostFlagReason>> = Result.success(reasons)

    override suspend fun like(topicId: String, postId: String): Result<Unit> {
        likes += postId
        return Result.success(Unit)
    }

    override suspend fun unlike(topicId: String, postId: String): Result<Unit> {
        unlikes += postId
        return Result.success(Unit)
    }

    override suspend fun flagReasons(): Result<List<PostFlagReason>> =
        if (reasonsResult.isSuccess) Result.success(reasons) else reasonsResult

    override suspend fun report(request: PostReport): Result<Unit> {
        reports += request
        return Result.success(Unit)
    }

    override suspend fun deletePost(postId: String): Result<Unit> {
        deleted += postId
        return Result.success(Unit)
    }

    override suspend fun recoverPost(postId: String): Result<Unit> {
        recovered += postId
        return recoverResult
    }

    override suspend fun editPost(postId: String, raw: String): Result<Unit> {
        edits += postId to raw
        return editResult
    }
}

internal class FakeBookmarks(override val sourceId: String) : BookmarkConnector {
    val created = mutableListOf<BookmarkTarget>()
    val updated = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    var nextId: String = "b1"

    override suspend fun getUserBookmarks(
        username: String,
        page: Int,
        limit: Int,
    ): Result<PagedResult<BookmarkEntry>> = Result.success(PagedResult(emptyList()))

    override suspend fun createBookmark(
        target: BookmarkTarget,
        mutation: BookmarkMutation,
    ): Result<BookmarkEntry> {
        created += target
        return Result.success(
            BookmarkEntry(id = nextId, type = target.type, bookmarkableId = target.id),
        )
    }

    override suspend fun updateBookmark(
        id: String,
        mutation: BookmarkMutation,
    ): Result<BookmarkEntry> {
        updated += id
        return Result.success(BookmarkEntry(id = id, type = BookmarkableType.POST, bookmarkableId = "p2"))
    }

    override suspend fun deleteBookmark(id: String): Result<Unit> {
        deleted += id
        return Result.success(Unit)
    }

    override suspend fun clearReminders(ids: List<String>): Result<Unit> = Result.success(Unit)
}

internal class FakeTopicTracking(
    override val sourceId: String,
    private val markUnreadResult: Result<Unit> = Result.success(Unit),
) : TopicTrackingConnector {
    val visits = mutableListOf<String>()
    val unreadCalls = mutableListOf<Pair<String, Boolean>>()
    val levels = mutableListOf<Pair<String, Int>>()

    override suspend fun trackVisit(topicId: String): Result<Unit> {
        visits += topicId
        return Result.success(Unit)
    }

    override suspend fun markUnread(topicId: String, all: Boolean): Result<Unit> {
        unreadCalls += topicId to all
        return markUnreadResult
    }

    override suspend fun setNotificationLevel(
        topicId: String,
        level: ai.saniou.thread.domain.model.forum.TopicNotificationLevel,
    ): Result<Unit> {
        levels += topicId to level.apiValue
        return Result.success(Unit)
    }
}

internal class FakeContentBlocks : ContentBlockRepository {
    val blocks = mutableListOf<ContentBlock>()
    val addedUserIds = mutableListOf<String>()
    val addedPostIds = mutableListOf<String>()

    override fun observeBlocks(): Flow<List<ContentBlock>> = flowOf(blocks)

    override suspend fun getBlocks(): List<ContentBlock> = blocks.toList()

    override suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope,
    ): ContentBlock {
        val block = ContentBlock(
            id = (blocks.size + 1).toLong(),
            type = ContentBlockType.KEYWORD,
            keywords = keywords,
        )
        blocks += block
        return block
    }

    override suspend fun addUserRule(
        userId: String?,
        userName: String?,
        scope: ContentBlockScope,
    ): ContentBlock {
        userId?.let { addedUserIds += it }
        val block = ContentBlock(
            id = (blocks.size + 1).toLong(),
            type = ContentBlockType.USER,
            userId = userId,
            userName = userName,
        )
        blocks += block
        return block
    }

    override suspend fun addPostRule(
        postId: String,
        scope: ContentBlockScope,
    ): ContentBlock {
        addedPostIds += postId
        val block = ContentBlock(
            id = (blocks.size + 1).toLong(),
            type = ContentBlockType.POST,
            scope = scope,
        )
        blocks += block
        return block
    }

    override suspend fun removeBlock(id: Long) {
        blocks.removeAll { it.id == id }
    }

    override suspend fun clearBlocks() {
        blocks.clear()
    }
}

internal class FakeReplyPostRepository : PostRepository {
    val drafts: MutableList<PostDraft> = mutableListOf()

    override suspend fun createThread(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
    ): PostResult = PostResult(sourceId = sourceId)

    override suspend fun createReply(
        sourceId: String,
        topicId: String,
        draft: PostDraft,
    ): PostResult {
        drafts += draft
        return PostResult(sourceId = sourceId)
    }
}

/** Records the native pages the adapter asked for, so cursor math is observable. */
internal class FakeSubComments(
    override val sourceId: String = "discourse",
    private val pages: Map<Int, SubCommentPage> = emptyMap(),
) : SubCommentConnector {
    val requestedPages = mutableListOf<Int>()

    override suspend fun getSubComments(
        topicId: String,
        commentId: String,
        page: Int,
    ): Result<SubCommentPage> {
        requestedPages += page
        val value = pages[page]
            ?: return Result.failure(IllegalStateException("unexpected page $page"))
        return Result.success(value)
    }
}

internal fun threadDependencies(
repository: FakeThreadTopicRepository = FakeThreadTopicRepository(),
sourceRepository: SourceRepository = FakeThreadSourceRepository(),
actions: FakePostActions? = null,
bookmarks: FakeBookmarks? = null,
tracking: FakeTopicTracking? = null,
blocks: FakeContentBlocks? = null,
postRepository: PostRepository? = null,
draftRepository: FakePostDraftStore? = null,
picker: AttachmentPicker? = null,
pm: PrivateMessageConnector? = null,
subComments: SubCommentConnector? = null,
currentUserIdFor: (suspend (String) -> String?)? = null,
stream: TopicStreamConnector? = null,
): DomainThreadDependencies = DomainThreadDependencies(
topicRepository = repository,
sourceRepository = sourceRepository,
postRepository = postRepository,
registry = DefaultConnectorRegistry(
        sources = emptySet(),
        postActionConnectors = setOfNotNull<PostActionConnector>(actions),
        bookmarkConnectors = setOfNotNull<BookmarkConnector>(bookmarks),
        topicTrackingConnectors = setOfNotNull<TopicTrackingConnector>(tracking),
        privateMessageConnectors = setOfNotNull(pm),
        subCommentConnectors = setOfNotNull(subComments),
        topicStreamConnectors = setOfNotNull(stream),
),
postDraftRepository = draftRepository,
attachmentPicker = picker,
contentBlockRepository = blocks,
currentUserIdFor = currentUserIdFor,
)

/** The one thread request every adapter test loads. */
internal fun threadRequest(): ThreadRequest =
    ThreadRequest(topicId = "t1", sourceId = "discourse")
