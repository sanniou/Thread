package ai.saniou.thread.ui.pilot

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.user.LoginField
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.LoginRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.SearchHistoryRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.ForumSearchConnector
import ai.saniou.thread.domain.source.LoginConnector
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Shared E11 seams: a three-source catalog whose declared capabilities are the only thing the
 * pages may print, one signed-in account per source, and the loopback [E7ImageServer] for
 * picture bytes.
 *
 * Nothing here invents a capability: 通知设置 and 扩展与插件 are photographed from the same
 * production composables the app ships, so a page that grew a fake toggle would show up in
 * the PNG instead of being papered over by the fixture.
 */
internal val E11_EPOCH: Instant = Clock.System.now()
internal val E11_EPOCH_MS: Long = E11_EPOCH.toEpochMilliseconds()

/** A catalog source that declares exactly [capabilities] and one real login strategy. */
internal class E11Source(
    override val id: String,
    override val name: String,
    override val loginStrategy: LoginStrategy,
    override val capabilities: SourceCapabilities = SourceCapabilities(),
    private val baseUrl: String = "",
) : Source {
    override val isInitialized: Flow<Boolean> = MutableStateFlow(true)
    override val publicBaseUrl: String get() = baseUrl

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("$name has no topic detail in this fixture"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

/** The account a successful login on [sourceId] returns; already persisted by the repository. */
internal fun e11Account(sourceId: String, alias: String, uid: String, avatar: String? = null) =
    Account(
        id = "$sourceId-$uid",
        sourceId = sourceId,
        alias = alias,
        value = alias,
        uid = uid,
        avatar = avatar,
        extraData = null,
        sort = 0,
        isCurrent = true,
        lastUsedAt = E11_EPOCH,
        createdAt = E11_EPOCH,
    )

/** 账号密码 strategy: two required fields, which is what the login board draws. */
internal val E11PasswordStrategy = LoginStrategy.Api(
    title = "账号密码",
    description = "使用站点自己的账号登录",
    fields = listOf(
        LoginField(key = "username", label = "用户名", hint = ""),
        LoginField(key = "password", label = "密码", hint = "", isSecret = true),
    ),
)

internal val E11DiscourseSource = E11Source(
    id = "discourse",
    name = "Discourse",
    loginStrategy = E11PasswordStrategy,
    capabilities = SourceCapabilities(
        supportsSearch = true,
        supportsSearchSuggestions = true,
        supportsTopicCreation = true,
        supportsReplies = true,
        supportsAttachments = true,
        supportsLogin = true,
        hasSubComments = true,
        hasUpvote = true,
        hasPoll = true,
        supportsReport = true,
        supportsNotifications = true,
        supportsChannelCatalog = true,
        supportsUserProfile = true,
        supportsUserFollow = true,
        supportsChat = true,
        supportsChannelFollow = true,
    ),
    baseUrl = "https://forum.example.com",
)

internal val E11NmbSource = E11Source(
    id = "nmb",
    name = "A岛",
    loginStrategy = LoginStrategy.Api(title = "Cookie 登录", fields = emptyList()),
    capabilities = SourceCapabilities(
        supportsSearch = true,
        supportsTopicCreation = true,
        supportsReplies = true,
        supportsLogin = true,
        hasUpvote = true,
        supportsChannelCatalog = true,
    ),
)

internal val E11TiebaSource = E11Source(
    id = "tieba",
    name = "贴吧",
    loginStrategy = LoginStrategy.WebView(url = "https://tieba.baidu.com"),
    capabilities = SourceCapabilities(
        supportsSearch = true,
        supportsReplies = true,
        supportsLogin = true,
        supportsChannelSign = true,
        supportsForumRules = true,
    ),
)

internal val E11Catalog: List<Source> = listOf(E11DiscourseSource, E11NmbSource, E11TiebaSource)

/** One account per source, exactly what the sources page reads to print 已连接. */
internal val E11Accounts: List<Account> = listOf(
    e11Account("discourse", "jichang.yu", "42", E7ImageServer.url("avatar-1.png")),
    e11Account("nmb", "阿岛", "1024", E7ImageServer.url("avatar-2.png")),
)

internal class E11SourceRepository(
    private val sources: List<Source> = E11Catalog,
    /** Recommended topics for 首页's aggregate read; empty keeps the honest empty state. */
    private val recommended: List<Topic> = emptyList(),
) : SourceRepository {
    override suspend fun getAggregatedFeed(page: Int, sourceIds: Set<String>?) =
        Result.success(
            AggregatedFeedPage(
                topics = if (page <= 1) recommended else emptyList(),
                hasMore = false,
            ),
        )

    override fun getAvailableSources(): List<Source> = sources
    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)
    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

internal class E11AccountRepository(
    private val accounts: List<Account> = E11Accounts,
) : AccountRepository {
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(accounts)
    override fun getAccounts(sourceId: String) = flowOf(accounts.filter { it.sourceId == sourceId })
    override fun getCurrentAccount(sourceId: String) =
        flowOf(accounts.firstOrNull { it.sourceId == sourceId })

    override suspend fun addAccount(account: Account) = Unit
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccount(id: String) = Unit
    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}

internal class E11LoginConnector(
    override val sourceId: String,
    override val strategy: LoginStrategy = E11PasswordStrategy,
) : LoginConnector {
    override suspend fun login(inputs: Map<String, String>): Account =
        e11Account(sourceId, inputs["username"].orEmpty().ifBlank { "jichang.yu" }, "42")
}

internal class E11LoginRepository : LoginRepository {
    override suspend fun login(sourceId: String, inputs: Map<String, String>): Account =
        e11Account(sourceId, inputs["username"].orEmpty().ifBlank { "jichang.yu" }, "42")
}

internal fun e11Registry(
    sources: List<Source> = E11Catalog,
    loginSources: List<Source> = sources,
): DefaultConnectorRegistry = DefaultConnectorRegistry(
    sources = sources.toSet(),
    loginConnectors = loginSources.map { E11LoginConnector(it.id, it.loginStrategy) }.toSet(),
)

/**
 * The search answer the board shows: every group populated, so all five tabs carry a real
 * count and the 全部 list really contains tag rows.
 */
internal object E11SearchConnector : ForumSearchConnector {
    override val sourceId: String = "discourse"

    override fun searchTopics(query: String) =
        flowOf(androidx.paging.PagingData.empty<Topic>())

    override fun searchComments(query: String) =
        flowOf(androidx.paging.PagingData.empty<Comment>())

    override suspend fun search(request: ForumSearchRequest): Result<ForumSearchResult> =
        Result.success(ForumSearchResult())

    override suspend fun searchPage(
        query: String,
        spec: SearchSpec,
        request: PageRequest,
    ): Result<SearchHitPage> {
        val topics = listOf(
            e11SearchTopic("t1", "Pi Coding Agent 的邮件工具推荐", "清风徐来", 1),
            e11SearchTopic("t2", "Pi 桌面版的邮件体验", "猫的天空", 2),
        )
        val posts = listOf(
            Comment(
                id = "c1",
                topicId = "t1",
                author = Author(id = "a3", name = "jichang.yu", avatar = E7ImageServer.url("avatar-3.png")),
                createdAt = E11_EPOCH,
                title = null,
                content = "我用的是 Thunderbird，稳定可靠，支持多账号。",
                isAdmin = false,
                floor = 2,
                agreeCount = 6,
            ),
        )
        val users = listOf(
            Author(id = "u1", name = "清风徐来", avatar = E7ImageServer.url("avatar-1.png"), intro = "论坛常驻，喜欢折腾工具"),
            Author(id = "u2", name = "猫的天空", avatar = E7ImageServer.url("avatar-2.png"), level = 3),
        )
        val channels = listOf(
            Channel(
                id = "ch1",
                name = "技术交流",
                displayName = "技术交流",
                description = "开发 · 运维 · 架构",
                descriptionText = "开发 · 运维 · 架构",
                groupId = "g1",
                groupName = "综合",
                sourceName = "Discourse",
                sort = 0,
                topicCount = 1200,
                postCount = 3100,
                autoDelete = null,
                logoUrl = E7ImageServer.url("cover-1.png"),
            ),
        )
        val tags = listOf("邮件", "工具")
        return Result.success(
            SearchHitPage(
                topics = Page(items = topics),
                posts = posts,
                users = users,
                channels = channels,
                tags = tags,
            ),
        )
    }
}

private fun e11SearchTopic(id: String, title: String, author: String, cover: Int) = Topic(
    id = id,
    channelId = "ch1",
    channelName = "技术交流",
    title = title,
    content = "正文：$title",
    summary = "最近在用 Pi Coding Agent 处理邮件，想请教社区里有没有推荐的邮件工具？",
    author = Author(id = "a-$id", name = author, avatar = E7ImageServer.url("avatar-$cover.png")),
    createdAt = Instant.fromEpochMilliseconds(E11_EPOCH_MS - 3 * 3_600_000L),
    commentCount = 128,
    agreeCount = 96,
    images = listOf(Image(originalUrl = E7ImageServer.url("cover-$cover.png"), thumbnailUrl = E7ImageServer.url("cover-$cover.png"))),
    sourceId = "discourse",
    sourceName = "Discourse",
    sourceUrl = "https://forum.example.com/t/$id",
)

/** The device's own query log, which is the only honest 热门搜索 source. */
internal object E11SearchHistory : SearchHistoryRepository {
    override fun observeRecent(limit: Int) =
        flowOf(listOf("Pi Coding Agent", "Arch Linux", "Thread 客户端", "邮件工具"))

    override suspend fun record(query: String) = Unit
    override suspend fun clear() = Unit
}

/** History rows whose covers are real bytes, so the shelf photographs thumbnails not plates. */
internal class E11HistoryRepository(
    private val rows: List<HistoryItem> = e11History(),
) : ai.saniou.thread.domain.repository.HistoryRepository {
    override fun getHistory(typeFilter: String?) =
        flowOf(androidx.paging.PagingData.empty<HistoryItem>())

    override fun observeRecent(limit: Int) = flowOf(rows.take(limit))

    override suspend fun getHistoryPage(typeFilter: String?, request: PageRequest) =
        Result.success(Page(items = rows, totalItems = rows.size.toLong()))

    override suspend fun addToHistory(item: HistoryItem) = Unit
    override suspend fun clearHistory() = Unit
}

/**
 * The 推荐话题 column of 首页: three real topics whose authors carry loopback portrait URLs.
 *
 * Used by the 山海 board so the themed workspace is photographed with content, not with the
 * empty aggregate state; the empty state itself is already proven by `design-home.png`.
 */
internal fun e11RecommendedTopics(): List<Topic> = listOf(
    e11Recommended("rec-1", "Pi Coding Agent 的邮件工具推荐", "清风徐来", 1, 12),
    e11Recommended("rec-2", "Linux 体验分享：Arch 与 CachyOS", "jichang.yu", 2, 8),
    e11Recommended("rec-3", "摄影与旅行：用镜头记录生活", "猫的天空", 3, 15),
)

private fun e11Recommended(
    id: String,
    title: String,
    author: String,
    avatar: Int,
    replies: Long,
) = Topic(
    id = id,
    channelId = "ch1",
    channelName = "技术交流",
    title = title,
    content = "正文：$title",
    summary = null,
    author = Author(id = "a-$id", name = author, avatar = E7ImageServer.url("avatar-$avatar.png")),
    createdAt = Instant.fromEpochMilliseconds(E11_EPOCH_MS - 2 * 3_600_000L),
    commentCount = replies,
    agreeCount = replies * 4,
    sourceId = "discourse",
    sourceName = "Discourse",
    sourceUrl = "https://forum.example.com/t/$id",
)

/** Three stored drafts, in the shape the composer's autosave writes. */
internal class E11DraftRepository(
    private val drafts: List<SavedPostDraft> = e11Drafts(),
) : PostDraftRepository {
    override fun observeAll(): Flow<List<SavedPostDraft>> = flowOf(drafts)
    override suspend fun get(key: PostDraftKey): SavedPostDraft? =
        drafts.firstOrNull { it.key == key }

    override suspend fun save(draft: SavedPostDraft) = Unit
    override suspend fun discard(key: PostDraftKey) = Unit
}

internal fun e11Drafts(): List<SavedPostDraft> = listOf(
    e11Draft(
        targetId = "c1",
        title = "分享一个超棒的开源项目",
        body = "最近在用这个项目整理论坛内容，标签让同类主题终于能聚在一起。写了一半，先存着。",
        minutesAgo = 12,
    ),
    e11Draft(
        targetId = "c2",
        title = "Arch Linux 一周体验",
        body = "装完 CachyOS 之后的第一周记录：内核参数、显卡驱动和输入法的那些坑。",
        minutesAgo = 90,
    ),
    e11Draft(
        targetId = "c3",
        title = null,
        body = "回复：这套键盘布局我也在用，不过 esc 换到 caps lock 之后需要一点时间适应。",
        minutesAgo = 60 * 26,
    ),
)

private fun e11Draft(
    targetId: String,
    title: String?,
    body: String,
    minutesAgo: Long,
): SavedPostDraft = SavedPostDraft(
    key = PostDraftKey(
        sourceId = "discourse",
        targetKind = PostDraftTargetKind.CHANNEL,
        targetId = targetId,
    ),
    draft = PostDraft(title = title, content = body),
    // Stamped relative to now, so the shelf prints a real "12 分钟前" instead of a date
    // frozen at whatever epoch a fixture happened to pick.
    updatedAtEpochMillis = E11_EPOCH_MS - minutesAgo * 60_000L,
)

/**
 * Four read posts and one reply this app recorded, all stamped relative to now.
 *
 * The covers point at [E7ImageServer], so the shelf shows real bytes in its 56×40 thumbnails;
 * a row whose cover the store never had keeps its thumbnail slot empty, which is the honest
 * shape of a cover-less history row.
 */
internal fun e11History(): List<HistoryItem> = listOf(
    e11HistoryPost("p1", "有封面的帖子", 1, hoursAgo = 1),
    e11HistoryPost("p2", "另一篇有封面的帖子", 2, hoursAgo = 6),
    e11HistoryPost("p3", "第三篇有封面的帖子", 3, hoursAgo = 30),
    e11HistoryPost("p4", "第四篇有封面的帖子", 4, hoursAgo = 72),
    ai.saniou.thread.domain.model.history.HistoryReply(
        replyId = "r1",
        sourceId = "discourse",
        topicId = "p1",
        topicTitle = "一条回复记录",
        postId = "1",
        floor = 2,
        excerpt = "我用的是 Thunderbird，稳定可靠，支持多账号。",
        accessTime = Instant.fromEpochMilliseconds(E11_EPOCH_MS - 96 * 3_600_000L),
    ),
)

private fun e11HistoryPost(
    id: String,
    title: String,
    cover: Int,
    hoursAgo: Long,
) = ai.saniou.thread.domain.model.history.HistoryPost(
    post = Topic(
        id = id,
        channelId = "ch1",
        channelName = "技术交流",
        title = title,
        content = "正文：$title",
        summary = "最近在用 Pi Coding Agent 处理邮件，想请教社区里有没有推荐的邮件工具？",
        author = Author(id = "a-$id", name = "清风徐来", avatar = E7ImageServer.url("avatar-1.png")),
        createdAt = E11_EPOCH,
        commentCount = 128,
        images = listOf(
            Image(
                originalUrl = E7ImageServer.url("cover-$cover.png"),
                thumbnailUrl = E7ImageServer.url("cover-$cover.png"),
            ),
        ),
        sourceId = "discourse",
        sourceName = "discourse",
        sourceUrl = "https://forum.example.com/t/$id",
    ),
    accessTime = Instant.fromEpochMilliseconds(E11_EPOCH_MS - hoursAgo * 3_600_000L),
    position = 12,
)

/** Writes [image] as `design-*.png` and fails the build when it carries defect bands. */
internal fun writeE11Board(image: BufferedImage, name: String) {
    val directory = File("build/reports/workspace")
    directory.mkdirs()
    ImageIO.write(image, "png", File(directory, name))
    image.assertNoDefectBands(name)
}
