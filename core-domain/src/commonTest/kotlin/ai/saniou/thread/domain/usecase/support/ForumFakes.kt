package ai.saniou.thread.domain.usecase.support

import ai.saniou.thread.domain.model.FeedType
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.feed.FeedRefreshReport
import ai.saniou.thread.domain.model.feed.TimelineItem
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Notice
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.model.search.GlobalSearchResponse
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.repository.ChannelRepository
import ai.saniou.thread.domain.repository.FavoriteRepository
import ai.saniou.thread.domain.repository.FeedRepository
import ai.saniou.thread.domain.repository.ForumSearchRepository
import ai.saniou.thread.domain.repository.GlobalSearchRepository
import ai.saniou.thread.domain.repository.NoticeRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.PostRepository
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.repository.ReactionRepository
import ai.saniou.thread.domain.repository.ReferenceRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.source.SearchSuggestion
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

data class TopicDetailCall(val sourceId: String, val topicId: String, val forceRefresh: Boolean)

data class TopicCommentsCall(val sourceId: String, val topicId: String, val isPoOnly: Boolean, val initialPage: Int, val isReverse: Boolean)

data class SubCommentsCall(val sourceId: String, val topicId: String, val commentId: String, val page: Int)

data class ImagePageCall(
    val sourceId: String,
    val threadId: String,
    val channelId: String,
    val channelName: String,
    val picId: String,
    val picIndex: String,
    val seeLz: Boolean,
    val forward: Boolean,
    val batchSize: Int,
)

class FakeTopicRepository : TopicRepository {
    var detailFlow: Flow<Topic> = flowOf(topic())
    var metadataFlow: Flow<TopicMetadata> = flowOf(topicMetadata())
    var imagesFlow: Flow<List<Image>> = flowOf(emptyList())
    var commentsPagerFlow: Flow<PagingData<Comment>> = flowOf(PagingData.empty())
    var commentsFlow: Flow<List<Comment>> = flowOf(emptyList())
    var subCommentsResult: Result<SubCommentPage> = Result.success(SubCommentPage(emptyList(), hasMore = false))
    var imagePageResult: Result<List<Image>> = Result.success(emptyList())

    val detailCalls = mutableListOf<TopicDetailCall>()
    val metadataCalls = mutableListOf<TopicDetailCall>()
    val commentsPagerCalls = mutableListOf<TopicCommentsCall>()
    val commentsCalls = mutableListOf<Triple<String, String, Boolean>>()
    val subCommentsCalls = mutableListOf<SubCommentsCall>()
    val imagesCalls = mutableListOf<Pair<String, String>>()
    val imagePageCalls = mutableListOf<ImagePageCall>()
    val lastReadCommentCalls = mutableListOf<Triple<String, String, String>>()

    override fun getTopicDetail(sourceId: String, id: String, forceRefresh: Boolean): Flow<Topic> {
        detailCalls += TopicDetailCall(sourceId, id, forceRefresh)
        return detailFlow
    }

    override fun getTopicMetadata(sourceId: String, id: String, forceRefresh: Boolean): Flow<TopicMetadata> {
        metadataCalls += TopicDetailCall(sourceId, id, forceRefresh)
        return metadataFlow
    }

    override fun getTopicCommentsPager(
        sourceId: String,
        topicId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        startPage: Int,
    ): Flow<PagingData<Comment>> {
        commentsPagerCalls += TopicCommentsCall(sourceId, topicId, isPoOnly, startPage, isReverse)
        return commentsPagerFlow
    }

    override suspend fun getSubComments(
        sourceId: String,
        topicId: String,
        commentId: String,
        page: Int,
    ): Result<SubCommentPage> {
        subCommentsCalls += SubCommentsCall(sourceId, topicId, commentId, page)
        return subCommentsResult
    }

    override fun getTopicImages(sourceId: String, threadId: String): Flow<List<Image>> {
        imagesCalls += sourceId to threadId
        return imagesFlow
    }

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
    ): Result<List<Image>> {
        imagePageCalls += ImagePageCall(
            sourceId = sourceId,
            threadId = threadId,
            channelId = channelId,
            channelName = channelName,
            picId = picId,
            picIndex = picIndex,
            seeLz = seeLz,
            forward = forward,
            batchSize = batchSize,
        )
        return imagePageResult
    }

    override fun getTopicComments(sourceId: String, topicId: String, isPoOnly: Boolean): Flow<List<Comment>> {
        commentsCalls += Triple(sourceId, topicId, isPoOnly)
        return commentsFlow
    }

    override suspend fun updateTopicLastReadCommentId(sourceId: String, threadId: String, replyId: String) {
        lastReadCommentCalls += Triple(sourceId, threadId, replyId)
    }
}

data class RecentChannelsCall(val sourceId: String, val limit: Long)

data class ChannelTopicsPagingCall(
    val sourceId: String,
    val channelId: String,
    val isTimeline: Boolean,
    val initialPage: Int,
)

class FakeChannelRepository : ChannelRepository {
    var channelsFlow: Flow<List<Channel>> = flowOf(emptyList())
    var recentChannelsFlow: Flow<List<Channel>> = flowOf(emptyList())
    var fetchResult: Result<Unit> = Result.success(Unit)
    var topicsPagingFlow: Flow<PagingData<Topic>> = flowOf(PagingData.empty())
    var channelNameFlow: Flow<String?> = flowOf("综合")
    var channelDetailFlow: Flow<Channel?> = flowOf(channel())
    var lastOpenedChannel: Channel? = null

    val fetchCalls = mutableListOf<Pair<String, Boolean>>()
    val channelsCalls = mutableListOf<String>()
    val recentCalls = mutableListOf<RecentChannelsCall>()
    val topicsPagingCalls = mutableListOf<ChannelTopicsPagingCall>()
    val channelNameCalls = mutableListOf<Pair<String, String>>()
    val channelDetailCalls = mutableListOf<Pair<String, String>>()
    val savedLastOpened = mutableListOf<Channel?>()
    val fallbackCalls = mutableListOf<Triple<String, String, Boolean>>()

    override fun getChannels(sourceId: String): Flow<List<Channel>> {
        channelsCalls += sourceId
        return channelsFlow
    }

    override fun getRecentChannels(sourceId: String, limit: Long): Flow<List<Channel>> {
        recentCalls += RecentChannelsCall(sourceId, limit)
        return recentChannelsFlow
    }

    override suspend fun fetchChannels(sourceId: String, forceRefresh: Boolean): Result<Unit> {
        fetchCalls += sourceId to forceRefresh
        return fetchResult
    }

    override fun getChannelTopicsPaging(
        sourceId: String,
        channelId: String,
        isTimeline: Boolean,
        initialPage: Int,
    ): Flow<PagingData<Topic>> {
        topicsPagingCalls += ChannelTopicsPagingCall(sourceId, channelId, isTimeline, initialPage)
        return topicsPagingFlow
    }

    override fun getChannelName(sourceId: String, channelId: String): Flow<String?> {
        channelNameCalls += sourceId to channelId
        return channelNameFlow
    }

    override fun getChannelDetail(sourceId: String, channelId: String): Flow<Channel?> {
        channelDetailCalls += sourceId to channelId
        return channelDetailFlow
    }

    override suspend fun saveLastOpenedChannel(channel: Channel?) {
        savedLastOpened += channel
    }

    override suspend fun getLastOpenedChannel(): Channel? = lastOpenedChannel

    override suspend fun setFallbackMode(sourceId: String, channelId: String, enabled: Boolean) {
        fallbackCalls += Triple(sourceId, channelId, enabled)
    }
}

class FakeFavoriteRepository : FavoriteRepository {
    var favoriteChannelsFlow: Flow<List<Channel>> = flowOf(emptyList())
    var isFavoriteFlow: Flow<Boolean> = flowOf(false)

    val favoriteCalls = mutableListOf<String>()
    val toggleCalls = mutableListOf<Pair<String, Channel>>()
    val isFavoriteCalls = mutableListOf<Pair<String, String>>()

    override fun getFavoriteChannels(sourceId: String): Flow<List<Channel>> {
        favoriteCalls += sourceId
        return favoriteChannelsFlow
    }

    override suspend fun toggleFavorite(sourceId: String, channel: Channel) {
        toggleCalls += sourceId to channel
    }

    override fun isFavorite(sourceId: String, channel: String): Flow<Boolean> {
        isFavoriteCalls += sourceId to channel
        return isFavoriteFlow
    }
}

class FakePostRepository : PostRepository {
    var threadResult: PostResult = PostResult(sourceId = "nmb", topicId = "t1")
    var replyResult: PostResult = PostResult(sourceId = "nmb", postId = "r1")

    val threadCalls = mutableListOf<Triple<String, String, PostDraft>>()
    val replyCalls = mutableListOf<Triple<String, String, PostDraft>>()

    override suspend fun createThread(sourceId: String, channelId: String, draft: PostDraft): PostResult {
        threadCalls += Triple(sourceId, channelId, draft)
        return threadResult
    }

    override suspend fun createReply(sourceId: String, topicId: String, draft: PostDraft): PostResult {
        replyCalls += Triple(sourceId, topicId, draft)
        return replyResult
    }
}

class FakePostDraftRepository : PostDraftRepository {
    var draftsFlow: Flow<List<SavedPostDraft>> = flowOf(emptyList())
    var storedDraft: SavedPostDraft? = null

    val saved = mutableListOf<SavedPostDraft>()
    val discarded = mutableListOf<PostDraftKey>()
    val getCalls = mutableListOf<PostDraftKey>()

    override fun observeAll(): Flow<List<SavedPostDraft>> = draftsFlow

    override suspend fun get(key: PostDraftKey): SavedPostDraft? {
        getCalls += key
        return storedDraft
    }

    override suspend fun save(draft: SavedPostDraft) {
        saved += draft
    }

    override suspend fun discard(key: PostDraftKey) {
        discarded += key
    }
}

class FakeReactionRepository : ReactionRepository {
    var upvoteResult: Result<Unit> = Result.success(Unit)
    var downvoteResult: Result<Unit> = Result.success(Unit)
    var notInterestedResult: Result<String> = Result.success("ok")

    val upvoteCalls = mutableListOf<Pair<String, String>>()
    val downvoteCalls = mutableListOf<Pair<String, String>>()
    val notInterestedCalls = mutableListOf<NotInterestedCall>()

    override suspend fun upvoteTopic(sourceId: String, topicId: String): Result<Unit> {
        upvoteCalls += sourceId to topicId
        return upvoteResult
    }

    override suspend fun downvoteTopic(sourceId: String, topicId: String): Result<Unit> {
        downvoteCalls += sourceId to topicId
        return downvoteResult
    }

    override suspend fun submitNotInterested(
        sourceId: String,
        topicId: String,
        channelId: String?,
        reasonIds: String,
        extra: String,
        clickTimeMs: Long,
    ): Result<String> {
        notInterestedCalls += NotInterestedCall(sourceId, topicId, channelId, reasonIds, extra, clickTimeMs)
        return notInterestedResult
    }
}

data class NotInterestedCall(
    val sourceId: String,
    val topicId: String,
    val channelId: String?,
    val reasonIds: String,
    val extra: String,
    val clickTimeMs: Long,
)

class FakeReferenceRepository : ReferenceRepository {
    var referenceFlow: Flow<Comment> = flowOf(comment())
    val calls = mutableListOf<Long>()

    override fun getReference(id: Long): Flow<Comment> {
        calls += id
        return referenceFlow
    }
}

class FakeNoticeRepository : NoticeRepository {
    var latestFlow: Flow<Notice?> = flowOf(notice())
    var fetchError: Throwable? = null

    var fetchCount = 0
    val readIds = mutableListOf<String>()

    override suspend fun getLatestNotice(): Flow<Notice?> = latestFlow

    override suspend fun fetchAndCacheNotice() {
        fetchCount += 1
        fetchError?.let { throw it }
    }

    override suspend fun markAsRead(id: String) {
        readIds += id
    }
}

class FakeForumSearchRepository : ForumSearchRepository {
    var suggestResult: Result<List<SearchSuggestion>> = Result.success(emptyList())
    val suggestCalls = mutableListOf<Triple<String, String, Boolean>>()

    override fun searchTopics(sourceId: String, query: String): Flow<PagingData<Topic>> =
        flowOf(PagingData.empty())

    override fun searchComments(sourceId: String, query: String): Flow<PagingData<Comment>> =
        flowOf(PagingData.empty())

    override fun searchChannels(sourceId: String, query: String): Flow<PagingData<Channel>> =
        flowOf(PagingData.empty())

    override fun searchUsers(sourceId: String, query: String): Flow<PagingData<Author>> =
        flowOf(PagingData.empty())

    override fun searchChannelTopics(
        sourceId: String,
        channelId: String,
        channelName: String,
        query: String,
    ): Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    override suspend fun suggest(
        sourceId: String,
        query: String,
        isForum: Boolean,
    ): Result<List<SearchSuggestion>> {
        suggestCalls += Triple(sourceId, query, isForum)
        return suggestResult
    }
}

class FakeGlobalSearchRepository : GlobalSearchRepository {
    var response: GlobalSearchResponse = GlobalSearchResponse(
        query = "",
        results = emptyList(),
        topicCount = 0,
        commentCount = 0,
        articleCount = 0,
    )
    val calls = mutableListOf<GlobalSearchCall>()

    override suspend fun search(
        query: String,
        types: Set<GlobalSearchType>,
        limitPerType: Long,
    ): GlobalSearchResponse {
        calls += GlobalSearchCall(query, types, limitPerType)
        return response
    }
}

data class GlobalSearchCall(
    val query: String,
    val types: Set<GlobalSearchType>,
    val limitPerType: Long,
)

class FakeFeedRepository : FeedRepository {
    var timelineFlow: Flow<PagingData<TimelineItem>> = flowOf(PagingData.empty())
    var refreshReport: FeedRefreshReport = FeedRefreshReport()
    var feedFlow: Flow<PagingData<Topic>> = flowOf(PagingData.empty())

    val timelineCalls = mutableListOf<TimelineCall>()
    val refreshCalls = mutableListOf<TimelineCall>()

    override fun getTimelinePaging(
        sourceIds: Set<String>?,
        includeReader: Boolean,
        socialSourceIds: Set<String>?,
        includeSocial: Boolean,
    ): Flow<PagingData<TimelineItem>> {
        timelineCalls += TimelineCall(sourceIds, includeReader, socialSourceIds, includeSocial)
        return timelineFlow
    }

    override suspend fun refreshTimeline(
        sourceIds: Set<String>?,
        includeReader: Boolean,
        socialSourceIds: Set<String>?,
        includeSocial: Boolean,
    ): FeedRefreshReport {
        refreshCalls += TimelineCall(sourceIds, includeReader, socialSourceIds, includeSocial)
        return refreshReport
    }

    override fun getFeed(sourceId: String, feedType: FeedType): Flow<PagingData<Topic>> = feedFlow
}

data class TimelineCall(
    val sourceIds: Set<String>?,
    val includeReader: Boolean,
    val socialSourceIds: Set<String>?,
    val includeSocial: Boolean,
)

class FakeSourceRepository : SourceRepository {
    var sources: List<Source> = emptyList()
    var sourcesFlow: Flow<List<Source>> = flowOf(emptyList())
    var aggregatedResult: Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    val aggregatedCalls = mutableListOf<Pair<Int, Set<String>?>>()
    var observeCount = 0

    override suspend fun getAggregatedFeed(page: Int, sourceIds: Set<String>?): Result<AggregatedFeedPage> {
        aggregatedCalls += page to sourceIds
        return aggregatedResult
    }

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> {
        observeCount += 1
        return sourcesFlow
    }

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}
