package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.cache.SourceCache
import ai.saniou.thread.data.mapper.flatten
import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.data.mapper.toDomainTree
import ai.saniou.thread.data.mapper.toEntity
import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseLatestPostsResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseSearchPost
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopic
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopicDetailResponse
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUser
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserAction
import ai.saniou.thread.data.source.discourse.remote.dto.extractDiscourseImages
import ai.saniou.thread.data.source.discourse.remote.dto.resolveDiscourseUrl
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainComment
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainTopic
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainWindow
import ai.saniou.thread.data.source.store.isLinuxDoForumBase
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SearchCapabilities
import ai.saniou.thread.domain.model.ComposerMarkup
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.forum.TopicWindow
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.MentionCheck
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSort
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.network.HttpStatusException
import ai.saniou.thread.domain.model.user.LoginField
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.paging.threadPagingConfig
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.domain.source.FeedConnector
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.domain.source.UserContentConnector
import ai.saniou.thread.network.SaniouResult
import androidx.paging.Pager
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Instant

class DiscourseSource(
    private val api: DiscourseApi,
    private val cache: SourceCache,
    private val db: Database,
    private val settingsRepository: SettingsRepository,
    private val feedConnector: FeedConnector,
    connection: DiscourseConnectionConfig,
) : Source, ForumSearchConnector, UserContentConnector {
    override val id: String = connection.sourceId
    override val sourceId: String = id
    override val name: String = connection.displayName
    override val capabilities: SourceCapabilities = discourseCapabilitiesFor(connection.baseUrl)
    private val baseUrl: String = connection.baseUrl.trimEnd('/')
    private val pagingFamily: PagingFamily = PagingFamily.of(id, connection.sourceType)

    override fun pagingProfile(surface: String): PagingProfile = pagingFamily.profile(surface)
    override fun topicUrl(topicId: String): String = "$baseUrl/t/$topicId"
    override val publicBaseUrl: String get() = baseUrl
    override fun getFeedCursor(page: Int): String? = if (page <= 1) null else (page - 1).toString()

    override val isInitialized: Flow<Boolean> =
        settingsRepository.observeValue<Boolean>("${id}_initialized")
            .map { it == true }

    override val loginStrategy: LoginStrategy = LoginStrategy.Api(
        title = "Discourse API 登录",
        description = "输入 User API Key；测试凭据仍作为默认值保留，可在这里随时覆盖。",
        fields = listOf(
            LoginField("apiKey", "User API Key", "粘贴 Discourse User API Key", isMultiline = true),
            LoginField("alias", "账号备注", "例如：Linux.do 测试账号", isRequired = false),
        ),
    )

    override fun observeChannels(): Flow<List<Channel>> {
        return cache.observeChannels(id).map { forums ->
            if (forums.isNotEmpty()) {
                buildChannelTree(forums.map { it.toDomain(db.channelQueries) })
            } else {
                emptyList()
            }
        }
    }

    override suspend fun fetchChannels(): Result<Unit> {
        return try {
            when (val response = api.getCategories()) {
                is SaniouResult.Success -> {
                    val forums = response.data.categoryList.categories.map { it.toDomainTree(id, name) }
                    val flatForums = forums.flatMap { it.flatten() }
                    cache.saveChannels(flatForums.map { it.toEntity() })
                    settingsRepository.saveValue("${id}_initialized", true)
                    Result.success(Unit)
                }

                is SaniouResult.Error -> Result.failure(response.ex)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildChannelTree(flatChannels: List<Channel>): List<Channel> {
        val channelMap = flatChannels.associateBy { it.id }
        val rootChannels = mutableListOf<Channel>()
        val childrenMap = mutableMapOf<String, MutableList<Channel>>()

        flatChannels.forEach { channel ->
            val parentId = channel.parentId
            if (parentId == null || !channelMap.containsKey(parentId)) {
                rootChannels.add(channel)
            } else {
                childrenMap.getOrPut(parentId) { mutableListOf() }.add(channel)
            }
        }

        fun buildTree(channel: Channel): Channel {
            val children =
                childrenMap[channel.id]?.map { buildTree(it) }?.sortedBy { it.sort } ?: emptyList()
            return channel.copy(children = children)
        }

        return rootChannels.map {
            buildTree(it.copy(groupName = name))
        }.sortedBy { it.sort }
    }

    /**
     * 一页令牌。指纹必须限定到 surface 实例（channel / thread / 搜索词 / po / reverse），
     * 否则 `channel A` 的令牌会被 `channel B` 当成自己的页码接受。
     */
    private fun pageTokens(
        surface: String,
        request: PageRequest,
        vararg scope: Pair<String, Any?>,
    ): NumberedPageTokens =
        NumberedPageTokens(pagingFamily, surface, pagingQueryFingerprint(request, *scope))

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> {
        val page = cursor?.toIntOrNull() ?: 0
        return try {
            val response = fetchChannelTopics(channelId, page)
            val topics = mapChannelTopics(response)
            // 满页不是"还有更多"的证据：只有服务端给出 `more_topics_url` 才续页。
            // 这条规则在 v2 的 getChannelTopicsPage 里已经成立，旧 Pager 路径必须一致，
            // 否则同一份数据在两条路径上会给出不同的续页结论。
            val nextCursor =
                if (topics.isNotEmpty() && response.topicList.moreTopicsUrl != null) {
                    (page + 1).toString()
                } else {
                    null
                }
            val prevCursor = if (page > 0) (page - 1).toString() else null
            Result.success(PagedResult(topics, prevCursor, nextCursor))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getChannelTopicsPage(
        channelId: String,
        request: PageRequest,
        isTimeline: Boolean,
    ): Result<Page<Topic>> = runCatching {
        // 板块 / 最新流的 native page 是零基，页码基准只在适配器里换算。
        val tokens = pageTokens(PagingSurfaces.CHANNEL, request, "channel" to channelId)
        val page = tokens.nativePageOf(request)
        val response = fetchChannelTopics(channelId, page)
        val topics = mapChannelTopics(response)
        // Discourse 用 `more_topics_url` 明确表示还有下一页；满页本身不是证据。
        val hasMore = topics.isNotEmpty() && response.topicList.moreTopicsUrl != null
        tokens.page(topics, page, hasMore)
    }

    /** 取一页板块话题（Discourse 的 latest 或分类 page 参数都是零基）。 */
    private suspend fun fetchChannelTopics(
        channelId: String,
        page: Int,
    ): DiscourseLatestPostsResponse =
        if (channelId == "0" || channelId == "latest") {
            api.getLatestTopics(page.takeIf { it > 0 }).dataOrThrow()
        } else {
            api.getCategoryTopics(channelId, page.takeIf { it > 0 }).dataOrThrow()
        }

    private suspend fun mapChannelTopics(response: DiscourseLatestPostsResponse): List<Topic> {
        val usersMap = response.users.associateBy { it.id }
        val categoryNames = cache.getChannels(id).associate { it.id to it.name }
        return response.topicList.topics.map { topic ->
            topic.toDomainTopic(usersMap, id, name, baseUrl, categoryNames)
        }
    }

    override suspend fun getFeedPage(cursor: String?): Result<PagedResult<Topic>> =
        feedConnector.getFeedPage(FeedRequest(page = cursor?.toIntOrNull() ?: 0))

    override suspend fun getFeedPageV2(
        request: PageRequest,
        feedRequest: FeedRequest,
    ): Result<Page<Topic>> = runCatching {
        val tokens = pageTokens(
            PagingSurfaces.FEED,
            request,
            "filter" to feedRequest.filter.name,
            "order" to feedRequest.order,
            "ascending" to feedRequest.ascending,
            "period" to feedRequest.period,
            "tags" to feedRequest.tags,
            "category" to feedRequest.categoryId,
        )
        val page = tokens.nativePageOf(request)
        val result = feedConnector.getFeedPage(feedRequest.copy(page = page)).getOrThrow()
        // DiscourseFeedConnector 只在 `topic_list.more_topics_url` 存在时给出 nextCursor，
        // 所以 nextCursor 就是 source 的明确“还有更多”信号。
        tokens.page(result.data, page, hasMore = result.nextCursor != null)
    }

    override suspend fun getTopicComments(
        threadId: String,
        cursor: String?,
        isPoOnly: Boolean,
        isReverse: Boolean,
    ): Result<PagedResult<Comment>> {
        val page = cursor?.toIntOrNull() ?: 1
        return try {
            val topic = api.getTopic(threadId, page = page).dataOrThrow()
            val window = topic.toDomainWindow(id, name, baseUrl)
            val authorId = window.posts.firstOrNull()?.author?.id
            val comments = window.posts
                .drop(1)
                .filter { !isPoOnly || it.author.id == authorId }
                .let { if (isReverse) it.reversed() else it }
            // 与 getTopicCommentsPage 同一口径：`posts_count` 是服务端声明的总条数
            // （含主帖），页数由它算出；`poOnly` 是客户端过滤，过滤后总数不成立，
            // 此时退回"满页才续页"的保守回退，绝不因为页面非空就伪造 next。
            // 页大小只由适配器自己的 profile 决定，绝不从"这一页拿到几条"反推：
            // 被过滤后的短页会被误读成最后一页。
            val pageSize = pagingFamily.profile(PagingSurfaces.COMMENTS).pageSize
            val pageCount = if (isPoOnly) null else totalPages(topic.postsCount, pageSize)
            val hasMore = pageCount?.let { page < it } ?: (comments.size >= pageSize)
            val nextCursor = if (hasMore) (page + 1).toString() else null
            val prevCursor = if (page > 1) (page - 1).toString() else null
            Result.success(PagedResult(comments, prevCursor, nextCursor))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getTopicCommentsPage(
        threadId: String,
        isPoOnly: Boolean,
        isReverse: Boolean,
        request: PageRequest,
    ): Result<Page<Comment>> = runCatching {
        val tokens = pageTokens(
            PagingSurfaces.COMMENTS,
            request,
            "thread" to threadId,
            "po" to isPoOnly,
            "reverse" to isReverse,
        )
        val page = tokens.nativePageOf(request)
        val topic = api.getTopic(threadId, page = page).dataOrThrow()
        val window = topic.toDomainWindow(id, name, baseUrl)
        val opAuthorId = opAuthorId(topic, window)
        val comments = window.posts
            .filter { it.floor != 1L }
            .filter { !isPoOnly || it.author.id == opAuthorId }
            .let { if (isReverse) it.reversed() else it }
        // `posts_count` 是服务端声明的总**条数**（包含主帖）：回复条数是它减 1，
        // 页数由适配器按自己的页大小算，满页的最后一页不会伪造 next。
        // `poOnly` 是客户端过滤（服务端不支持按楼主分页），过滤后条数不再等于
        // `posts_count`，所以此时不声称任何总数。
        val replyRows = (topic.postsCount - 1).coerceAtLeast(0)
        val pageCount = totalPages(topic.postsCount, tokens.pageSize)
        val hasMore = pageCount?.let { page < it } ?: (window.posts.size >= tokens.pageSize)
        tokens.page(
            items = comments,
            nativePage = page,
            hasMore = hasMore,
            // `Page.items` 不含主帖，总数也必须不含主帖，否则两个数字互相矛盾。
            totalItems = replyRows.takeIf { !isPoOnly && it > 0 }?.toLong(),
            // 页数是适配器从条数 + 自己的页大小推出来的（页大小不离开适配器）。
            totalPages = pageCount.takeIf { !isPoOnly },
        )
    }

    override suspend fun getSearchPage(
        query: String,
        typeFilter: SearchTypeFilter?,
        request: PageRequest,
    ): Result<Page<Topic>> = searchPageV2(
        query,
        SearchSpec(typeFilter = typeFilter),
        request,
    ).map { it.topics }

    /**
     * 带排序/过滤/模式的一页搜索（v2 搜索面板走这里）。
     *
     * Discourse 的排序与过滤都是**查询语法**而不是独立参数：
     * `order:latest|likes|views` 与 `@user`/`#category`/`tags:x`/`status:y`/`after:`/`before:`/
     * `in:title` 全部拼进 `q`（参考 `CFluxDo/lib/models/search_filter.dart:145-190`）。
     * `SearchMode.Semantic` 改发 `/discourse-ai/embeddings/semantic-search`，响应形状与
     * `/search.json` 相同，所以只有 URL 分支不同。
     *
     * `spec` 参与令牌指纹：换排序/过滤/模式后旧令牌过期，不能把“相关度第 2 页”当成
     * “最新第 2 页”的续页。
     */
    suspend fun searchPageV2(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<SearchHitPage> = runCatching {
        require(query.isNotBlank()) { "Search query must not be blank" }
        val tokens = pageTokens(
            PagingSurfaces.SEARCH,
            request,
            "keyword" to query,
            "type" to spec.typeFilter?.value,
            "sort" to spec.sort.name,
            "mode" to spec.mode.name,
            "filters" to spec.filters.fingerprint(),
        )
        val page = tokens.nativePageOf(request)
        val q = discourseSearchQuery(query, spec)
        val response = when (spec.mode) {
            SearchMode.Semantic -> {
                // 语义搜索只返回一页（无 `page` 参数）；只有第一页合法，续页明确失败。
                if (page > tokens.firstNativePage) {
                    throw UnsupportedOperationException("$name 的语义搜索不支持翻页")
                }
                api.semanticSearch(q).dataOrThrow()
            }
            SearchMode.Remote -> api.search(q, page, spec.typeFilter?.value).dataOrThrow()
            SearchMode.Local -> throw UnsupportedOperationException(
                "$name 没有本地搜索；本地模式由 GlobalSearchRepository 提供",
            )
        }
        // The same payload carries `users[]`, and `toDomainTopic` reads the author from it.
        // Passing an empty map made every result render `Anonymous` (author id `Unknown`),
        // and tapping it opened a user page that does not exist.
        val usersMap = response.users.associateBy { it.id }
        val topics = response.topics.map { it.toDomainTopic(usersMap, id, name, baseUrl) }
        // 搜索没有 total；`more_full_page_results` / `more_posts` 是服务端明确信号，
        // 两者都缺失时才退回“满页”这个保守回退。语义搜索没有这些信号，只有一页。
        val hasMore = if (spec.mode == SearchMode.Semantic) {
            false
        } else {
            response.moreFullPageResults
                ?: response.morePosts
                ?: (topics.size >= tokens.pageSize)
        }
        SearchHitPage(
            topics = tokens.page(topics, page, hasMore),
            posts = response.posts.map { it.toDomainComment(id, name, baseUrl) },
            users = response.users.map { it.toAuthor(baseUrl) },
            channels = response.categories.map { it.toChannel(name) },
            tags = response.tags.map { it.name }.filter(String::isNotBlank),
        )
    }

    /** 令牌分页的富搜索页（v2 搜索面板）：与 [getSearchPage] 同一条实现，但保留 posts/users/tags。 */
    override suspend fun searchPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<SearchHitPage> = searchPageV2(query, spec, request)

    override suspend fun jump(
        threadId: String,
        request: JumpRequest,
        isPoOnly: Boolean,
    ): Result<Page<Comment>> = runCatching {
        val capability = pagingFamily.jumpCapability(PagingSurfaces.TOPIC)
        if (capability.target != request.target ||
            capability.accuracy == JumpAccuracy.UNSUPPORTED
        ) {
            throw UnsupportedOperationException(
                "$name 只支持 ${capability.target} 跳转（声明精度：${capability.accuracy}）"
            )
        }
        val floor = request.value.toInt()
        val topic = api.getTopic(threadId, postNumber = floor).dataOrThrow()
        val window = topic.toDomainWindow(id, name, baseUrl)
        val opAuthorId = opAuthorId(topic, window)
        val comments = window.posts
            .filter { it.floor != 1L }
            .filter { !isPoOnly || it.author.id == opAuthorId }
        val pageSize = pagingFamily.profile(PagingSurfaces.TOPIC).pageSize
        // 精确跳楼由服务端解析楼层；返回的是围绕该楼的一页窗口，不是可续接的页码流。
        // `poOnly` 同理是客户端过滤，过滤后总数不再成立。
        val replyRows = (topic.postsCount - 1).coerceAtLeast(0)
        Page(
            items = comments,
            next = null,
            previous = null,
            hasMore = false,
            totalItems = replyRows.takeIf { !isPoOnly && it > 0 }?.toLong(),
            totalPages = totalPages(topic.postsCount, pageSize).takeIf { !isPoOnly },
            pageIndex = (floor - 1) / pageSize + 1,
        )
    }

    /**
     * 楼主的 author id：优先用服务端 `details.created_by`，否则退回第一页里 floor 1 的作者。
     * `poOnly` 依赖它过滤，所以两种来源都必须给出同一个 id 形状。
     */
    private fun opAuthorId(topic: DiscourseTopicDetailResponse, window: TopicWindow): String? =
        topic.details?.createdBy?.username
            ?: window.posts.firstOrNull { it.floor == 1L }?.author?.id

    private fun totalPages(postsCount: Int, pageSize: Int): Long? =
        postsCount.takeIf { it > 0 }?.let { ((it + pageSize - 1) / pageSize).toLong() }

    /**
     * Topic detail. Discourse's `TopicView#filter_posts` checks `post_number` first, so sending
     * both `page` and `post_number` returns the window around that floor instead of the requested
     * page. The caller's page is 1-based and means "this display page", which the topic endpoint
     * cannot address without a floor, so only `post_number` is ever sent (and only when asked).
     */
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> {
        return try {
            val topic = api.getTopic(threadId, postNumber = page.takeIf { it > 1 })
                .dataOrThrow()
            Result.success(topic.toDomainWindow(id, name, baseUrl).topic ?: error("Missing topic"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun getChannel(channelId: String): Flow<Channel?> {
        return cache.observeChannels(id).map { channels ->
            channels.firstOrNull { it.id == channelId }?.let { selected ->
                val children = channels.filter { it.parentId == selected.id }
                selected.toDomain(db.channelQueries).copy(children = children.map { it.toDomain(db.channelQueries) })
            }
        }
    }

    override fun searchTopics(query: String): Flow<PagingData<Topic>> = Pager(
        config = threadPagingConfig(DISCOURSE_PAGE_SIZE),
        pagingSourceFactory = {
            DiscourseCapabilityPagingSource { page ->
                api.search(query, page).dataOrThrow().topics.map { topic ->
                    topic.toDomainTopic(emptyMap(), id, name, baseUrl)
                }
            }
        },
    ).flow

    override fun searchComments(query: String): Flow<PagingData<Comment>> = Pager(
        config = threadPagingConfig(DISCOURSE_PAGE_SIZE),
        pagingSourceFactory = {
            DiscourseCapabilityPagingSource { page ->
                api.search(query, page).dataOrThrow().posts.map { it.toDomainComment(id, name, baseUrl) }
            }
        },
    ).flow

    override suspend fun search(request: ForumSearchRequest): Result<ForumSearchResult> =
        try {
            val response = api.search(
                query = request.query,
                page = request.page,
                typeFilter = request.typeFilter?.value,
            ).dataOrThrow()
            Result.success(
                ForumSearchResult(
                    query = request.query,
                    topics = response.topics.map { it.toDomainTopic(emptyMap(), id, name, baseUrl) },
                    posts = response.posts.map { it.toDomainComment(id, name, baseUrl) },
                    users = response.users.map { it.toAuthor(baseUrl) },
                    categories = response.categories.map { it.toChannel(name) },
                    tags = response.tags.map { it.name },
                    postCount = response.postsCount,
                    morePosts = response.morePosts ?: response.moreFullPageResults ?: false,
                ),
            )
        } catch (e: Exception) {
            Result.failure(e)
        }

    override fun searchUsers(query: String): Flow<PagingData<Author>> = Pager(
        config = threadPagingConfig(DISCOURSE_PAGE_SIZE),
        pagingSourceFactory = {
            DiscourseCapabilityPagingSource { page ->
                if (page > 1) {
                    emptyList()
                } else {
                    api.searchUsers(term = query, limit = DISCOURSE_PAGE_SIZE)
                        .dataOrThrow()
                        .users
                        .map { it.toAuthor(baseUrl) }
                }
            }
        },
    ).flow

    override suspend fun recentSearches(): Result<List<String>> =
        discourseCall { api.getRecentSearches() }.map { it.recentSearches }

    override suspend fun clearRecentSearches(): Result<Unit> =
        discourseCall { api.clearRecentSearches() }.map { }

    override suspend fun searchTags(
        query: String,
        limit: Int?,
        categoryId: Long?,
    ): Result<List<String>> =
        discourseCall { api.searchTags(query = query, limit = limit, categoryId = categoryId) }
            .map { response ->
                response.results
                    .map { result -> result.name.ifBlank { result.text.orEmpty() } }
                    .filter(String::isNotBlank)
            }

    override suspend fun checkMentions(names: List<String>): Result<MentionCheck> {
        if (names.isEmpty()) return Result.success(MentionCheck())
        return discourseCall { api.checkMentions(names) }.map { response ->
            MentionCheck(
                valid = response.valid,
                invalid = response.invalid,
                groups = response.groups,
            )
        }
    }

    /**
     * `discourse-ai` 语义搜索的真实探测。
     *
     * 插件可选：站点没装时 `/discourse-ai/embeddings/semantic-search` 404。只有一次真实
     * 请求成功才把 `semantic` 能力提升为 true，404/403 一律当作“不支持”，搜索页因此不会
     * 渲染一个按下去就报错的开关。探测结果缓存一次，避免每次打开搜索都发请求。
     */
    private var semanticProbe: Boolean? = null

    override suspend fun probeSemanticSearch(): Result<Boolean> {
        semanticProbe?.let { return Result.success(it) }
        return try {
            // `dataOrThrow` is what turns the transport result into the status exception the
            // probe classifies; without it a 404 would look like a successful call.
            api.semanticSearch(query = SEMANTIC_PROBE_QUERY).dataOrThrow()
            semanticProbe = true
            Result.success(true)
        } catch (e: HttpStatusException) {
            // 404/403/422 都意味着插件不可用；这是可预期的“没有这个能力”，不是故障。
            if (e.statusCode in SEMANTIC_PROBE_ABSENT_CODES) {
                semanticProbe = false
                Result.success(false)
            } else {
                Result.failure(e)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun getUserTopics(userId: String): Flow<PagingData<Topic>> = Pager(
        config = threadPagingConfig(DISCOURSE_PAGE_SIZE),
        pagingSourceFactory = {
            DiscourseCapabilityPagingSource { page ->
                api.getUserActions(
                    username = userId,
                    filter = USER_ACTION_TOPICS,
                    offset = (page - 1) * DISCOURSE_PAGE_SIZE,
                ).dataOrThrow().userActions.map { it.toDomainTopic(id, name, baseUrl) }
            }
        },
    ).flow

    override fun getUserComments(userId: String): Flow<PagingData<Comment>> = Pager(
        config = threadPagingConfig(DISCOURSE_PAGE_SIZE),
        pagingSourceFactory = {
            DiscourseCapabilityPagingSource { page ->
                api.getUserActions(
                    username = userId,
                    filter = USER_ACTION_POSTS,
                    offset = (page - 1) * DISCOURSE_PAGE_SIZE,
                ).dataOrThrow().userActions.map { it.toDomainComment(id, name, baseUrl) }
            }
        },
    ).flow
}

internal fun DiscourseTopic.toPost(
    usersMap: Map<Long, DiscourseUser>,
    sourceId: String,
    sourceName: String,
    sourceBaseUrl: String,
    categoryNames: Map<String, String> = emptyMap(),
): Topic = toDomainTopic(usersMap, sourceId, sourceName, sourceBaseUrl, categoryNames)

private fun DiscourseUser.toAuthor(baseUrl: String): Author = Author(
    id = username,
    name = name ?: username,
    avatar = avatarTemplate.replace("{size}", "80").resolveDiscourseUrl(baseUrl),
    sourceName = null,
)

private fun ai.saniou.thread.data.source.discourse.remote.dto.DiscourseSearchCategory.toChannel(
    sourceName: String,
): Channel =
    Channel(
        id = id.toString(),
        name = name,
        displayName = name,
        description = "",
        descriptionText = null,
        groupId = parentCategoryId?.toString() ?: "0",
        groupName = "",
        sourceName = sourceName,
        sort = null,
        topicCount = null,
        postCount = null,
        autoDelete = null,
        parentId = parentCategoryId?.toString(),
        color = color,
        textColor = textColor,
        slug = slug,
    )

private const val USER_ACTION_TOPICS = "4"
private const val USER_ACTION_POSTS = "5"

private suspend fun <T> SaniouResult<T>.dataOrThrow(): T = when (this) {
    is SaniouResult.Success -> data
    is SaniouResult.Error -> throw ex as? Exception ?: RuntimeException(ex.message, ex)
}

private fun DiscourseSearchPost.toDomainComment(
    sourceId: String,
    sourceName: String,
    sourceBaseUrl: String,
): Comment = Comment(
    id = id.toString(),
    sourceId = sourceId,
    topicId = topicId.toString(),
    author = Author(
        id = username,
        name = name ?: username,
        avatar = avatarTemplate.avatarUrl()?.resolveDiscourseUrl(sourceBaseUrl),
        sourceName = sourceName,
    ),
    createdAt = createdAt.parseInstant(),
    // `blurb` is the server's highlighted snippet (it carries
    // `<span class="search-highlight">` ranges); `cooked` is the whole post. A result row
    // wants the snippet, so blurb wins and cooked is only the fallback for a server that
    // sent no blurb at all.
    content = blurb.ifBlank { cooked },
    floor = postNumber.toLong(),
    replyToId = null,
    agreeCount = 0,
    disagreeCount = 0,
    subCommentCount = 0,
    authorLevel = 0,
    isPo = false,
    images = cooked.extractDiscourseImages(sourceBaseUrl),
    isAdmin = false,
    title = null,
    subCommentsPreview = emptyList(),
)

private fun DiscourseUserAction.toDomainTopic(
    sourceId: String,
    sourceName: String,
    sourceBaseUrl: String,
): Topic = Topic(
    id = topicId.toString(),
    channelId = "0",
    // The user-action payload carries no reply count; printing `0 回复` would invent one.
    commentCount = 0,
    commentCountKnown = false,
    images = excerpt.extractDiscourseImages(sourceBaseUrl),
    createdAt = createdAt.parseInstant(),
    title = title,
    content = excerpt,
    sourceName = sourceName,
    sourceId = sourceId,
    sourceUrl = "$sourceBaseUrl/t/$slug/$topicId",
    author = Author(
        id = username,
        name = name ?: username,
        avatar = avatarTemplate.avatarUrl()?.resolveDiscourseUrl(sourceBaseUrl),
        sourceName = sourceId,
    ),
    channelName = sourceName,
    isLocal = false,
    lastViewedCommentId = "",
    comments = emptyList(),
    summary = null,
    tags = emptyList(),
)

private fun DiscourseUserAction.toDomainComment(
    sourceId: String,
    sourceName: String,
    sourceBaseUrl: String,
): Comment = Comment(
    id = (postId ?: topicId).toString(),
    sourceId = sourceId,
    topicId = topicId.toString(),
    author = Author(
        id = username,
        name = name ?: username,
        avatar = avatarTemplate.avatarUrl()?.resolveDiscourseUrl(sourceBaseUrl),
        sourceName = sourceName,
    ),
    createdAt = createdAt.parseInstant(),
    content = excerpt,
    floor = postNumber.toLong(),
    replyToId = null,
    agreeCount = 0,
    disagreeCount = 0,
    subCommentCount = 0,
    authorLevel = 0,
    isPo = postNumber == 1,
    images = excerpt.extractDiscourseImages(sourceBaseUrl),
    isAdmin = false,
    title = title,
    subCommentsPreview = emptyList(),
)

private fun String.parseInstant(): Instant = runCatching { Instant.parse(this) }
    .getOrElse { Instant.fromEpochMilliseconds(0) }

private fun String.avatarUrl(): String? = takeIf { it.isNotBlank() }?.replace("{size}", "80")

/**
 * Capability bundle of the Discourse connector. Kept top-level so conformance tests can assert
 * that every advertised flag is backed by a registered connector without booting the source.
 */
internal val discourseSourceCapabilities = SourceCapabilities(
    supportsSearch = true,
    supportsTopicCreation = true,
    supportsReplies = true,
    supportsAttachments = true,
    // Discourse uploads every file through `POST uploads.json` and embeds one reference per
    // file, so the composer may attach several. The server has no public per-post count
    // limit; 10 is the client ceiling the connector enforces.
    supportsMultipleAttachments = true,
    maxAttachmentsPerPost = 10,
    // `POST /uploads.json` accepts video/audio and the post embeds each with its own marker
    // (`![name|video](upload://…)`); Tieba's uploader is image-only.
    supportsMediaAttachments = true,
    // `raw` is Markdown; the composer's formatting toolbar and block inserters emit it.
    composerMarkup = ComposerMarkup.Markdown,
    supportsUserContent = true,
    supportsLogin = true,
    commentPageSize = 20,
    supportsSearchSuggestions = true,
    feed = FeedCapabilities(
        filters = setOf(
            FeedFilter.LATEST,
            FeedFilter.NEW,
            FeedFilter.UNREAD,
            FeedFilter.UNSEEN,
            FeedFilter.HOT,
            FeedFilter.TOP,
        ),
        supportsSort = true,
        supportsPeriod = true,
        supportsTags = true,
        supportsCategories = true,
        supportsSubset = true,
    ),
    supportsTopicWindow = true,
    supportsTopicTracking = true,
    supportsNotifications = true,
    // Per-category subscription level: `POST /category/{id}/notifications` plus the
    // `notification_level` field the category payload already carries.
    supportsChannelNotifyLevel = true,
    supportsServerBookmarks = true,
    supportsBookmarks = true,
    supportsServerDrafts = true,
    supportsPostActions = true,
    supportsPostDeletion = true,
    supportsPostEditing = true,
    supportsUploadLookup = true,
    supportsUserProfile = true,
    supportsUserActionFilters = true,
    supportsUserBadges = true,
    supportsBadgeCatalog = true,
    supportsFollowLists = true,
    // Follow/unfollow is the discourse-follow plugin's own route (`PUT|DELETE /follow/{u}`).
    // It is advertised unconditionally because the plugin ships with every supported site
    // generation; a site without it answers 404 and the page shows that as a banner instead of
    // flipping the button. The payload's `can_follow` is the per-user second gate.
    supportsUserFollow = true,
    // The four extra activity slices are separate plugin endpoints; each flag gates exactly one
    // chip so a site missing one plugin keeps the others.
    supportsUserReactionHistory = true,
    supportsUserBoostHistory = true,
    supportsUserVoteHistory = true,
    supportsUserSolvedHistory = true,
    supportsPendingPosts = true,
    supportsInvites = true,
    supportsChat = true,
    supportsPrivateMessages = true,
    supportsPollCreation = true,
    supportsPollVoting = true,
    supportsPostReactions = true,
    supportsTopicVote = true,
    supportsAcceptedAnswer = true,
    hasPoll = true,
    supportsAssign = true,
    supportsPolicy = true,
    supportsNestedTree = true,
    supportsTopicSearch = true,
    // Core routes (`posts_controller#revisions`), present on every Discourse version; the
    // per-post `can_view_edit_history` flag is the second gate.
    supportsPostRevisions = true,
    // `discourse-ai` is optional: the capability says "this connector drives it", the request
    // itself reports a site without the plugin as 403/404.
    supportsTopicSummary = true,
    // MessageBus is core Discourse; desktop uses the same HTTP long-poll the web client does.
    supportsTopicLive = true,
    // `TopicView` filters (`summary`, `username_filters`, `filter_top_level_replies`) are the
    // core topic routes' own parameters.
    supportsTopicViewFilters = true,
    // `discourse-mini-app` 的应用广场。插件可选：站点没装时 `/mini-app-api` 路由族 不存在，
    // 连接器如实失败，能力位只声明"装了就能用"。
    supportsMiniApps = true,
    // `discourse-boosts` is optional: the site may not have the plugin, but this connector
    // drives it when installed. The reader additionally requires the post payload's
    // `can_boost`, so a plugin-enabled site with a disallowed post shows no entry point.
    supportsBoost = true,
    // `discourse-post-voting` drives the 问答 layout. Read counts come from the post payload;
    // the write side needs a signed-in user, which the connector's 403 surfaces verbatim.
    supportsPostVoting = true,
    // Discourse 的搜索能力：`/search.json` 分页（`page`、`type_filter`）、完整的查询语法
    // （`@user`、`#category`、`tags:`、`status:`、`after:`/`before:`、`in:title`）、
    // `order:` 排序、标签自动补全与 `composer/mentions` 校验。
    // `semantic = false`：`discourse-ai` 是可选插件，只能由真实探测提升（`probeSemanticSearch`）。
    // `local = false`：本地模式由 `search.local` 单独提供，不归某个 source 声明。
    search = SearchCapabilities(
        remote = true,
        local = false,
        semantic = false,
        sorts = setOf(SearchSort.Relevance, SearchSort.Latest, SearchSort.Likes, SearchSort.Views),
        defaultSort = SearchSort.Relevance,
        authorFilter = true,
        categoryFilter = true,
        tagFilter = true,
        statusFilter = true,
        dateRange = true,
        titleOnly = true,
        channelScope = true,
        userResults = true,
        channelResults = true,
        tagResults = true,
        tagAutocomplete = true,
        mentionValidation = true,
        inChannelSearch = false,
        pagedResults = true,
    ),
)

/**
 * Capability bundle for one running Discourse instance.
 *
 * 商城是 linux.do 自己的第三方站点（LD士多），不是 Discourse 的能力：同一个
 * `discourseSourceCapabilities` 被所有 Discourse 站点共用，所以 `supportsStore` 只能
 * 按实例的 host 派生。其它站点的能力位保持 false，组合根也不为它们注册商城连接器；
 * `SourceConformance` 仍然要求"声明了就要有连接器"，所以两份决定必须同时改。
 */
internal fun discourseCapabilitiesFor(forumBaseUrl: String?): SourceCapabilities =
    discourseSourceCapabilities.copy(supportsStore = isLinuxDoForumBase(forumBaseUrl))

/**
 * The probe query for `discourse-ai` semantic search.
 *
 * A fixed, non-empty term: the endpoint validates `q`, so an empty probe would 400 for a
 * reason unrelated to the plugin and could never distinguish "plugin absent" from "bad
 * request". The probe only reads success/failure, never the rows.
 */
private const val SEMANTIC_PROBE_QUERY = "search"

/**
 * Statuses that mean "the semantic-search plugin is not installed/enabled here".
 *
 * 404 is the plugin's absence; 403 is a site that installed it but gates it; 422 is a site
 * that answers the route but rejects the request shape. None of them is a transient failure,
 * so all three resolve the capability to false instead of surfacing an error.
 */
private val SEMANTIC_PROBE_ABSENT_CODES = setOf(403, 404, 422)

/**
 * The Discourse `q` value for one search spec.
 *
 * Discourse reads ordering and scoping as query tokens, not parameters: `order:` for the
 * sort and `@user`/`#category`/`tags:`/`status:`/`after:`/`before:`/`in:title` for the
 * filters (reference `CFluxDo/lib/models/search_filter.dart:145-190`). The tokens are
 * appended to the raw term so a reader can still type their own grammar by hand; a token
 * the source cannot honour is never produced because the panel only offers declared axes.
 */
internal fun discourseSearchQuery(query: String, spec: SearchSpec): String {
    val parts = mutableListOf(query.trim())
    spec.filters.discourseTokens()
        .takeIf(String::isNotBlank)
        ?.let { parts += it }
    // `Relevance` is Discourse's default ranking, so it stays implicit; every other sort is
    // an explicit `order:` token.
    spec.sort.discourseOrderToken()
        ?.let { parts += it }
    return parts.filter(String::isNotBlank).joinToString(" ")
}

/** `SearchSort` → Discourse `order:` token; `null` keeps the server's relevance ranking. */
internal fun SearchSort.discourseOrderToken(): String? = when (this) {
    SearchSort.Relevance -> null
    SearchSort.Latest -> "order:latest"
    SearchSort.Likes -> "order:likes"
    SearchSort.Views -> "order:views"
    // Discourse has no ascending-by-date order token, so "oldest first" is not offered.
    SearchSort.Oldest -> throw UnsupportedOperationException("Discourse 搜索不支持按最早排序")
}
