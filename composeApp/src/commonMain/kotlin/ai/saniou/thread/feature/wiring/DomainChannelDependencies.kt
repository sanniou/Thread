package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.platform.AttachmentPicker
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.ForumMember
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.domain.source.ChannelNotifyLevel
import ai.saniou.thread.domain.source.ChannelRoster
import ai.saniou.thread.domain.source.ChannelSignBatchResult
import ai.saniou.thread.domain.source.ChannelSignProgress
import ai.saniou.thread.domain.source.ChannelSignResult
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.feature.channels.ChannelDependencies
import ai.saniou.thread.feature.channels.ChannelDetail
import ai.saniou.thread.feature.channels.ChannelItem
import ai.saniou.thread.feature.channels.ChannelMember
import ai.saniou.thread.feature.channels.ChannelPreferences
import ai.saniou.thread.feature.channels.ChannelSource
import ai.saniou.thread.feature.wiring.DomainContentBlockFilter
import ai.saniou.thread.feature.channels.ChannelTopicHub
import ai.saniou.thread.feature.channels.ChannelTopicPage
import ai.saniou.thread.feature.channels.ChannelTopic
import ai.saniou.thread.feature.channels.PublishedTopic
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production adapter from `SourceRepository`/`Source` to the Channels port.
 *
 * The channel catalog is source-scoped by design: [observeChannels] forwards the
 * source's own tree and [loadTopics] asks the same source for an opaque token page.
 * Grouping and tree nesting happen in the presentation layer so a flat connector
 * (Tieba/NMB) and a tree connector (Discourse) share one page.
 *
 * Known wiring gap (reported, not hidden):
 * - `Topic` has no pinned flag, so `ChannelTopic.pinned` stays `false`.
 *
 * Forum detail (吧资料) is optional: [ChannelSource.supportsForumDetail] is true
 * only when [registry] actually holds a `ForumDetailConnector` for the source,
 * so the page never renders a detail action that would fail at the port. A
 * `null` registry keeps the capability off (tests and previews that do not
 * exercise it).
 */
class DomainChannelDependencies(
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry? = null,
    private val onOpenThread: (ChannelTopic) -> Unit = {},
    private val onOpenTopicHub: (ChannelTopicHub) -> Unit = {},
    /**
     * Local preference store for pins and per-forum ordering.
     *
     * `null` keeps the page fully usable for a caller that has no store (tests/previews):
     * pins and sorts then last for the session instead of falling back to a fake value.
     */
    private val settings: SettingsRepository? = null,
    private val nowMs: () -> Long = { currentTimeMs() },
    /** Platform share surface; `null` keeps the port honest for previews and tests. */
    private val onShare: ((String, String) -> Unit)? = null,
    /**
     * Local composer draft store.
     *
     * `null` keeps publishing fully usable but makes draft autosave fail honestly: the
     * composer footer shows the real "没有接入草稿存储" sentence instead of claiming a save.
     */
    private val postDraftRepository: PostDraftRepository? = null,
    /** Platform file picker; `null` hides the composer's attachment tile. */
    private val attachmentPicker: AttachmentPicker? = null,
    /**
     * Local content-block rules, shared with the reader/feed.
     *
     * The channel's topic list is a list of rows like any other, so the same matcher hides
     * blocked authors/keywords here; hidden rows are counted rather than silently dropped.
     */
    private val blockFilter: DomainContentBlockFilter = DomainContentBlockFilter.Unsupported,
) : ChannelDependencies {

    override suspend fun sources(): List<ChannelSource> = sourceRepository
        .getAvailableSources()
        .filter { it.capabilities.supportsChannelCatalog }
        .map { source ->
            ChannelSource(
                id = source.id,
                name = source.name,
                accent = SourceIdentityTable.accentFor(source.id),
                capabilities = source.capabilities,
                supportsForumDetail = registry?.forumDetail(source.id) != null,
                supportsChannelFollow = registry?.channelFollow(source.id) != null,
                supportsLocalFavorite = source.id == "nmb",
                supportsTopicHub = registry?.topicHub(source.id) != null,
                supportsInChannelSearch = registry?.search(source.id) != null &&
                    source.capabilities.search.inChannelSearch,
                supportsForumRules = registry?.forumRules(source.id) != null,
                supportsChannelSign = registry?.channelSign(source.id) != null,
                supportsChannelSort = registry?.channelTopics(source.id) != null,
                supportsChannelRoster = registry?.channelRoster(source.id) != null,
                supportsChannelNotifyLevel = registry?.channelNotifyLevel(source.id) != null,
                publicBaseUrl = source.publicBaseUrl,
            )
        }

    override fun observeChannels(sourceId: String): Flow<List<ChannelItem>> {
        val source = sourceRepository.getSource(sourceId) ?: return flowOf(emptyList())
        return source.observeChannels().map { channels ->
            channels.map { it.toChannelItem() }
        }
    }

    override suspend fun refreshChannels(sourceId: String): Result<Unit> {
        val source = sourceRepository.getSource(sourceId)
            ?: return Result.failure(IllegalArgumentException("未知来源：$sourceId"))
        return source.fetchChannels()
    }

    override suspend fun loadTopics(
        sourceId: String,
        channelId: String,
        token: PageToken?,
        sort: ChannelTopicSort?,
        classifyId: String?,
    ): Result<ChannelTopicPage> {
        val source = sourceRepository.getSource(sourceId)
            ?: return Result.failure(IllegalArgumentException("未知来源：$sourceId"))
        val profile = source.pagingProfile(PagingSurfaces.CHANNEL)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 未接入令牌分页"),
            )
        val channel = runCatching {
            source.observeChannels().first()
                .flattenedChannels()
                .firstOrNull { it.id == channelId }
        }.getOrNull()
        // One rule read per page load, exactly like the feed: the matcher never queries
        // per row and an unreadable rule list hides nothing.
        blockFilter.refresh()
        val isTimeline = channel?.tag == "timeline"
        val browse = registry?.channelTopics(sourceId)
        // A source with its own ordering/essence axes browses through the connector so the
        // request carries `sort_type`/`cid`/`is_good` and the first page's side payload.
        if (browse != null) {
            val request = PageRequest(
                anchor = token?.let(PageAnchor::After) ?: PageAnchor.Start,
                limit = profile.pageSize,
                queryFingerprint = pagingQueryFingerprint(
                    "channel" to channelId,
                    "sort" to (sort ?: ChannelTopicSort.ReplyTime).wireValue,
                    "classify" to classifyId,
                ),
            )
            return browse.browse(
                channelId = channelId,
                channelName = channel?.name ?: channelId,
                sort = sort ?: ChannelTopicSort.ReplyTime,
                classifyId = classifyId,
                request = request,
            ).map { browsePage ->
                ChannelTopicPage(
                    items = browsePage.page.items.map {
                        it.toChannelTopic(nowMs(), source.capabilities)
                    },
                    nextToken = browsePage.page.next,
                    hasMore = browsePage.page.hasMore,
                    totalItems = browsePage.page.totalItems,
                    totalPages = browsePage.page.totalPages,
                    meta = browsePage.meta,
                )
            }.map { page -> page.withoutBlockedRows() }
        }
        val request = PageRequest(
            anchor = token?.let(PageAnchor::After) ?: PageAnchor.Start,
            limit = profile.pageSize,
            queryFingerprint = pagingQueryFingerprint(
                "channel" to channelId,
                "timeline" to isTimeline,
            ),
        )
        return source.getChannelTopicsPage(channelId, request, isTimeline).map { page ->
            ChannelTopicPage(
                items = page.items.map { topic ->
                    topic.toChannelTopic(nowMs(), source.capabilities)
                },
                nextToken = page.next,
                hasMore = page.hasMore,
                totalItems = page.totalItems,
                totalPages = page.totalPages,
            )
        }.map { page -> page.withoutBlockedRows() }
    }

    /**
     * In-forum search through the source's own paged endpoint (`c/s/searchpost`).
     *
     * The profile is the source's declared `search` profile, so the page size the
     * connector expects and the token it emits come from one declaration; a source
     * without the endpoint fails here and the page never offered the entry.
     */
    override suspend fun searchChannel(
        sourceId: String,
        channelId: String,
        channelName: String,
        query: String,
        token: PageToken?,
    ): Result<ChannelTopicPage> {
        val source = sourceRepository.getSource(sourceId)
            ?: return Result.failure(IllegalArgumentException("未知来源：$sourceId"))
        val connector = registry?.search(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 不支持吧内搜索"),
            )
        blockFilter.refresh()
        val profile = source.pagingProfile(PagingSurfaces.SEARCH)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 未接入搜索分页"),
            )
        val request = PageRequest(
            anchor = token?.let(PageAnchor::After) ?: PageAnchor.Start,
            limit = profile.pageSize,
            queryFingerprint = pagingQueryFingerprint(
                "channel" to channelId,
                "keyword" to query,
                "scope" to "in-channel",
            ),
        )
        return connector.searchChannelPage(channelId, channelName, query, request)
            .map { page ->
                ChannelTopicPage(
                    items = page.items.map { topic ->
                        topic.toChannelTopic(nowMs(), source.capabilities)
                    },
                    nextToken = page.next,
                    hasMore = page.hasMore,
                    totalItems = page.totalItems,
                    totalPages = page.totalPages,
                )
            }
            .map { page -> page.withoutBlockedRows() }
    }

    override fun openThread(topic: ChannelTopic) = onOpenThread(topic)

    /**
     * Drops rows a local block rule matches and carries the count to the page.
     *
     * The same matcher that hides reader floors and feed rows runs here; a surface-specific
     * predicate would let a keyword mean two different things on two lists.
     */
    private fun ChannelTopicPage.withoutBlockedRows(): ChannelTopicPage {
        val rules = blockFilter.rules ?: return this
        if (rules.isEmpty()) return this
        var hidden = 0
        val visible = items.filter { topic ->
            val feed = topic.feed
            val match = blockFilter.hiddenReason(
                text = listOf(feed.title, feed.excerpt)
                    .filter(String::isNotBlank)
                    .joinToString("\n"),
                userName = feed.authorName.takeIf(String::isNotBlank),
                sourceId = feed.sourceId,
                channelId = feed.channelId.takeIf(String::isNotBlank),
            )
            if (match != null) hidden += 1
            match == null
        }
        return if (hidden == 0) this else copy(items = visible, hiddenBlocked = hidden)
    }

    // ---- composing a new topic ----

    /**
     * The host can compose only when it holds a registry at all; whether a *source* may be
     * posted to is its own declaration (`supportsTopicCreation`) plus the board's
     * `canCreateTopic`, checked by the page. A registry without a posting connector for the
     * source fails [publishTopic] with its own message instead of a silent success.
     */
    override val supportsComposing: Boolean get() = registry != null

    /**
     * Real `PostingConnector.createThread`.
     *
     * Success requires the server to have named the new topic (or at least its first post);
     * a connector answer carrying only prose is a failure whose message is surfaced verbatim,
     * because a 「发布成功」 without an address would open an empty reader.
     */
    override suspend fun publishTopic(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
    ): Result<String> = publishTopicResult(sourceId, channelId, draft).map { it.topicId }

    /**
     * The same real `PostingConnector.createThread`, keeping every id the server named.
     *
     * `topicId` wins over `postId` for routing (a post id alone is still a real address the
     * reader accepts, so it is used when the source named no topic), and `postId` is carried
     * separately for the toast rather than being conflated with the topic id.
     */
    override suspend fun publishTopicResult(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
    ): Result<PublishedTopic> {
        val connector = registry?.posting(sourceId)
            ?: return Result.failure(UnsupportedOperationException("来源 $sourceId 不支持发帖"))
        return runCatching { connector.createThread(channelId, draft) }.mapCatching { result ->
            val postId = result.postId?.takeIf { it.isNotBlank() }
            val topicId = result.topicId?.takeIf { it.isNotBlank() } ?: postId
                ?: throw IllegalStateException(result.message ?: "发布失败")
            PublishedTopic(
                sourceId = sourceId,
                channelId = channelId,
                topicId = topicId,
                postId = postId,
            )
        }
    }

    override suspend fun saveComposeDraft(draft: SavedPostDraft): Result<Unit> {
        val repository = postDraftRepository
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入草稿存储"))
        return runCatching { repository.save(draft) }
    }

    override suspend fun discardComposeDraft(key: PostDraftKey): Result<Unit> {
        val repository = postDraftRepository
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入草稿存储"))
        return runCatching { repository.discard(key) }
    }

    /**
     * Real `PostDraftRepository.get`. A null repository means "no draft store", which reads
     * as "no stored draft"; a throwing store propagates so the composer can tell "nothing
     * stored" apart from "could not read" and never overwrite an unread copy silently.
     */
    override suspend fun loadComposeDraft(key: PostDraftKey): SavedPostDraft? =
        postDraftRepository?.get(key)

    /**
     * The source's own file picker choice: media where the source uploads audio/video next to
     * images, an image pick otherwise. A source that declares no attachment support (`0`
     * files) or a host without a picker answers null, so the tile never appears.
     */
    override fun composeAttachmentPicker(sourceId: String): (suspend () -> PostAttachment?)? {
        val picker = attachmentPicker ?: return null
        val capabilities = sourceRepository.getSource(sourceId)?.capabilities ?: return null
        if (capabilities.attachmentLimit <= 0) return null
        return {
            if (capabilities.supportsMediaAttachments) picker.pickMedia() else picker.pickImage()
        }
    }

    override fun openTopicHub(hub: ChannelTopicHub) = onOpenTopicHub(hub)

    // Platform callbacks throw; this is the boundary where a throw becomes a reported
    // failure instead of a silent success — the same contract the feed port follows.
    override fun share(title: String, link: String): Result<Unit> {
        val share = onShare
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入分享"))
        return runCatching { share(title, link) }
    }

    override suspend fun setChannelFollow(
        sourceId: String,
        channelId: String,
        channelName: String,
        follow: Boolean,
    ): Result<Unit> {
        val connector = registry?.channelFollow(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 不支持关注板块"),
            )
        return if (follow) {
            connector.follow(channelId, channelName)
        } else {
            connector.unfollow(channelId, channelName)
        }
    }

    /**
     * Topic hubs come from the source's own topic tab (Tieba「话题」). Items without
     * an aggregate id are ordinary threads and must not be presented as hubs.
     */
    override suspend fun topicHubs(sourceId: String): Result<List<ChannelTopicHub>> {
        val trendSource = sourceRepository.getSource(sourceId)?.trendSource
            ?: return Result.success(emptyList())
        // Today only Tieba advertises `supportsTopicHub`; its hub tab is `tieba_topic`.
        val tab = trendSource.getTrendTabs()
            .firstOrNull { it.id == "tieba_topic" || it.id.endsWith("_topic") }
            ?: return Result.success(emptyList())
        return trendSource.fetchTrendData(tab, TrendParams(), cursor = null).map { items ->
            items.mapNotNull { item ->
                val id = item.aggregateTopicId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                ChannelTopicHub(
                    id = id,
                    name = item.aggregateTopicName?.takeIf { it.isNotBlank() }
                        ?: item.title.orEmpty(),
                    description = item.contentPreview.orEmpty(),
                    channelName = item.channel.orEmpty(),
                )
            }.distinctBy { it.id }
        }
    }

    // ---- forum family: rules / sign / roster / notify level ----

    override suspend fun forumRules(sourceId: String, channelId: String): Result<ForumRuleDetail> {
        val connector = registry?.forumRules(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 不支持吧规"),
            )
        return connector.getForumRules(channelId)
    }

    override suspend fun signChannel(
        sourceId: String,
        channelId: String,
        channelName: String,
    ): Result<ChannelSignResult> {
        val connector = registry?.channelSign(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 不支持签到"),
            )
        return connector.sign(channelId, channelName)
    }

    override suspend fun signAllChannels(
        sourceId: String,
        slowMode: Boolean,
        onProgress: (ChannelSignProgress) -> Unit,
    ): Result<ChannelSignBatchResult> {
        val connector = registry?.channelSign(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 不支持一键签到"),
            )
        return connector.signAll(slowMode = slowMode, onProgress = onProgress)
    }

    override suspend fun channelNotifyLevel(
        sourceId: String,
        channelId: String,
    ): Result<ChannelNotifyLevel> {
        val connector = registry?.channelNotifyLevel(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 不支持订阅级别"),
            )
        return connector.read(channelId)
    }

    override suspend fun saveChannelNotifyLevel(
        sourceId: String,
        channelId: String,
        levelId: Int,
    ): Result<Unit> {
        val connector = registry?.channelNotifyLevel(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 不支持订阅级别"),
            )
        return connector.set(channelId, levelId)
    }

    override suspend fun channelRoster(
        sourceId: String,
        channelId: String,
    ): Result<ChannelRoster> {
        val connector = registry?.channelRoster(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 不支持吧务名单"),
            )
        return connector.getRoster(channelId)
    }

    // ---- local preferences (pins + per-forum ordering) ----

    override suspend fun channelPreferences(sourceId: String): ChannelPreferences =
        ChannelPreferencesStore.read(settings, sourceId)

    override suspend fun saveChannelSort(
        sourceId: String,
        channelId: String,
        sort: ChannelTopicSort,
    ): Result<Unit> = ChannelPreferencesStore.saveSort(settings, sourceId, channelId, sort)

    override suspend fun saveChannelPin(
        sourceId: String,
        channelId: String,
        pinned: Boolean,
    ): Result<Unit> = ChannelPreferencesStore.savePin(settings, sourceId, channelId, pinned)

    override suspend fun saveChannelFavorite(
        sourceId: String,
        channelId: String,
        favorite: Boolean,
    ): Result<Unit> = ChannelPreferencesStore.saveFavorite(
        settings,
        sourceId,
        channelId,
        favorite,
    )

    override suspend fun moveChannelFavorite(
        sourceId: String,
        channelId: String,
        up: Boolean,
    ): Result<Unit> = ChannelPreferencesStore.moveFavorite(
        settings,
        sourceId,
        channelId,
        up,
    )

    override suspend fun saveChannelAutoSign(
        sourceId: String,
        enabled: Boolean,
    ): Result<Unit> = ChannelPreferencesStore.saveAutoSign(settings, enabled)

    override suspend fun recentChannels(sourceId: String): Result<List<ChannelItem>> {
        val connector = registry?.channelHistory(sourceId) ?: return Result.success(emptyList())
        return connector.getRecentChannels().map { channels -> channels.map { it.toChannelItem() } }
    }

    override suspend fun forumDetail(
        sourceId: String,
        channelId: String,
    ): Result<ChannelDetail?> {
        val connector = registry?.forumDetail(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 不支持板块详情"),
            )
        val capabilities = sourceRepository.getSource(sourceId)?.capabilities
            ?: SourceCapabilities.Default
        return connector.getForumDetail(channelId).map { detail ->
            detail.toChannelDetail(nowMs(), capabilities)
        }
    }
}

/** Maps a domain channel and its real sub-channel tree without inventing fields. */
internal fun Channel.toChannelItem(): ChannelItem = ChannelItem(
    id = id,
    name = name,
    displayName = displayName,
    groupId = groupId,
    groupName = groupName,
    topicCount = topicCount,
    postCount = postCount,
    description = descriptionText ?: "",
    tag = tag,
    parentId = parentId,
    sort = sort,
    canCreateTopic = canCreateTopic,
    color = color,
    emoji = emoji,
    logoUrl = logoUrl,
    bannerUrl = bannerUrl,
    children = children.map { it.toChannelItem() },
    isFollowed = isFollowed,
    slug = slug,
)

private fun List<Channel>.flattenedChannels(): List<Channel> =
    flatMap { channel -> listOf(channel) + channel.children.flattenedChannels() }

/** Maps the read-only forum payload one-to-one; missing values stay absent. */
internal fun ForumDetail.toChannelDetail(
    nowMs: Long,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
): ChannelDetail = ChannelDetail(
    channelId = channelId,
    forumName = forumName,
    displayName = displayName,
    avatarUrl = avatarUrl?.takeIf { it.isNotBlank() },
    intro = intro?.replace("\r\n", "\n")?.trim()?.takeIf { it.isNotBlank() },
    memberCount = memberCount,
    threadCount = threadCount,
    postCount = postCount,
    isFollowed = isFollowed,
    level = level,
    levelName = levelName?.takeIf { it.isNotBlank() },
    members = members.map { it.toChannelMember() },
    threads = threads.map { it.toChannelTopic(nowMs, capabilities) },
)

internal fun ForumMember.toChannelMember(): ChannelMember = ChannelMember(
    userId = userId,
    name = name,
    avatarUrl = avatarUrl?.takeIf { it.isNotBlank() },
    level = level,
)

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
