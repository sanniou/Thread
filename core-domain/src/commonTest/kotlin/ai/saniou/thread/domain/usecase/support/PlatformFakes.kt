package ai.saniou.thread.domain.usecase.support

import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionResult
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.bookmark.Bookmark
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.operations.DiagnosticExport
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.reader.Article
import ai.saniou.thread.domain.model.reader.ArticleFilterCounts
import ai.saniou.thread.domain.model.reader.ArticlePage
import ai.saniou.thread.domain.model.reader.ArticleWithSource
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ReaderImportReport
import ai.saniou.thread.domain.model.reader.ReaderRefreshReport
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.model.sync.UserDataExport
import ai.saniou.thread.domain.model.sync.UserDataImportReport
import ai.saniou.thread.domain.model.sync.WebDavConfig
import ai.saniou.thread.domain.model.workspace.RestorableContentReference
import ai.saniou.thread.domain.model.workspace.WorkspaceSession
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.refresh.RefreshCoordinator
import ai.saniou.thread.domain.refresh.RefreshPolicy
import ai.saniou.thread.domain.refresh.RefreshTaskState
import ai.saniou.thread.domain.repository.ActivityCenterRepository
import ai.saniou.thread.domain.repository.BookmarkRepository
import ai.saniou.thread.domain.repository.ChannelActionRepository
import ai.saniou.thread.domain.repository.ContentBlockRepository
import ai.saniou.thread.domain.repository.HistoryRepository
import ai.saniou.thread.domain.repository.LoginRepository
import ai.saniou.thread.domain.repository.OperationsRepository
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SubscriptionRepository
import ai.saniou.thread.domain.repository.SyncRepository
import ai.saniou.thread.domain.repository.TagRepository
import ai.saniou.thread.domain.repository.UserRelationRepository
import ai.saniou.thread.domain.repository.WorkspaceRestorationRepository
import ai.saniou.thread.domain.repository.WorkspaceSessionRepository
import ai.saniou.thread.domain.source.ForumDetailConnector
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.domain.source.LoginConnector
import ai.saniou.thread.domain.source.PostingConnector
import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.source.ReactionConnector
import ai.saniou.thread.domain.source.ReportConnector
import ai.saniou.thread.domain.source.SourceCatalog
import ai.saniou.thread.domain.source.SubCommentConnector
import ai.saniou.thread.domain.source.TopicHubConnector
import ai.saniou.thread.domain.source.UserContentConnector
import ai.saniou.thread.domain.source.UserRelationConnector
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.domain.model.user.LoginStrategy
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.reflect.KType

data class ArticlesQuery(
    val feedSourceId: String?,
    val query: String,
    val isRead: Boolean?,
    val isBookmarked: Boolean?,
)

class FakeReaderRepository : ReaderRepository {
    var feedSourcesFlow: Flow<List<FeedSource>> = flowOf(emptyList())
    var storedFeedSource: FeedSource? = null
    var articlesFlow: Flow<PagingData<Article>> = flowOf(PagingData.empty())
    var storedArticle: Article? = null
    var articleCountsFlow: Flow<Pair<Int, Int>> = flowOf(0 to 0)
    var refreshAllReport: ReaderRefreshReport = ReaderRefreshReport()
    var refreshResult: Result<Unit> = Result.success(Unit)
    var exportResult: Result<String> = Result.success("payload")
    var importResult: Result<ReaderImportReport> = Result.success(ReaderImportReport())

    val addedFeedSources = mutableListOf<FeedSource>()
    val updatedFeedSources = mutableListOf<FeedSource>()
    val deletedFeedSourceIds = mutableListOf<String>()
    val articlesQueries = mutableListOf<ArticlesQuery>()
    val getArticleCalls = mutableListOf<String>()
    val readCalls = mutableListOf<Pair<String, Boolean>>()
    val bookmarkedCalls = mutableListOf<Pair<String, Boolean>>()
    val articleCountsCalls = mutableListOf<String>()
    val refreshFeedCalls = mutableListOf<Pair<String, Boolean>>()
    var refreshAllCount = 0
    val exportFormats = mutableListOf<ReaderSubscriptionFormat>()
    val importCalls = mutableListOf<Pair<String, ReaderSubscriptionFormat>>()

    override fun getAllFeedSources(): Flow<List<FeedSource>> = feedSourcesFlow

    override suspend fun getFeedSource(id: String): FeedSource? = storedFeedSource

    override suspend fun addFeedSource(feedSource: FeedSource) {
        addedFeedSources += feedSource
    }

    override suspend fun updateFeedSource(feedSource: FeedSource) {
        updatedFeedSources += feedSource
    }

    override suspend fun deleteFeedSource(id: String) {
        deletedFeedSourceIds += id
    }

    override fun getArticlesPaging(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
    ): Flow<PagingData<Article>> {
        articlesQueries += ArticlesQuery(feedSourceId, query, isRead, isBookmarked)
        return articlesFlow
    }

    override suspend fun getArticle(id: String): Article? {
        getArticleCalls += id
        return storedArticle
    }

    override suspend fun markArticleAsRead(id: String, isRead: Boolean) {
        readCalls += id to isRead
    }

    override suspend fun markArticleAsBookmarked(id: String, isBookmarked: Boolean) {
        bookmarkedCalls += id to isBookmarked
    }

    override fun getArticleCounts(feedSourceId: String): Flow<Pair<Int, Int>> {
        articleCountsCalls += feedSourceId
        return articleCountsFlow
    }

    override suspend fun getRecentArticles(limit: Long, offset: Long): List<ArticleWithSource> = emptyList()

    override suspend fun getArticlesPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        limit: Int,
        offset: Long,
    ): ArticlePage = error("FakeReaderRepository does not implement paged article reads")

    override suspend fun getArticlesPage(
        feedSourceId: String?,
        query: String,
        isRead: Boolean?,
        isBookmarked: Boolean?,
        request: ai.saniou.thread.domain.paging.PageRequest,
    ): Result<ai.saniou.thread.domain.paging.Page<ai.saniou.thread.domain.model.reader.ArticleWithSource>> =
        error("FakeReaderRepository does not implement paged article reads")

    override suspend fun getArticleFilterCounts(
        feedSourceId: String?,
        query: String,
    ): ArticleFilterCounts = error("FakeReaderRepository does not implement filter counts")

    override suspend fun refreshAllFeeds(): ReaderRefreshReport {
        refreshAllCount += 1
        return refreshAllReport
    }

    override suspend fun refreshFeed(feedSourceId: String, forceRefresh: Boolean): Result<Unit> {
        refreshFeedCalls += feedSourceId to forceRefresh
        return refreshResult
    }

    override suspend fun exportSubscriptions(format: ReaderSubscriptionFormat): Result<String> {
        exportFormats += format
        return exportResult
    }

    override suspend fun importSubscriptions(
        payload: String,
        format: ReaderSubscriptionFormat,
    ): Result<ReaderImportReport> {
        importCalls += payload to format
        return importResult
    }
}

data class BookmarkQuery(val query: String?, val tags: List<String>?)

class FakeBookmarkPagingSource(
    private val items: List<Bookmark>,
) : PagingSource<Int, Bookmark>() {
    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, Bookmark> =
        LoadResult.Page(data = items, prevKey = null, nextKey = null)

    override fun getRefreshKey(state: PagingState<Int, Bookmark>): Int? = null
}

class FakeBookmarkRepository : BookmarkRepository {
    var items: List<Bookmark> = emptyList()
    var isBookmarkedFlow: Flow<Boolean> = flowOf(false)

    val queries = mutableListOf<BookmarkQuery>()
    val added = mutableListOf<Bookmark>()
    val removedIds = mutableListOf<String>()
    val isBookmarkedCalls = mutableListOf<String>()

    override fun getBookmarks(query: String?, tags: List<String>?): PagingSource<Int, Bookmark> {
        queries += BookmarkQuery(query, tags)
        return FakeBookmarkPagingSource(items)
    }

    override suspend fun addBookmark(bookmark: Bookmark) {
        added += bookmark
    }

    override suspend fun removeBookmark(id: String) {
        removedIds += id
    }

    override fun isBookmarked(id: String): Flow<Boolean> {
        isBookmarkedCalls += id
        return isBookmarkedFlow
    }
}

class FakeTagRepository : TagRepository {
    var tagsFlow: Flow<List<Tag>> = flowOf(emptyList())

    override fun getAllTags(): Flow<List<Tag>> = tagsFlow
}

class FakeHistoryRepository : HistoryRepository {
    var historyFlow: Flow<PagingData<HistoryItem>> = flowOf(PagingData.empty())
    val added = mutableListOf<HistoryItem>()
    val typeFilters = mutableListOf<String?>()

    override fun getHistory(typeFilter: String?): Flow<PagingData<HistoryItem>> {
        typeFilters += typeFilter
        return historyFlow
    }

    override fun observeRecent(limit: Int): Flow<List<HistoryItem>> = flowOf(emptyList())

    override suspend fun addToHistory(item: HistoryItem) {
        added += item
    }

    override suspend fun clearHistory() = Unit
}

class FakeOperationsRepository : OperationsRepository {
    var observeFlow: Flow<OperationsSnapshot> = flowOf(OperationsSnapshot())
    var export: DiagnosticExport = DiagnosticExport(
        payload = "{}",
        generatedAtEpochMillis = 0,
        sourceCount = 0,
    )

    val clearedSourceIds = mutableListOf<String>()
    var exportCount = 0

    override fun observe(): Flow<OperationsSnapshot> = observeFlow

    override suspend fun clearRefreshDiagnostic(sourceId: String) {
        clearedSourceIds += sourceId
    }

    override suspend fun exportDiagnostic(): DiagnosticExport {
        exportCount += 1
        return export
    }
}

class FakeActivityCenterRepository : ActivityCenterRepository {
    var observeFlow: Flow<ActivityCenterSnapshot> = flowOf(ActivityCenterSnapshot())
    var clearCount = 0

    override fun observe(): Flow<ActivityCenterSnapshot> = observeFlow

    override suspend fun clearCompletedActions() {
        clearCount += 1
    }
}

class FakeProductActionExecutor : ProductActionExecutor {
    override val runningConflictKeys: MutableStateFlow<Set<String>> = MutableStateFlow(emptySet())
    var result: Result<ProductActionResult> = Result.success(ProductActionResult(message = "ok"))
    val executed = mutableListOf<ProductActionRequest>()

    override suspend fun execute(request: ProductActionRequest): Result<ProductActionResult> {
        executed += request
        return result
    }
}

class FakeContentBlockRepository : ContentBlockRepository {
    var blocksFlow: Flow<List<ContentBlock>> = flowOf(emptyList())
    var keywordResult: ContentBlock = ContentBlock(type = ai.saniou.thread.domain.model.block.ContentBlockType.KEYWORD)
    var userResult: ContentBlock = ContentBlock(type = ai.saniou.thread.domain.model.block.ContentBlockType.USER)

    val keywordCalls = mutableListOf<List<String>>()
    val userCalls = mutableListOf<Pair<String?, String?>>()
    val removedIds = mutableListOf<Long>()

    override fun observeBlocks(): Flow<List<ContentBlock>> = blocksFlow

    override suspend fun getBlocks(): List<ContentBlock> = emptyList()

    override suspend fun addKeywordRule(
        keywords: List<String>,
        scope: ContentBlockScope,
    ): ContentBlock {
        keywordCalls += keywords
        return keywordResult
    }

    override suspend fun addUserRule(
        userId: String?,
        userName: String?,
        scope: ContentBlockScope,
    ): ContentBlock {
        userCalls += userId to userName
        return userResult
    }

    override suspend fun removeBlock(id: Long) {
        removedIds += id
    }

    override suspend fun clearBlocks() = Unit
}

class FakeSettingsRepository : SettingsRepository {
    val values = mutableMapOf<String, Any?>()
    val savedKeys = mutableListOf<String>()
    val readKeys = mutableListOf<String>()

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> saveValue(key: String, value: T?, type: KType) {
        values[key] = value
        savedKeys += key
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: KType): T? {
        readKeys += key
        return values[key] as T?
    }

    override fun <T : Any> observeValue(key: String, type: KType): Flow<T?> = flowOf(null)
}

class FakeSubscriptionRepository : SubscriptionRepository {
    var activeKey: String? = "key-1"
    var activeKeyFlow: Flow<String?> = flowOf("key-1")
    var feedFlow: Flow<PagingData<Topic>> = flowOf(PagingData.empty())
    var subscribedFlow: Flow<Boolean> = flowOf(false)
    var toggleResult: Result<String> = Result.success("ok")
    var hasLocal = false
    var randomId: String = "generated-id"

    val toggleCalls = mutableListOf<Triple<String, String, Boolean>>()
    val syncCalls = mutableListOf<String>()
    val addedKeys = mutableListOf<String>()

    override suspend fun getActiveSubscriptionKey(): String? = activeKey

    override fun observeActiveSubscriptionKey(): Flow<String?> = activeKeyFlow

    override fun getSubscriptionFeed(subscriptionKey: String): Flow<PagingData<Topic>> = feedFlow

    override suspend fun toggleSubscription(
        subscriptionKey: String,
        subscriptionId: String,
        isSubscribed: Boolean,
    ): Result<String> {
        toggleCalls += Triple(subscriptionKey, subscriptionId, isSubscribed)
        return toggleResult
    }

    override fun isSubscribed(subscriptionKey: String, postId: String): Flow<Boolean> = subscribedFlow

    override suspend fun syncLocalSubscriptions(subscriptionKey: String) {
        syncCalls += subscriptionKey
    }

    override suspend fun hasLocalSubscriptions(subscriptionKey: String): Boolean = hasLocal

    override fun getSubscriptionKeys(): Flow<List<String>> = flowOf(emptyList())

    override suspend fun addSubscriptionKey(key: String) {
        addedKeys += key
    }

    override suspend fun setActiveSubscriptionKey(key: String) {
        activeKey = key
    }

    override fun generateRandomSubscriptionId(): String = randomId
}

data class SocialRefreshCall(val sourceIds: Set<String>?, val direction: CursorDirection)
data class SocialInteractCall(
    val sourceId: String,
    val postId: String,
    val interaction: SocialInteraction,
    val enabled: Boolean,
)

class FakeSocialRepository : SocialRepository {
    var sourcesFlow: Flow<List<SocialSourceDescriptor>> = flowOf(emptyList())
    var timelineFlow: Flow<PagingData<SocialPost>> = flowOf(PagingData.empty())
    var post: SocialPost? = socialPost()
    var refreshReport: SocialRefreshReport = SocialRefreshReport()
    var interactResult: Result<SocialPost> = Result.success(socialPost())

    val upserted = mutableListOf<Pair<SocialSourceDescriptor, String?>>()
    val removedIds = mutableListOf<String>()
    val refreshCalls = mutableListOf<SocialRefreshCall>()
    val interactCalls = mutableListOf<SocialInteractCall>()
    val postCalls = mutableListOf<Pair<String, String>>()

    override fun observeSources(): Flow<List<SocialSourceDescriptor>> = sourcesFlow

    override suspend fun getSources(): List<SocialSourceDescriptor> = emptyList()

    override fun getTimeline(sourceIds: Set<String>?, query: String): Flow<PagingData<SocialPost>> = timelineFlow

    override suspend fun getCachedPosts(
        sourceIds: Set<String>?,
        limit: Long,
        offset: Long,
    ): List<SocialPost> = emptyList()

    override suspend fun getPost(sourceId: String, postId: String): SocialPost? {
        postCalls += sourceId to postId
        return post
    }

    override suspend fun upsertSource(descriptor: SocialSourceDescriptor, accessToken: String?) {
        upserted += descriptor to accessToken
    }

    override suspend fun removeSource(sourceId: String) {
        removedIds += sourceId
    }

    override suspend fun refresh(
        sourceIds: Set<String>?,
        direction: CursorDirection,
    ): SocialRefreshReport {
        refreshCalls += SocialRefreshCall(sourceIds, direction)
        return refreshReport
    }

    override suspend fun interact(
        sourceId: String,
        postId: String,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPost> {
        interactCalls += SocialInteractCall(sourceId, postId, interaction, enabled)
        return interactResult
    }
}

class FakeSyncRepository : SyncRepository {
    var exportResult: Result<UserDataExport> = Result.success(
        UserDataExport(
            payload = "{}",
            exportedAtEpochMillis = 0,
            summary = ai.saniou.thread.domain.model.sync.SyncContentSummary(
                sourceCount = 0,
                feedSourceCount = 0,
                bookmarkCount = 0,
                articleStateCount = 0,
                settingCount = 0,
            ),
        ),
    )
    var importResult: Result<UserDataImportReport> = Result.success(
        UserDataImportReport(
            importedAtEpochMillis = 0,
            summary = ai.saniou.thread.domain.model.sync.SyncContentSummary(
                sourceCount = 0,
                feedSourceCount = 0,
                bookmarkCount = 0,
                articleStateCount = 0,
                settingCount = 0,
            ),
            sourceIds = emptySet(),
            feedSourceIds = emptySet(),
        ),
    )
    var configFlow: Flow<WebDavConfig?> = flowOf(null)
    var backupResult: Result<UserDataExport> = exportResult
    var restoreResult: Result<UserDataImportReport> = importResult

    val importedPayloads = mutableListOf<String>()
    val savedConfigs = mutableListOf<WebDavConfig?>()
    var exportCount = 0
    var backupCount = 0
    var restoreCount = 0
    val backupForces = mutableListOf<Boolean>()

    override suspend fun exportUserData(): Result<UserDataExport> {
        exportCount += 1
        return exportResult
    }

    override suspend fun importUserData(payload: String): Result<UserDataImportReport> {
        importedPayloads += payload
        return importResult
    }

    override fun observeWebDavConfig(): Flow<WebDavConfig?> = configFlow

    override suspend fun saveWebDavConfig(config: WebDavConfig?) {
        savedConfigs += config
    }

    override suspend fun backupToWebDav(force: Boolean): Result<UserDataExport> {
        backupCount += 1
        backupForces += force
        return backupResult
    }

    override suspend fun restoreFromWebDav(): Result<UserDataImportReport> {
        restoreCount += 1
        return restoreResult
    }
}

class FakeWorkspaceSessionRepository : WorkspaceSessionRepository {
    var sessionFlow: Flow<WorkspaceSession> = flowOf(WorkspaceSession())
    var storedSession: WorkspaceSession = WorkspaceSession()
    val saved = mutableListOf<WorkspaceSession>()
    val transforms = mutableListOf<(WorkspaceSession) -> WorkspaceSession>()

    override fun observe(): Flow<WorkspaceSession> = sessionFlow

    override suspend fun get(): WorkspaceSession = storedSession

    override suspend fun save(session: WorkspaceSession) {
        saved += session
    }

    override suspend fun update(transform: (WorkspaceSession) -> WorkspaceSession) {
        transforms += transform
    }
}

class FakeWorkspaceRestorationRepository : WorkspaceRestorationRepository {
    var available = true
    val calls = mutableListOf<RestorableContentReference>()

    override suspend fun isAvailable(reference: RestorableContentReference): Boolean {
        calls += reference
        return available
    }
}

data class FollowCall(val sourceId: String, val userId: String)

class FakeUserRelationRepository : UserRelationRepository {
    var profileResult: Result<UserRelationProfile> = Result.success(
        UserRelationProfile(userId = "u1", name = "阿宅"),
    )
    var followResult: Result<String> = Result.success("ok")
    var unfollowResult: Result<String> = Result.success("ok")
    var updateResult: Result<String> = Result.success("ok")
    var portraitResult: Result<String> = Result.success("ok")

    val profileCalls = mutableListOf<Pair<String, String>>()
    val followCalls = mutableListOf<FollowCall>()
    val unfollowCalls = mutableListOf<FollowCall>()
    val updateCalls = mutableListOf<Pair<String, ProfileEditRequest>>()
    val portraitCalls = mutableListOf<PortraitCall>()

    override suspend fun getProfile(sourceId: String, userId: String): Result<UserRelationProfile> {
        profileCalls += sourceId to userId
        return profileResult
    }

    override suspend fun follow(sourceId: String, userId: String): Result<String> {
        followCalls += FollowCall(sourceId, userId)
        return followResult
    }

    override suspend fun unfollow(sourceId: String, userId: String): Result<String> {
        unfollowCalls += FollowCall(sourceId, userId)
        return unfollowResult
    }

    override suspend fun updateProfile(
        sourceId: String,
        request: ProfileEditRequest,
    ): Result<String> {
        updateCalls += sourceId to request
        return updateResult
    }

    override suspend fun uploadPortrait(
        sourceId: String,
        fileName: String,
        bytes: ByteArray,
        contentType: String,
    ): Result<String> {
        portraitCalls += PortraitCall(sourceId, fileName, bytes, contentType)
        return portraitResult
    }
}

data class PortraitCall(
    val sourceId: String,
    val fileName: String,
    val bytes: ByteArray,
    val contentType: String,
)

class FakeLoginRepository : LoginRepository {
    var account: Account = account()
    val calls = mutableListOf<Pair<String, Map<String, String>>>()

    override suspend fun login(sourceId: String, inputs: Map<String, String>): Account {
        calls += sourceId to inputs
        return account
    }
}

class FakeChannelActionRepository : ChannelActionRepository {
    var signResult: String = "sign-ok"
    var favoriteSignResult: String = "favorite-sign-ok"
    var rules: ForumRuleDetail = ForumRuleDetail(channelId = "c1", title = "吧规")

    val signCalls = mutableListOf<Pair<String, Channel>>()
    val favoriteSignCalls = mutableListOf<String>()
    val rulesCalls = mutableListOf<Pair<String, String>>()

    override suspend fun signChannel(sourceId: String, channel: Channel): String {
        signCalls += sourceId to channel
        return signResult
    }

    override suspend fun signFavoriteChannels(sourceId: String): String {
        favoriteSignCalls += sourceId
        return favoriteSignResult
    }

    override suspend fun getForumRules(sourceId: String, channelId: String): ForumRuleDetail {
        rulesCalls += sourceId to channelId
        return rules
    }
}

class FakeReaderRefreshScheduler : ReaderRefreshScheduler {
    override val state: StateFlow<ReaderSchedulerState> = MutableStateFlow(ReaderSchedulerState())
    var report: ReaderRefreshReport = ReaderRefreshReport()
    var refreshCount = 0

    override fun start() = Unit

    override fun stop() = Unit

    override suspend fun refreshDueNow(): ReaderRefreshReport {
        refreshCount += 1
        return report
    }
}

class FakeRefreshCoordinator : RefreshCoordinator {
    override val states: MutableStateFlow<Map<String, RefreshTaskState>> = MutableStateFlow(emptyMap())
    val executedKeys = mutableListOf<String>()
    val clearedKeys = mutableListOf<String>()

    override suspend fun <T> execute(
        key: String,
        label: String,
        policy: RefreshPolicy,
        operation: suspend () -> Result<T>,
    ): Result<T> {
        executedKeys += key
        return operation()
    }

    override fun clear(key: String) {
        clearedKeys += key
    }
}

class FakeSource(
    override val id: String = "nmb",
    override val name: String = "NMB",
) : Source {
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "登录")

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not supported"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

class FakeSourceCatalog : SourceCatalog {
    override val descriptors: StateFlow<List<SourceDescriptor>> = MutableStateFlow(emptyList())
    override val availableSources: StateFlow<List<Source>> = MutableStateFlow(emptyList())

    val upserted = mutableListOf<SourceDescriptor>()
    val enabledCalls = mutableListOf<Pair<String, Boolean>>()
    val removedIds = mutableListOf<String>()
    var supportsAll = true

    override fun supports(type: SourceType): Boolean = supportsAll

    override suspend fun upsert(descriptor: SourceDescriptor) {
        upserted += descriptor
    }

    override suspend fun setEnabled(sourceId: String, enabled: Boolean) {
        enabledCalls += sourceId to enabled
    }

    override suspend fun remove(sourceId: String) {
        removedIds += sourceId
    }

    override fun source(sourceId: String): Source? = null

    override fun search(sourceId: String): ForumSearchConnector? = null

    override fun userContent(sourceId: String): UserContentConnector? = null

    override fun posting(sourceId: String): PostingConnector? = null

    override fun login(sourceId: String): LoginConnector? = null

    override fun subComments(sourceId: String): SubCommentConnector? = null

    override fun reactions(sourceId: String): ReactionConnector? = null

    override fun userRelation(sourceId: String): UserRelationConnector? = null

    override fun forumDetail(sourceId: String): ForumDetailConnector? = null

    override fun topicHub(sourceId: String): TopicHubConnector? = null

    override fun report(sourceId: String): ReportConnector? = null
}
