package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** One visited forum: the real visit row plus the cached channel name. */
data class ChannelVisitEntry(
    val sourceId: String,
    val channelId: String,
    val name: String,
    val visitedAt: Long,
)

/**
 * 板块相关的仓库接口，定义了板块数据的契约
 */
interface ChannelRepository {

    /**
     * 从指定的信息源获取板块列表
     * @param sourceId 信息源ID
     */
    fun getChannels(sourceId: String): Flow<List<Channel>>

    /** Most recently opened channels for fast, source-local navigation. */
    fun getRecentChannels(sourceId: String, limit: Long = 5): Flow<List<Channel>>

    /**
     * Most recently opened channels across every source (论坛浏览记录).
     *
     * The History surface is cross-source, so its chip row needs the visit rows
     * themselves, not one source's channel list. A host that has no visit table
     * returns an empty list — never a fabricated forum.
     */
    fun getRecentChannelVisits(limit: Long = 8): Flow<List<ChannelVisitEntry>> = flowOf(emptyList())

    /**
     * Records one channel visit (论坛浏览记录).
     *
     * The default is a no-op so a repository that cannot persist visits says so by
     * not showing the chip row, instead of the surface inventing a recent list.
     */
    suspend fun recordChannelVisit(sourceId: String, channelId: String, visitedAt: Long) = Unit

    /**
     * 刷新板块列表
     * @param sourceId 信息源ID
     */
    suspend fun fetchChannels(sourceId: String, forceRefresh: Boolean = false): Result<Unit>

    /**
     * 获取板块下的帖子分页数据
     *
     * @param channelId 板块ID
     * @param isTimeline 是否为时间线模式
     * @param initialPage 初始页码
     * @return 包含帖子分页数据的 Flow
     */
    fun getChannelTopicsPaging(
        sourceId: String,
        channelId: String,
        isTimeline: Boolean,
        initialPage: Int = 1
    ): Flow<PagingData<Topic>>

    /**
     * 获取板块名称
     *
     * @param sourceId 来源ID
     * @param channelId 板块ID
     * @return 包含板块名称的 Flow, 如果找不到则为 null
     */
    fun getChannelName(sourceId: String, channelId: String): Flow<String?>

    /**
     * 获取板块详情
     *
     * @param sourceId 来源ID
     * @param channelId 板块ID
     * @return 包含板块详情的 Flow
     */
    fun getChannelDetail(sourceId: String, channelId: String): Flow<Channel?>

    /**
     * 保存最后打开的板块
     * @param channel 要保存的板块，如果为null则清除记录
     */
    suspend fun saveLastOpenedChannel(channel: Channel?)

    /**
     * 获取最后打开的板块
     * @return 最后打开的板块，如果不存在则为null
     */
    suspend fun getLastOpenedChannel(): Channel?

    /**
     * 设置板块的降级模式 (Fallback Mode)
     * 当开启时，PagingSource 将忽略 `receiveDate` 过滤，显示所有历史数据。
     * 这通常在网络加载失败后由用户手动触发。
     *
     * @param sourceId 来源ID
     * @param channelId 板块ID
     * @param enabled 是否开启降级模式
     */
    suspend fun setFallbackMode(sourceId: String, channelId: String, enabled: Boolean)
}
