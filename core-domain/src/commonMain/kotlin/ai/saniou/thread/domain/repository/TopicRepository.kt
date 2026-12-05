package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.SubCommentPage
import ai.saniou.thread.domain.model.forum.TopicMetadata
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow

import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
/**
 * 帖子相关的仓库接口，定义了帖子数据的契约
 */
interface TopicRepository {

    /**
     * 获取帖子详情
     *
     * @param sourceId 来源ID
     * @param id 帖子ID
     * @param forceRefresh 是否强制从网络刷新
     * @return 包含帖子详情的 Flow
     */
    fun getTopicDetail(sourceId: String, id: String, forceRefresh: Boolean = false): Flow<Topic>

    /**
     * 获取帖子元数据
     *
     * @param sourceId 来源ID
     * @param id 帖子ID
     * @param forceRefresh 是否强制从网络刷新
     * @return 包含帖子元数据的 Flow
     */
    fun getTopicMetadata(sourceId: String, id: String, forceRefresh: Boolean = false): Flow<TopicMetadata>

    /**
     * 获取帖子回复的分页数据
     *
     * @param sourceId 来源ID
     * @param threadId 帖子ID
     * @param isPoOnly 是否只看PO主
     * @param topicId 帖子ID
     * @param isPoOnly 是否只看PO主
     * @return 包含帖子回复分页数据的 Flow
     */
    fun getTopicCommentsPager(
        sourceId: String,
        topicId: String,
        isPoOnly: Boolean,
        isReverse: Boolean = false,
        startPage: Int = 1,
    ): Flow<PagingData<Comment>>

    /**
     * 获取楼中楼（子评论）
     *
     * @param sourceId 来源ID
     * @param topicId 帖子ID
     * @param commentId 评论ID
     * @param page 页码
     * @return 包含子评论页的 Result；`hasMore` 由 source 自己的分页信号给出
     */
    suspend fun getSubComments(sourceId: String, topicId: String, commentId: String, page: Int): Result<SubCommentPage>

    /**
     * 获取帖子中的所有图片
     *
     * @param sourceId 来源ID
     * @param threadId 帖子ID
     * @return 包含图片列表的 Flow
     */
    fun getTopicImages(sourceId: String, threadId: String): Flow<List<Image>>

    /**
     * 远程分页拉取帖内图片流（如贴吧 picpage）。无缓存 [getTopicImages] 的补充。
     *
     * @param channelId 吧/频道 ID
     * @param channelName 吧/频道名
     * @param picId 当前锚点图片 ID（可空，首屏传空）
     * @param picIndex 当前锚点序号（1-based 字符串，首屏可 "1"）
     * @param seeLz 是否只看楼主图
     * @param forward true=向后取 next 张，false=向前
     */
    suspend fun fetchTopicImagePage(
        sourceId: String,
        threadId: String,
        channelId: String,
        channelName: String,
        picId: String = "",
        picIndex: String = "1",
        seeLz: Boolean = false,
        forward: Boolean = true,
        batchSize: Int = 10,
    ): Result<List<Image>>


    /**
     * 获取帖子的所有回复（非分页）
     *
     * @param sourceId 来源ID
     * @param topicId 帖子ID
     * @param isPoOnly 是否只看PO主
     * @return 包含帖子回复列表的 Flow
     */
    fun getTopicComments(sourceId: String, topicId: String, isPoOnly: Boolean): Flow<List<Comment>>

    /**
     * Ensures one comment page is present in the local cache before [getTopicComments] is read.
     *
     * Connectors without a server post-window (Tieba/NMB) page by offset; the v2 reader reads
     * the cache flow, so it must explicitly request the page it wants. Default is a no-op for
     * fakes and repositories that already populate their flow.
     */
    suspend fun ensureTopicComments(
        sourceId: String,
        topicId: String,
        page: Int,
        isPoOnly: Boolean = false,
        isReverse: Boolean = false,
        forceRefresh: Boolean = false,
    ): Result<Unit> = Result.success(Unit)

    /**
     * Returns exactly one bounded token page for a page-slice source and stores
     * it in the local cache. The token (not a page number) selects the page;
     * stale tokens fail with `StalePageToken` instead of being reused.
     */
    suspend fun getTopicCommentsPage(
        sourceId: String,
        topicId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        request: PageRequest,
    ): Result<Page<Comment>> = Result.failure(
        UnsupportedOperationException("Topic repository does not expose token comment pages"),
    )

    /**
     * 更新帖子最后已读的回复ID
     *
     * @param sourceId 来源ID
     * @param threadId 帖子ID
     * @param replyId 回复ID
     */
    suspend fun updateTopicLastReadCommentId(sourceId: String, threadId: String, replyId: String)
}
