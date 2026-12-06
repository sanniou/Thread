package ai.saniou.thread.v2.channels

import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.feed.FeedItemV2
import androidx.compose.runtime.Immutable

/** One source as the channel browser sees it. Capabilities are never re-derived in the page. */
@Immutable
data class ChannelSourceV2(
    val id: String,
    val name: String,
    val accent: ThreadSourceV2,
    val capabilities: SourceCapabilities = SourceCapabilities.Default,
    /**
     * True when the wired connector registry actually has a `ForumDetailConnector`
     * for this source. This is connector existence, not a declared capability, so
     * the page never renders a detail action that would fail at the port.
     */
    val supportsForumDetail: Boolean = false,
    /** True when the wired registry has a real `ChannelFollowConnector` for this source. */
    val supportsChannelFollow: Boolean = false,
    /** True when the wired registry has a real `TopicHubConnector` for this source. */
    val supportsTopicHub: Boolean = false,
    /**
     * True when the wired registry holds a real in-forum search connector
     * (`searchChannelPage`). The topics pane then offers 「吧内搜索」; without it the
     * entry is absent rather than broken.
     */
    val supportsInChannelSearch: Boolean = false,
)

/**
 * One channel in the source catalog.
 *
 * [children] is the real sub-channel tree where the connector exposes one (Discourse
 * categories). Flat connectors keep [parentId] so the presentation tree can still nest
 * entries without inventing a hierarchy in the page.
 */
@Immutable
data class ChannelItemV2(
    val id: String,
    val name: String,
    val displayName: String? = null,
    val groupId: String = "",
    val groupName: String = "",
    val topicCount: Long? = null,
    val postCount: Long? = null,
    val description: String = "",
    val tag: String? = null,
    val parentId: String? = null,
    val sort: Long? = null,
    val canCreateTopic: Boolean? = null,
    val children: List<ChannelItemV2> = emptyList(),
    /** Catalog-provided follow state; `null` means the source did not report it. */
    val isFollowed: Boolean? = null,
) {
    val title: String
        get() = displayName?.takeIf { it.isNotBlank() } ?: name

    val isTimeline: Boolean
        get() = tag == "timeline"

    val hasChildren: Boolean
        get() = children.isNotEmpty()
}

/** One collapsible group of root channels (`Channel.groupName`). */
@Immutable
data class ChannelGroupV2(
    val id: String,
    val name: String,
    val channels: List<ChannelItemV2>,
) {
    val channelCount: Int
        get() = channels.sumOf { it.flattenedCount() }
}

/**
 * One topic row inside a channel.
 *
 * [feed] is produced by the same mapper the aggregated feed uses, so title fallback,
 * excerpt, author, reply count and relative time never drift between the two surfaces.
 * [pinned] is reserved for connectors that expose it; the domain [Topic] has no pin
 * flag today, so the production adapter maps it as `false` (reported, not faked).
 */
@Immutable
data class ChannelTopicV2(
    val topicId: String,
    val feed: FeedItemV2,
    val pinned: Boolean = false,
) {
    val id: String
        get() = feed.id
}

/** One bounded page of channel topics plus the opaque token for the next page. */
@Immutable
data class ChannelTopicPageV2(
    val items: List<ChannelTopicV2>,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = nextToken != null,
    val totalItems: Long? = null,
    val totalPages: Long? = null,
)

/** One real topic aggregation hub offered by the source's topic tab. */
@Immutable
data class ChannelTopicHubV2(
    val id: String,
    val name: String,
    val description: String = "",
    val channelName: String = "",
)

enum class ChannelTopicHubPickerPhaseV2 { Loading, Ready, Error }

/** Topic-hub picker state; its presence is exactly "the sheet is open". */
@Immutable
data class ChannelTopicHubPickerV2(
    val items: List<ChannelTopicHubV2> = emptyList(),
    val phase: ChannelTopicHubPickerPhaseV2 = ChannelTopicHubPickerPhaseV2.Loading,
    val error: String? = null,
)

enum class ChannelCatalogPhaseV2 { Loading, Refreshing, Ready, Error }

enum class ChannelTopicsPhaseV2 { Idle, Loading, Refreshing, LoadingMore, Ready }

/** In-forum search lifecycle; independent of the channel topic pager. */
enum class ChannelSearchPhaseV2 { Idle, Loading, LoadingMore, Ready }

/**
 * The single immutable state of the v2 Channels page.
 *
 * The page never derives source identity, capabilities or grouping on its own; all of
 * that is precomputed here by [ChannelReducerV2] from repository emissions.
 */
@Immutable
data class ChannelStateV2(
    val sources: List<ChannelSourceV2> = emptyList(),
    val selectedSourceId: String? = null,
    val groups: List<ChannelGroupV2> = emptyList(),
    val expandedGroupIds: Set<String> = emptySet(),
    val expandedChannelIds: Set<String> = emptySet(),
    val selectedChannelId: String? = null,
    /**
     * A channel id that arrived from a route before the catalog existed.
     *
     * A deep link names a channel by id, but the catalog (and therefore the
     * channel's existence) only arrives after the observation starts. Remembering
     * the id lets the reducer select it the moment the catalog proves it exists,
     * instead of opening the route on an empty list and leaving the reader to find
     * the board themselves.
     */
    val pendingChannelId: String? = null,
    val filter: String = "",
    val catalogPhase: ChannelCatalogPhaseV2 = ChannelCatalogPhaseV2.Loading,
    val catalogError: String? = null,
    val topics: List<ChannelTopicV2> = emptyList(),
    /** Roving keyboard cursor for the topic list (J/K); reducer state. */
    val focusedTopicId: String? = null,
    val topicsPhase: ChannelTopicsPhaseV2 = ChannelTopicsPhaseV2.Idle,
    val topicsError: String? = null,
    val loadMoreError: String? = null,
    val bannerMessage: String? = null,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = false,
    val totalItems: Long? = null,
    val totalPages: Long? = null,
    /** Phone-only: [false] shows the channel catalog, [true] the selected channel topics. */
    val mobileShowsTopics: Boolean = false,
    /** Guards the one automatic catalog refresh after an empty first emission. */
    val autoRefreshTried: Boolean = false,
    /** Channel whose forum-detail sheet is open; `null` keeps the sheet closed. */
    val detailChannelId: String? = null,
    val detail: ChannelDetailV2? = null,
    val detailPhase: ChannelDetailPhaseV2 = ChannelDetailPhaseV2.Idle,
    val detailError: String? = null,
    /** Channel whose follow request is in flight; null when idle. */
    val followPendingChannelId: String? = null,
    /** Channel awaiting the unfollow confirmation sheet; null when closed. */
    val followConfirmChannelId: String? = null,
    val followError: String? = null,
    /** Open topic-hub picker; null keeps the sheet closed. */
    val topicHubPicker: ChannelTopicHubPickerV2? = null,
    /** In-forum search term; blank means the pane shows the normal channel topics. */
    val searchQuery: String = "",
    val searchSubmitted: String = "",
    val searchResults: List<ChannelTopicV2> = emptyList(),
    val searchPhase: ChannelSearchPhaseV2 = ChannelSearchPhaseV2.Idle,
    val searchError: String? = null,
    val searchToken: PageToken? = null,
    val searchHasMore: Boolean = false,
) {
    val selectedSource: ChannelSourceV2?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    val selectedChannel: ChannelItemV2?
        get() = selectedChannelId?.let(::channel)

    val selectedGroup: ChannelGroupV2?
        get() = selectedChannelId?.let { id ->
            groups.firstOrNull { group -> group.channels.any { it.containsChannel(id) } }
        }

    val hasActiveFilter: Boolean
        get() = filter.isNotBlank()

    val isCatalogLoading: Boolean
        get() = (catalogPhase == ChannelCatalogPhaseV2.Loading ||
            catalogPhase == ChannelCatalogPhaseV2.Refreshing) && groups.isEmpty()

    val isTopicsLoading: Boolean
        get() = topicsPhase == ChannelTopicsPhaseV2.Loading && topics.isEmpty()

    /** Groups narrowed by the client-side title filter; expansion is applied by the page. */
    val visibleGroups: List<ChannelGroupV2>
        get() {
            val query = filter.trim()
            if (query.isEmpty()) return groups
            return groups.mapNotNull { group ->
                if (group.name.contains(query, ignoreCase = true)) {
                    group
                } else {
                    val matches = group.channels.mapNotNull { it.filteredBy(query) }
                    if (matches.isEmpty()) null else group.copy(channels = matches)
                }
            }
        }

    /** C16 reason for an empty channel catalog; null while loading or when rows exist. */
    fun catalogEmptyReason(): ThreadEmptyReasonV2? = when {
        visibleGroups.isNotEmpty() -> null
        isCatalogLoading -> null
        catalogPhase == ChannelCatalogPhaseV2.Error -> ThreadEmptyReasonV2.Error
        groups.isNotEmpty() && hasActiveFilter -> ThreadEmptyReasonV2.FilteredEmpty
        else -> ThreadEmptyReasonV2.NoContent
    }

    /** C16 reason for an empty topic pane; null while loading or when rows exist. */
    fun topicsEmptyReason(): ThreadEmptyReasonV2? = when {
        topics.isNotEmpty() -> null
        topicsPhase == ChannelTopicsPhaseV2.Loading ||
            topicsPhase == ChannelTopicsPhaseV2.Refreshing -> null
        topicsError != null -> ThreadEmptyReasonV2.Error
        else -> ThreadEmptyReasonV2.NoContent
    }

    fun channel(id: String): ChannelItemV2? =
        groups.firstNotNullOfOrNull { group -> group.channels.findChannel(id) }

    fun group(id: String): ChannelGroupV2? = groups.firstOrNull { it.id == id }

    fun topic(topicId: String): ChannelTopicV2? = topics.firstOrNull { it.topicId == topicId }

    fun detailTopic(topicId: String): ChannelTopicV2? =
        detail?.threads?.firstOrNull { it.topicId == topicId }

    val isDetailOpen: Boolean
        get() = detailChannelId != null

    /** True when the sheet should render rows; false while loading or after failure. */
    val hasDetailRows: Boolean
        get() = detail != null && detailPhase == ChannelDetailPhaseV2.Ready

    /** Real follow state for [channelId]: the open detail wins over catalog metadata. */
    fun isChannelFollowed(channelId: String): Boolean? =
        if (detailChannelId == channelId) detail?.isFollowed else channel(channelId)?.isFollowed

    fun isFollowPending(channelId: String): Boolean = followPendingChannelId == channelId

    val isTopicHubPickerOpen: Boolean
        get() = topicHubPicker != null

    /** True while the pane shows search results instead of the channel's own topics. */
    val isSearching: Boolean
        get() = searchSubmitted.isNotBlank()

    /** Rows the topics pane should render: search hits while searching, else topics. */
    val paneTopics: List<ChannelTopicV2>
        get() = if (isSearching) searchResults else topics

    val supportsSearch: Boolean
        get() = selectedSource?.supportsInChannelSearch == true
}

private const val UNGROUPED = "未分组"

/**
 * Builds presentation groups from a source catalog. Flat connectors that only carry
 * `parentId` are nested here; connectors that already build a tree keep their children.
 * Group order follows repository order so the connector stays in charge of ranking.
 */
internal fun List<ChannelItemV2>.toChannelGroupsV2(): List<ChannelGroupV2> =
    nestChannelTreeV2()
        .groupBy { it.groupName.ifBlank { UNGROUPED } }
        .map { (name, channels) ->
            ChannelGroupV2(id = name, name = name, channels = channels)
        }

private fun List<ChannelItemV2>.nestChannelTreeV2(): List<ChannelItemV2> {
    val ids = mapTo(HashSet()) { it.id }
    val childrenByParent = filter { channel ->
        val parentId = channel.parentId
        parentId != null && parentId in ids && parentId != channel.id
    }.groupBy { it.parentId.orEmpty() }
    if (childrenByParent.isEmpty()) return this

    val childIds = childrenByParent.values.flatten().mapTo(HashSet()) { it.id }

    fun attach(channel: ChannelItemV2, seen: Set<String>): ChannelItemV2 {
        val nested = childrenByParent[channel.id].orEmpty()
            .filterNot { it.id in seen }
            .map { attach(it, seen + it.id) }
        val existing = channel.children
            .filterNot { it.id in seen }
            .map { attach(it, seen + it.id) }
        return channel.copy(children = (existing + nested).distinctBy { it.id })
    }

    return filter { it.id !in childIds }.map { attach(it, setOf(it.id)) }
}

private fun ChannelItemV2.filteredBy(query: String): ChannelItemV2? {
    val selfMatches = title.contains(query, ignoreCase = true) ||
        name.contains(query, ignoreCase = true) ||
        description.contains(query, ignoreCase = true)
    if (selfMatches) return this
    val matchingChildren = children.mapNotNull { it.filteredBy(query) }
    return if (matchingChildren.isEmpty()) null else copy(children = matchingChildren)
}

private fun ChannelItemV2.containsChannel(id: String): Boolean =
    this.id == id || children.any { it.containsChannel(id) }

private fun List<ChannelItemV2>.findChannel(id: String): ChannelItemV2? {
    forEach { channel ->
        if (channel.id == id) return channel
        channel.children.findChannel(id)?.let { return it }
    }
    return null
}

private fun ChannelItemV2.flattenedCount(): Int = 1 + children.sumOf { it.flattenedCount() }

/** Page events. Every mutation flows through [ChannelReducerV2]. */
sealed interface ChannelEventV2 {
    data class SourcesLoaded(
        val sources: List<ChannelSourceV2>,
        val preferredSourceId: String? = null,
    ) : ChannelEventV2

    data class SelectSource(val sourceId: String) : ChannelEventV2

    data class ChannelsObserved(
        val sourceId: String,
        val channels: List<ChannelItemV2>,
    ) : ChannelEventV2

    data class ChannelsObserveFailed(val sourceId: String, val message: String) : ChannelEventV2

    data object Refresh : ChannelEventV2

    data class ChannelsRefreshFinished(val sourceId: String) : ChannelEventV2

    data class ChannelsRefreshFailed(val sourceId: String, val message: String) : ChannelEventV2

    data class ToggleGroup(val groupId: String) : ChannelEventV2

    data class ToggleChannelChildren(val channelId: String) : ChannelEventV2

    data class SelectChannel(val channelId: String) : ChannelEventV2

    /**
     * Selects a channel named by a route. Applied immediately when the catalog
     * already knows the id; otherwise remembered in
     * [ChannelStateV2.pendingChannelId] and applied by the next catalog arrival.
     */
    data class SelectChannelById(val channelId: String) : ChannelEventV2

    data object ShowChannelList : ChannelEventV2

    data class FilterChanged(val query: String) : ChannelEventV2

    data object RefreshTopics : ChannelEventV2

    data object LoadMore : ChannelEventV2

    data object Retry : ChannelEventV2

    data class TopicsLoaded(
        val sourceId: String,
        val channelId: String,
        val token: PageToken?,
        val append: Boolean,
        val page: ChannelTopicPageV2,
    ) : ChannelEventV2

    data class TopicsFailed(
        val sourceId: String,
        val channelId: String,
        val append: Boolean,
        val message: String,
        val staleToken: Boolean = false,
    ) : ChannelEventV2

    data object DismissBanner : ChannelEventV2

    data class OpenTopic(val topicId: String) : ChannelEventV2

    // ---- Roving topic cursor (J/K, Home/End, Enter/O) ----
    data object FocusTopicNext : ChannelEventV2
    data object FocusTopicPrevious : ChannelEventV2
    data object FocusTopicFirst : ChannelEventV2
    data object FocusTopicLast : ChannelEventV2
    data object OpenFocusedTopic : ChannelEventV2

    /** Opens the forum-detail sheet for [channelId] and requests its real payload. */
    data class OpenChannelDetail(val channelId: String) : ChannelEventV2

    data object CloseChannelDetail : ChannelEventV2

    data object RetryChannelDetail : ChannelEventV2

    data class ChannelDetailLoaded(
        val channelId: String,
        val detail: ChannelDetailV2?,
    ) : ChannelEventV2

    data class ChannelDetailFailed(val channelId: String, val message: String) : ChannelEventV2

    /** Hot thread inside the open detail sheet; opens the existing thread route. */
    data class OpenChannelDetailThread(val topicId: String) : ChannelEventV2

    /** Toggles follow; a followed channel opens the confirm sheet before unfollowing. */
    data class ToggleChannelFollow(val channelId: String) : ChannelEventV2

    data object ConfirmChannelFollow : ChannelEventV2

    data object CancelChannelFollow : ChannelEventV2

    data class ChannelFollowSucceeded(
        val channelId: String,
        val followed: Boolean,
        val message: String? = null,
    ) : ChannelEventV2

    data class ChannelFollowFailed(val channelId: String, val message: String) : ChannelEventV2

    /** Opens the real topic-hub picker for the selected source. */
    data object OpenTopicHubs : ChannelEventV2

    data object CloseTopicHubs : ChannelEventV2

    data class TopicHubsLoaded(
        val sourceId: String,
        val hubs: List<ChannelTopicHubV2>,
    ) : ChannelEventV2

    data class TopicHubsFailed(val sourceId: String, val message: String) : ChannelEventV2

    data class OpenTopicHub(val hub: ChannelTopicHubV2) : ChannelEventV2

    /** Types into the in-forum search field; [ChannelEventV2.SubmitSearch] starts the read. */
    data class SearchQueryChanged(val query: String) : ChannelEventV2

    data object SubmitSearch : ChannelEventV2

    data object ClearSearch : ChannelEventV2

    data object LoadMoreSearch : ChannelEventV2

    data class SearchLoaded(
        val sourceId: String,
        val channelId: String,
        val token: PageToken?,
        val append: Boolean,
        val page: ChannelTopicPageV2,
    ) : ChannelEventV2

    data class SearchFailed(
        val sourceId: String,
        val channelId: String,
        val append: Boolean,
        val message: String,
        val staleToken: Boolean = false,
    ) : ChannelEventV2
}

/** One-shot side effects executed by [ChannelStoreV2]; the reducer itself stays pure. */
sealed interface ChannelEffectV2 {
    data class ObserveChannels(val sourceId: String) : ChannelEffectV2

    data class RefreshChannels(val sourceId: String) : ChannelEffectV2

    data class LoadTopics(
        val sourceId: String,
        val channelId: String,
        val token: PageToken?,
        val append: Boolean,
    ) : ChannelEffectV2

    data class OpenThread(val topic: ChannelTopicV2) : ChannelEffectV2

    data class LoadChannelDetail(val sourceId: String, val channelId: String) : ChannelEffectV2

    data class SetChannelFollow(
        val sourceId: String,
        val channelId: String,
        val channelName: String,
        val follow: Boolean,
    ) : ChannelEffectV2

    data class LoadTopicHubs(val sourceId: String) : ChannelEffectV2

    data class OpenTopicHub(val hub: ChannelTopicHubV2) : ChannelEffectV2

    data class SearchChannel(
        val sourceId: String,
        val channelId: String,
        val channelName: String,
        val query: String,
        val token: PageToken?,
        val append: Boolean,
    ) : ChannelEffectV2
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class ChannelReductionV2(
    val state: ChannelStateV2,
    val effects: List<ChannelEffectV2> = emptyList(),
)
