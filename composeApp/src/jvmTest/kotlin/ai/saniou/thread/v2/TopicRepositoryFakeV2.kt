package ai.saniou.thread.v2

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicMetadata
import ai.saniou.thread.domain.repository.TopicRepository
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant

/**
 * Delegation base for v2 tests that need a whole [TopicRepository] but only
 * exercise one write path.
 *
 * Relocated from the deleted v1 page fixtures (`ai.saniou.thread.feature`), which
 * the feed save/read test still used; the single-purpose test harness moved with
 * it, the v1 page fixtures did not.
 */
internal class TopicRepositoryFakeV2 : TopicRepository {
    var comments: List<Comment> = emptyList()

    override fun getTopicDetail(
        sourceId: String,
        id: String,
        forceRefresh: Boolean,
    ): Flow<Topic> = flowOf(topicFixtureV2(id = id))

    override fun getTopicMetadata(
        sourceId: String,
        id: String,
        forceRefresh: Boolean,
    ): Flow<TopicMetadata> = flowOf(topicMetadataFixtureV2(id = id))

    override fun getTopicCommentsPager(
        sourceId: String,
        topicId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        startPage: Int,
    ): Flow<PagingData<Comment>> = staticPagingDataFixtureV2(comments)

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

private const val TOPIC_FIXTURE_ID_V2 = "12345"

private fun authorFixtureV2(id: String = "author-1", name: String = "Alice"): Author =
    Author(id = id, name = name)

private fun topicFixtureV2(
    id: String = TOPIC_FIXTURE_ID_V2,
    title: String = "Topic title",
    content: String = "Topic body",
): Topic = Topic(
    id = id,
    channelId = "42",
    channelName = "Test Channel",
    title = title,
    content = content,
    summary = null,
    author = authorFixtureV2(),
    createdAt = Instant.fromEpochSeconds(0),
    commentCount = 1,
    sourceId = "tieba",
    sourceName = "Tieba",
    sourceUrl = "https://example.test/t/$id",
)

private fun topicMetadataFixtureV2(
    id: String = TOPIC_FIXTURE_ID_V2,
    title: String = "Topic title",
    channelName: String = "Test Channel",
): TopicMetadata = TopicMetadata(
    id = id,
    channelId = "42",
    channelName = channelName,
    title = title,
    author = authorFixtureV2(),
    createdAt = Instant.fromEpochSeconds(0),
    commentCount = 2,
    sourceName = "Tieba",
    sourceUrl = "https://example.test/t/$id",
    totalPages = null,
)

private fun <T : Any> staticPagingDataFixtureV2(items: List<T>): Flow<PagingData<T>> =
    Pager(PagingConfig(pageSize = items.size.coerceAtLeast(1))) {
        StaticPagingSourceFixtureV2(items)
    }.flow

private class StaticPagingSourceFixtureV2<T : Any>(
    private val items: List<T>,
) : PagingSource<Int, T>() {
    override fun getRefreshKey(state: PagingState<Int, T>): Int? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> =
        LoadResult.Page(data = items, prevKey = null, nextKey = null)
}
