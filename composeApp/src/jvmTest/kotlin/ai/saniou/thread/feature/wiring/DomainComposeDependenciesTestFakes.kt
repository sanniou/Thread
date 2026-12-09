package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.platform.AttachmentPicker
import ai.saniou.thread.domain.model.SearchCapabilities
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.PostPollDraft
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.UploadProgress
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.MentionCheck
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.feature.compose.ComposeDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Fakes for [DomainComposeDependenciesTest]: a source catalog, a post repository that
 * records the draft it received, and stand-ins for the mention/search/directory ports.
 *
 * Kept in their own file so the test class stays a readable list of assertions.
 */
internal fun posting(
    requiresTitle: Boolean,
    supportsPollCreation: Boolean = false,
): SourceCapabilities = SourceCapabilities(
    supportsTopicCreation = true,
    supportsReplies = true,
    // The adapter's default title policy reads this capability, matching Discourse.
    supportsTopicWindow = requiresTitle,
    supportsPollCreation = supportsPollCreation,
)

internal fun composeChannel(
    id: String,
    name: String,
    displayName: String? = null,
    groupName: String = "综合",
    canCreateTopic: Boolean? = null,
    children: List<Channel> = emptyList(),
): Channel = Channel(
    id = id,
    name = name,
    displayName = displayName,
    description = "",
    descriptionText = null,
    groupId = groupName,
    groupName = groupName,
    sourceName = "测试",
    sort = null,
    topicCount = 0,
    postCount = 0,
    autoDelete = null,
    canCreateTopic = canCreateTopic,
    children = children,
)

internal fun fakeComposeSource(
    id: String,
    capabilities: SourceCapabilities,
    channels: List<Channel> = emptyList(),
) = FakeComposeSource(id, capabilities, channels)

internal class FakeComposeSource(
    override val id: String,
    override val capabilities: SourceCapabilities,
    initialChannels: List<Channel>,
) : Source {
    override val name: String = id
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "登录")

    private val channels = MutableStateFlow(initialChannels)
    var fetchCount: Int = 0
        private set

    override fun observeChannels(): Flow<List<Channel>> = channels

    override suspend fun fetchChannels(): Result<Unit> {
        fetchCount += 1
        return Result.success(Unit)
    }

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not used"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

internal class FakeComposeSourceRepository(
    private val sources: List<Source>,
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> =
        Result.failure(UnsupportedOperationException("not used"))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? =
        sources.firstOrNull { it.id == sourceId }
}

internal data class PostCall(
    val sourceId: String,
    val channelId: String,
    val draft: PostDraft,
)

internal class FakePostRepository(
    private val result: PostResult = PostResult(sourceId = "tieba", postId = "p1", topicId = "t1"),
    private val failure: Throwable? = null,
    private val progress: List<UploadProgress> = emptyList(),
) : PostRepository {
    val calls: MutableList<PostCall> = mutableListOf()
    var progressCalls: Int = 0
        private set

    override suspend fun createThread(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
    ): PostResult {
        calls += PostCall(sourceId, channelId, draft)
        failure?.let { throw it }
        return result
    }

    override suspend fun createThread(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
        onUploadProgress: (UploadProgress) -> Unit,
    ): PostResult {
        progressCalls += 1
        calls += PostCall(sourceId, channelId, draft)
        progress.forEach(onUploadProgress)
        failure?.let { throw it }
        return result
    }

    override suspend fun createReply(
        sourceId: String,
        topicId: String,
        draft: PostDraft,
    ): PostResult = PostResult(sourceId = sourceId)
}


/** Only `checkMentions` matters here; every other search method stays at its default. */
internal class FakeMentionConnector(
    override val sourceId: String,
    private val result: Result<MentionCheck>,
) : ai.saniou.thread.domain.source.ForumSearchConnector {
    var calls: Int = 0
        private set
    var checkedNames: List<String> = emptyList()
        private set

    override fun searchTopics(
        query: String,
    ): kotlinx.coroutines.flow.Flow<androidx.paging.PagingData<Topic>> =
        flowOf(androidx.paging.PagingData.empty())

    override fun searchComments(
        query: String,
    ): kotlinx.coroutines.flow.Flow<androidx.paging.PagingData<Comment>> =
        flowOf(androidx.paging.PagingData.empty())

    override suspend fun checkMentions(names: List<String>): Result<MentionCheck> {
        calls += 1
        checkedNames = names
        return result
    }
}

internal class FakeSearchRegistry(
    searchConnectors: List<ai.saniou.thread.domain.source.ForumSearchConnector>,
) : ai.saniou.thread.domain.source.ConnectorRegistry by
    ai.saniou.thread.domain.source.DefaultConnectorRegistry(
        sources = emptySet(),
        searchConnectors = searchConnectors.toSet(),
    )

/** Stored drafts are read through `observeAll`; save/get are not used by the manager. */
internal class FakeDraftRepository(
    drafts: List<SavedPostDraft> = emptyList(),
) : PostDraftRepository {
    private val state = MutableStateFlow(drafts)
    val discarded: MutableList<PostDraftKey> = mutableListOf()

    override fun observeAll(): Flow<List<SavedPostDraft>> = state

    override suspend fun get(key: PostDraftKey): SavedPostDraft? =
        state.value.firstOrNull { it.key == key }

    override suspend fun save(draft: SavedPostDraft) {
        state.value = state.value.filterNot { it.key == draft.key } + draft
    }

    override suspend fun discard(key: PostDraftKey) {
        discarded += key
        state.value = state.value.filterNot { it.key == key }
    }
}

/** Grouped search + tag autocomplete, the two endpoints the composer directory uses. */
internal class FakeDirectoryConnector(
    override val sourceId: String,
    private val users: List<Author>,
    private val tags: List<String>,
) : ai.saniou.thread.domain.source.ForumSearchConnector {
    var lastRequest: ForumSearchRequest? = null
        private set
    var lastTagQuery: String? = null
        private set

    override fun searchTopics(query: String): Flow<androidx.paging.PagingData<Topic>> =
        flowOf(androidx.paging.PagingData.empty())

    override fun searchComments(query: String): Flow<androidx.paging.PagingData<Comment>> =
        flowOf(androidx.paging.PagingData.empty())

    override suspend fun search(request: ForumSearchRequest): Result<ForumSearchResult> {
        lastRequest = request
        return Result.success(ForumSearchResult(query = request.query, users = users))
    }

    override suspend fun searchTags(
        query: String,
        limit: Int?,
        categoryId: Long?,
    ): Result<List<String>> {
        lastTagQuery = query
        return Result.success(tags.take(limit ?: Int.MAX_VALUE))
    }
}
