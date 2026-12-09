package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.FeedFilter
import kotlinx.coroutines.flow.Flow


/**
 * 信息流仓库接口，定义了领域层需要的数据操作
 */
interface SourceRepository {
    /**
     * 获取聚合的信息流
     * @param page 页码
     */
    suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>? = null,
    ): Result<AggregatedFeedPage>

    /**
     * 同一聚合流，但按来源自己声明的 [FeedFilter] 读取（首页「热门」）。
     *
     * 只有 `capabilities.feed.supports(filter)` 为 true 的来源参与：
     * 未声明该筛选的来源被**跳过**而不是当成失败——它确实没有热门流，
     * 而一个被编造出来的热门列表比空列表更糟。所有来源都未声明时返回空页，
     * 由页面给出诚实的空状态。
     *
     * 默认诚实失败：没有接入令牌 feed 的仓库不得假装能筛选。
     */
    suspend fun getAggregatedFeedFiltered(
        page: Int,
        filter: FeedFilter,
        sourceIds: Set<String>? = null,
    ): Result<AggregatedFeedPage> = Result.failure(
        UnsupportedOperationException("该 SourceRepository 实现未提供筛选聚合读取"),
    )

    /**
     * 获取所有可用的信息源
     */
    fun getAvailableSources(): List<Source>

    fun observeAvailableSources(): Flow<List<Source>>

    /**
     * 获取指定 ID 的 Source
     */
    fun getSource(sourceId: String): Source?
}
