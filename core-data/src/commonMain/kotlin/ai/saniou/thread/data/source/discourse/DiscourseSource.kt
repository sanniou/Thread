package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.cache.SourceCache
import ai.saniou.thread.data.mapper.flatten
import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.data.mapper.toDomainTree
import ai.saniou.thread.data.mapper.toEntity
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseSearchPost
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseTopic
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUser
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseUserAction
import ai.saniou.thread.data.source.discourse.remote.dto.extractDiscourseImages
import ai.saniou.thread.data.source.discourse.remote.dto.resolveDiscourseUrl
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainComment
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainTopic
import ai.saniou.thread.data.source.discourse.remote.dto.toDomainWindow
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.FeedCapabilities
import ai.saniou.thread.domain.model.forum.FeedFilter
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.MentionCheck
import ai.saniou.thread.domain.model.user.LoginField
import ai.saniou.thread.domain.model.user.LoginStrategy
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
    override val capabilities: SourceCapabilities = discourseSourceCapabilities
    private val baseUrl: String = connection.baseUrl.trimEnd('/')
    override fun topicUrl(topicId: String): String = "$baseUrl/t/$topicId"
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

    override suspend fun getChannelTopics(
        channelId: String,
        cursor: String?,
        isTimeline: Boolean,
    ): Result<PagedResult<Topic>> {
        val page = cursor?.toIntOrNull() ?: 0
        return try {
            val result = if (channelId == "0" || channelId == "latest") {
                api.getLatestTopics(page)
            } else {
                api.getCategoryTopics(channelId, page)
            }

            when (result) {
                is SaniouResult.Success -> {
                    val usersMap = result.data.users.associateBy { it.id }
                    val categoryNames = cache.getChannels(id).associate { it.id to it.name }
                    val topics = result.data.topicList.topics.map { topic ->
                        topic.toDomainTopic(usersMap, id, name, baseUrl, categoryNames)
                    }
                    val nextCursor = if (topics.isNotEmpty()) (page + 1).toString() else null
                    val prevCursor = if (page > 0) (page - 1).toString() else null
                    Result.success(PagedResult(topics, prevCursor, nextCursor))
                }

                is SaniouResult.Error -> Result.failure(result.ex)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getFeedPage(cursor: String?): Result<PagedResult<Topic>> =
        feedConnector.getFeedPage(FeedRequest(page = cursor?.toIntOrNull() ?: 0))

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
            val nextCursor = if (comments.isNotEmpty()) (page + 1).toString() else null
            val prevCursor = if (page > 1) (page - 1).toString() else null
            Result.success(PagedResult(comments, prevCursor, nextCursor))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> {
        return try {
            val topic = api.getTopic(threadId, page = page, postNumber = page.takeIf { it > 1 })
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

    override suspend fun searchTags(query: String, limit: Int?): Result<List<String>> =
        discourseCall { api.searchTags(query = query, limit = limit) }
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
    content = cooked.ifBlank { blurb },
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
    commentCount = 0,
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
    supportsServerBookmarks = true,
    supportsServerDrafts = true,
    supportsPostActions = true,
    supportsUploadLookup = true,
    supportsUserProfile = true,
    supportsUserActionFilters = true,
    supportsUserBadges = true,
    supportsBadgeCatalog = true,
    supportsFollowLists = true,
    supportsInvites = true,
    supportsChat = true,
    supportsPrivateMessages = true,
    supportsPollCreation = true,
    supportsPollVoting = true,
    supportsPostReactions = true,
    supportsAcceptedAnswer = true,
    hasPoll = true,
)
