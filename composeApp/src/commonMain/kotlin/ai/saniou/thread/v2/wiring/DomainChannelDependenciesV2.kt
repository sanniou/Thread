package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.TrendParams
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.ForumMember
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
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
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.channels.ChannelDetailV2
import ai.saniou.thread.v2.channels.ChannelItemV2
import ai.saniou.thread.v2.channels.ChannelMemberV2
import ai.saniou.thread.v2.channels.ChannelPreferencesV2
import ai.saniou.thread.v2.channels.ChannelSourceV2
import ai.saniou.thread.v2.channels.ChannelTopicHubV2
import ai.saniou.thread.v2.channels.ChannelTopicPageV2
import ai.saniou.thread.v2.channels.ChannelTopicV2
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.pagingQueryFingerprint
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
 * - `Topic` has no pinned flag, so `ChannelTopicV2.pinned` stays `false`.
 *
 * Forum detail (吧资料) is optional: [ChannelSourceV2.supportsForumDetail] is true
 * only when [registry] actually holds a `ForumDetailConnector` for the source,
 * so the page never renders a detail action that would fail at the port. A
 * `null` registry keeps the capability off (tests and previews that do not
 * exercise it).
 */
class DomainChannelDependenciesV2(
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry? = null,
    private val onOpenThread: (ChannelTopicV2) -> Unit = {},
    private val onOpenTopicHub: (ChannelTopicHubV2) -> Unit = {},
    /**
     * Local preference store for pins and per-forum ordering.
     *
     * `null` keeps the page fully usable for a caller that has no store (tests/previews):
     * pins and sorts then last for the session instead of falling back to a fake value.
     */
    private val settings: SettingsRepository? = null,
    private val nowMs: () -> Long = { currentTimeMs() },
) : ChannelDependenciesV2 {

    override suspend fun sources(): List<ChannelSourceV2> = sourceRepository
        .getAvailableSources()
        .filter { it.capabilities.supportsChannelCatalog }
        .map { source ->
            ChannelSourceV2(
                id = source.id,
                name = source.name,
                accent = SourceIdentityTableV2.accentFor(source.id),
                capabilities = source.capabilities,
                supportsForumDetail = registry?.forumDetail(source.id) != null,
                supportsChannelFollow = registry?.channelFollow(source.id) != null,
                supportsTopicHub = registry?.topicHub(source.id) != null,
                supportsInChannelSearch = registry?.search(source.id) != null &&
                    source.capabilities.search.inChannelSearch,
                supportsForumRules = registry?.forumRules(source.id) != null,
                supportsChannelSign = registry?.channelSign(source.id) != null,
                supportsChannelSort = registry?.channelTopics(source.id) != null,
                supportsChannelRoster = registry?.channelRoster(source.id) != null,
                supportsChannelNotifyLevel = registry?.channelNotifyLevel(source.id) != null,
            )
        }

    override fun observeChannels(sourceId: String): Flow<List<ChannelItemV2>> {
        val source = sourceRepository.getSource(sourceId) ?: return flowOf(emptyList())
        return source.observeChannels().map { channels ->
            channels.map { it.toChannelItemV2() }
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
    ): Result<ChannelTopicPageV2> {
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
                ChannelTopicPageV2(
                    items = browsePage.page.items.map { it.toChannelTopicV2(nowMs()) },
                    nextToken = browsePage.page.next,
                    hasMore = browsePage.page.hasMore,
                    totalItems = browsePage.page.totalItems,
                    totalPages = browsePage.page.totalPages,
                    meta = browsePage.meta,
                )
            }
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
            ChannelTopicPageV2(
                items = page.items.map { topic -> topic.toChannelTopicV2(nowMs()) },
                nextToken = page.next,
                hasMore = page.hasMore,
                totalItems = page.totalItems,
                totalPages = page.totalPages,
            )
        }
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
    ): Result<ChannelTopicPageV2> {
        val source = sourceRepository.getSource(sourceId)
            ?: return Result.failure(IllegalArgumentException("未知来源：$sourceId"))
        val connector = registry?.search(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 不支持吧内搜索"),
            )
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
                ChannelTopicPageV2(
                    items = page.items.map { topic -> topic.toChannelTopicV2(nowMs()) },
                    nextToken = page.next,
                    hasMore = page.hasMore,
                    totalItems = page.totalItems,
                    totalPages = page.totalPages,
                )
            }
    }

    override fun openThread(topic: ChannelTopicV2) = onOpenThread(topic)

    override fun openTopicHub(hub: ChannelTopicHubV2) = onOpenTopicHub(hub)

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
    override suspend fun topicHubs(sourceId: String): Result<List<ChannelTopicHubV2>> {
        val trendSource = sourceRepository.getSource(sourceId)?.trendSource
            ?: return Result.success(emptyList())
        // Today only Tieba advertises `supportsTopicHub`; its hub tab is `tieba_topic`.
        val tab = trendSource.getTrendTabs()
            .firstOrNull { it.id == "tieba_topic" || it.id.endsWith("_topic") }
            ?: return Result.success(emptyList())
        return trendSource.fetchTrendData(tab, TrendParams(), cursor = null).map { items ->
            items.mapNotNull { item ->
                val id = item.aggregateTopicId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                ChannelTopicHubV2(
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

    override suspend fun channelPreferences(sourceId: String): ChannelPreferencesV2 {
        val store = settings ?: return ChannelPreferencesV2()
        val sorts = runCatching { store.getValue<String>(sortsKey(sourceId)) }.getOrNull()
        val pins = runCatching { store.getValue<String>(pinsKey(sourceId)) }.getOrNull()
        return ChannelPreferencesV2(
            pinnedChannelIds = pins.decodeLines().filter(String::isNotBlank).toSet(),
            sorts = sorts.decodeLines().mapNotNull { line ->
                val separator = line.indexOf('\t')
                if (separator <= 0) return@mapNotNull null
                val channelId = line.substring(0, separator)
                val name = line.substring(separator + 1)
                val sort = ChannelTopicSort.entries.firstOrNull { it.name == name }
                    ?: return@mapNotNull null
                channelId to sort
            }.toMap(),
        )
    }

    override suspend fun saveChannelSort(
        sourceId: String,
        channelId: String,
        sort: ChannelTopicSort,
    ) {
        val store = settings ?: return
        val current = runCatching { store.getValue<String>(sortsKey(sourceId)) }
            .getOrNull().decodeLines().filter(String::isNotBlank).toMutableList()
        current.removeAll { it.substringBefore('\t') == channelId }
        current.add("$channelId\t${sort.name}")
        runCatching { store.saveValue(sortsKey(sourceId), current.joinToString("\n")) }
    }

    override suspend fun saveChannelPin(
        sourceId: String,
        channelId: String,
        pinned: Boolean,
    ) {
        val store = settings ?: return
        val current = runCatching { store.getValue<String>(pinsKey(sourceId)) }
            .getOrNull().decodeLines().filter(String::isNotBlank).toMutableSet()
        if (pinned) current.add(channelId) else current.remove(channelId)
        runCatching { store.saveValue(pinsKey(sourceId), current.joinToString("\n")) }
    }

    private fun sortsKey(sourceId: String): String = "v2.channel.sorts.$sourceId"

    private fun pinsKey(sourceId: String): String = "v2.channel.pinned.$sourceId"

    override suspend fun forumDetail(
        sourceId: String,
        channelId: String,
    ): Result<ChannelDetailV2?> {
        val connector = registry?.forumDetail(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 不支持板块详情"),
            )
        return connector.getForumDetail(channelId).map { detail ->
            detail.toChannelDetailV2(nowMs())
        }
    }
}

/** Maps a domain channel and its real sub-channel tree without inventing fields. */
internal fun Channel.toChannelItemV2(): ChannelItemV2 = ChannelItemV2(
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
    children = children.map { it.toChannelItemV2() },
    isFollowed = isFollowed,
)

private fun List<Channel>.flattenedChannels(): List<Channel> =
    flatMap { channel -> listOf(channel) + channel.children.flattenedChannels() }

/** Maps the read-only forum payload one-to-one; missing values stay absent. */
internal fun ForumDetail.toChannelDetailV2(nowMs: Long): ChannelDetailV2 = ChannelDetailV2(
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
    members = members.map { it.toChannelMemberV2() },
    threads = threads.map { it.toChannelTopicV2(nowMs) },
)

internal fun ForumMember.toChannelMemberV2(): ChannelMemberV2 = ChannelMemberV2(
    userId = userId,
    name = name,
    avatarUrl = avatarUrl?.takeIf { it.isNotBlank() },
    level = level,
)

private fun String?.decodeLines(): List<String> =
    this?.takeIf(String::isNotBlank)?.split('\n') ?: emptyList()

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
