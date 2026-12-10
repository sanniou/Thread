package ai.saniou.thread.domain.repository

import ai.saniou.thread.domain.model.FeedType
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.source.TrendSource
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first

/**
 * 信息源的标准接口，所有论坛型 Connector 都通过它进入运行目录。
 */
interface Source {
    /**
     * 来源的唯一标识，如 "nmb", "nga"
     */
    val id: String

    /**
     * 来源的显示名称，如 "A岛", "NGA"
     */
    val name: String

    /**
     * 是否已初始化
     */
    val isInitialized: Flow<Boolean>

    /**
     * 功能能力标志
     */
    val capabilities: SourceCapabilities get() = SourceCapabilities()

    /**
     * 获取登录策略
     */
    val loginStrategy: LoginStrategy

    /**
     * 观察所有板块
     */
    fun observeChannels(): Flow<List<Channel>>

    /**
     * 刷新板块数据
     */
    suspend fun fetchChannels(): Result<Unit>

    /**
     * 获取板块下的帖子列表（分页）
     * 配合 RemoteMediator 使用
     *
     * @param cursor 分页游标。对于 Keyset Paging，这是序列化后的 Key。
     *               如果为 null，表示第一页。
     */
    suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> = Result.failure(
        UnsupportedOperationException("$name does not expose channel topics")
    )

    suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic>

    /**
     * 远程分页拉取帖内图片流（贴吧 picpage 等）。默认不支持。
     */
    suspend fun fetchTopicImagePage(
        threadId: String,
        channelId: String,
        channelName: String,
        picId: String = "",
        picIndex: String = "1",
        seeLz: Boolean = false,
        forward: Boolean = true,
        batchSize: Int = 10,
    ): Result<List<Image>> = Result.failure(
        UnsupportedOperationException("$name does not expose topic image stream")
    )

    /**
     * Loads a connector-neutral feed page by a **legacy opaque cursor**. Connectors may override
     * this when their feed does not map to a channel, while channel-based sources get a useful
     * common implementation.
     *
     * This is the `PagedResult` contract the legacy Pager/UI still uses. Token-based callers use
     * [getFeedPage] instead; the two are separate methods on purpose, because the cursor path
     * returns a raw connector cursor and the token path returns an adapter-owned [Page].
     */
    suspend fun getFeedPageByCursor(cursor: String?): Result<PagedResult<Topic>> {
        val channel = resolveFeedChannel().getOrElse { return Result.failure(it) }
        return getChannelTopics(
            channelId = channel.id,
            cursor = cursor,
            isTimeline = channel.tag == "timeline",
        )
    }

    /** Resolves the channel a source without a dedicated feed endpoint treats as its feed. */
    private suspend fun resolveFeedChannel(): Result<Channel> {
        if (!capabilities.supportsFeedAggregation) {
            return Result.failure(UnsupportedOperationException("$name does not expose an aggregate feed"))
        }

        val cachedChannels = observeChannels().first()
        val channels = if (cachedChannels.isNotEmpty()) {
            cachedChannels
        } else {
            fetchChannels().getOrElse { return Result.failure(it) }
            observeChannels().first()
        }

        val candidates = channels.flattenChannels()
        return Result.success(
            candidates.firstOrNull { it.tag == "timeline" }
                ?: candidates.firstOrNull { it.id == "latest" }
                ?: candidates.firstOrNull()
                ?: return Result.failure(IllegalStateException("$name has no feed channel")),
        )
    }

    /** Maps the unified one-based timeline page to a connector cursor. */
    fun getFeedCursor(page: Int): String? = if (page <= 1) null else page.toString()

    /** Public URL for a topic, if the connector has one. */
    fun topicUrl(topicId: String): String = ""

    /**
     * 站点的公开根地址（无尾斜杠），没有公开网页的源保持空串。
     *
     * 需要它的只有"把链接交给系统浏览器"这类动作（应用广场的 `/apps/{id}`）：猜一个
     * 主机名会把用户送到错误的站点，所以由源自己声明，缺省就是"没有"。
     */
    val publicBaseUrl: String get() = ""

    /**
     * The site's own account-preferences page for [username], when it has one.
     *
     * Discourse exposes `/u/{username}/preferences/account`, which is the only profile
     * writer it supports (there is no `updateProfile` on its connector). The host opens
     * this in the existing in-app WebView instead of showing a native edit sheet that
     * could only fail. Sources without such a page return null.
     */
    fun profilePreferencesUrl(username: String): String? = null

    /**
     * 获取板块详情
     */
    fun getChannel(channelId: String): Flow<Channel?>

    /**
     * The associated TrendSource, if this source provides trend functionality.
     * This will be null for sources that do not support trends.
     */
    val trendSource: TrendSource? get() = null

    /**
     * 获取 Feed 流（分页）
     */
    fun getFeedFlow(feedType: FeedType): Flow<PagingData<Topic>> = emptyFlow()

    // ---------------------------------------------------------------------------------------------
    // Token paging (paging contract, Wave 2)
    //
    // These methods return a bounded [Page] whose `next`/`previous` are opaque `PageToken`s owned
    // by the source adapter. Page bases (zero/one) never leave the adapter: a caller stores tokens
    // verbatim. The legacy `PagedResult` methods above stay the contract for the legacy UI.
    //
    // Defaults fail honestly: a token can only be produced by the adapter that owns the native
    // page base, so the domain interface cannot fabricate one for a source that has not adopted
    // the contract yet.
    // ---------------------------------------------------------------------------------------------

    /**
     * 板块帖子的一页（令牌分页）。
     *
     * 适配器按自身 native 页码基准换算；`request.limit` 必须等于该 surface 声明的页大小，
     * 否则拒绝而不是静默返回另一种大小的页。
     */
    suspend fun getChannelTopicsPage(
        channelId: String,
        request: PageRequest,
        isTimeline: Boolean = false,
    ): Result<Page<Topic>> = Result.failure(
        UnsupportedOperationException("$name does not expose token-based channel paging")
    )

    /** 帖子回复的一页（令牌分页），`poOnly`/`reverse` 参与查询指纹。 */
    suspend fun getTopicCommentsPage(
        threadId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        request: PageRequest,
    ): Result<Page<Comment>> = Result.failure(
        UnsupportedOperationException("$name does not expose token-based comment paging")
    )

    /**
     * 该 source 实例为某个 surface 声明的分页档案；null 表示它没有接入令牌分页。
     * 页大小/页码基准由适配器拥有，surface 只读取声明的 `pageSize` 来构造请求。
     */
    fun pagingProfile(surface: String): PagingProfile? = null

    /**
     * 聚合 Feed 的一页（令牌分页）。拥有真实 feed 端点的 source 覆盖它；
     * 只有板块流的 source 默认把 feed 落到自己的 timeline/latest 板块。
     *
     * [feedRequest] 参与令牌指纹：筛选/排序变化后旧令牌必须过期，不能复用。
     *
     * 这是令牌分页的入口；返回 `PagedResult` 的游标版本是 [getFeedPageByCursor]。
     */
    suspend fun getFeedPage(
        request: PageRequest,
        feedRequest: FeedRequest,
    ): Result<Page<Topic>> {
        val channel = resolveFeedChannel().getOrElse { return Result.failure(it) }
        return getChannelTopicsPage(
            channelId = channel.id,
            request = request,
            isTimeline = channel.tag == "timeline",
        )
    }

    /** 搜索话题的一页（令牌分页）。`query`/`typeFilter` 参与查询指纹。 */
    suspend fun getSearchPage(
        query: String,
        typeFilter: SearchTypeFilter?,
        request: PageRequest,
    ): Result<Page<Topic>> = Result.failure(
        UnsupportedOperationException("$name does not expose token-based search paging")
    )

    /**
     * 跳页 / 跳楼。适配器把 [JumpRequest] 解析成 native 请求并返回落地页，
     * 真实精度由 source 声明的 [ai.saniou.thread.domain.paging.JumpCapability] 决定，
     * 适配器不得宣称比声明更精确。
     *
     * 默认诚实失败：没有跳页能力的 surface 不提供该操作。
     */
    suspend fun jump(
        threadId: String,
        request: JumpRequest,
        isPoOnly: Boolean = false,
    ): Result<Page<Comment>> = Result.failure(
        UnsupportedOperationException("$name does not expose topic jumping")
    )
}

private fun List<Channel>.flattenChannels(): List<Channel> = flatMap { channel ->
    listOf(channel) + channel.children.flattenChannels()
}
