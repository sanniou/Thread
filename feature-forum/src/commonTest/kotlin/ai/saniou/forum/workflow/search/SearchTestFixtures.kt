package ai.saniou.forum.workflow.search

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.ForumSearchRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.SearchSuggestion
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

internal const val TEST_SOURCE_ID = "tieba"

internal data class QuerySearchCall(val sourceId: String, val query: String)
internal data class ChannelSearchCall(
    val sourceId: String,
    val channelId: String,
    val channelName: String,
    val query: String,
)
internal data class SuggestCall(val sourceId: String, val query: String, val isForum: Boolean)

internal class FakeForumSearchRepository : ForumSearchRepository {
    val topicSearches = mutableListOf<QuerySearchCall>()
    val commentSearches = mutableListOf<QuerySearchCall>()
    val channelSearches = mutableListOf<QuerySearchCall>()
    val userSearches = mutableListOf<QuerySearchCall>()
    val inChannelSearches = mutableListOf<ChannelSearchCall>()
    val suggestCalls = mutableListOf<SuggestCall>()

    var suggestHandler: suspend (keyword: String, isForum: Boolean) -> Result<List<SearchSuggestion>> =
        { _, _ -> Result.success(emptyList()) }

    override fun searchTopics(sourceId: String, query: String): Flow<PagingData<Topic>> {
        topicSearches += QuerySearchCall(sourceId, query)
        return flowOf(PagingData.empty())
    }

    override fun searchComments(sourceId: String, query: String): Flow<PagingData<Comment>> {
        commentSearches += QuerySearchCall(sourceId, query)
        return flowOf(PagingData.empty())
    }

    override fun searchChannels(sourceId: String, query: String): Flow<PagingData<Channel>> {
        channelSearches += QuerySearchCall(sourceId, query)
        return flowOf(PagingData.empty())
    }

    override fun searchUsers(sourceId: String, query: String): Flow<PagingData<Author>> {
        userSearches += QuerySearchCall(sourceId, query)
        return flowOf(PagingData.empty())
    }

    override fun searchChannelTopics(
        sourceId: String,
        channelId: String,
        channelName: String,
        query: String,
    ): Flow<PagingData<Topic>> {
        inChannelSearches += ChannelSearchCall(sourceId, channelId, channelName, query)
        return flowOf(PagingData.empty())
    }

    override suspend fun suggest(
        sourceId: String,
        query: String,
        isForum: Boolean,
    ): Result<List<SearchSuggestion>> {
        suggestCalls += SuggestCall(sourceId, query, isForum)
        return suggestHandler(query, isForum)
    }
}

internal fun testSuggestion(
    text: String,
    isForum: Boolean = false,
): SearchSuggestion = SearchSuggestion(
    text = text,
    sourceId = TEST_SOURCE_ID,
    isForum = isForum,
)

internal fun testSource(supportsSearchSuggestions: Boolean = true): Source = object : Source {
    override val id: String = TEST_SOURCE_ID
    override val name: String = "Tieba"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities =
        SourceCapabilities(supportsSearchSuggestions = supportsSearchSuggestions)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "test")
    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not used in search tests"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

internal class FakeSourceRepository(
    private val source: Source?,
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.failure(UnsupportedOperationException("not used"))

    override fun getAvailableSources(): List<Source> = listOfNotNull(source)

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(getAvailableSources())

    override fun getSource(sourceId: String): Source? = source?.takeIf { it.id == sourceId }
}
