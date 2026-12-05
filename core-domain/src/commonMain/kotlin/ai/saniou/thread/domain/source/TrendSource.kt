package ai.saniou.thread.domain.source

import ai.saniou.thread.domain.model.TrendItem
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.TrendTab

/**
 * 一页趋势数据 + 该页由 source 自己给出的下一页游标。
 *
 * 游标对 source 私有、对调用方不透明：Tieba 关注流的是服务端下发的
 * `(pageTag, requestUnix)` 对，热议/话题没有下一页，推荐流是页码。
 * 调用方只负责把 [nextCursor] 原样带回下一次 [TrendSource.fetchTrendData]，
 * 不得解析或递增它。
 *
 * @property items 本页条目
 * @property nextCursor 下一页游标；`null` 表示 source 没有给出新游标
 *   （调用方按自己的旧规则推导），并不等同于"没有下一页"——
 *   是否结束由 [TrendSource.trendDataEnded] 回答。
 */
data class TrendFetchResult(
    val items: List<TrendItem>,
    val nextCursor: String? = null,
)

interface TrendSource {
    /**
     * The unique identifier for the source (e.g., "nmb", "tieba").
     * This should match the parent Source's ID.
     */
    val id: String

    /**
     * The display name for the source (e.g., "A岛", "贴吧").
     */
    val name: String

    /**
     * Returns a list of supported trend tabs for this source.
     * This will be called to dynamically build the UI.
     */
    fun getTrendTabs(): List<TrendTab>

    /**
     * Fetches trend data for a given tab and cursor.
     * This is used by the RemoteMediator to fetch data from the network.
     *
     * @param cursor 上一次响应给出的游标（首次为 null）。
     *               游标含义由 source 拥有：页码、时间戳或不透明的服务端 token。
     */
    suspend fun fetchTrendData(
        tab: TrendTab,
        params: TrendParams,
        cursor: String?,
    ): Result<List<TrendItem>>

    /**
     * 带游标的一页趋势数据。默认实现把 [fetchTrendData] 的条目包成“没有新游标”的结果，
     * 所以只有真正拥有服务端游标的 source（Tieba 关注流）才需要覆盖它。
     *
     * @param cursor 上一次响应给出的 [TrendFetchResult.nextCursor]（首次为 null）。
     */
    suspend fun fetchTrendPage(
        tab: TrendTab,
        params: TrendParams,
        cursor: String?,
    ): Result<TrendFetchResult> = fetchTrendData(tab, params, cursor).fold(
        onSuccess = { Result.success(TrendFetchResult(items = it)) },
        onFailure = { Result.failure(it) },
    )

    fun trendDataEnded(tab: TrendTab, params: TrendParams, trends: List<TrendItem>): Boolean
}
