package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.feature.feed.FeedItem
import androidx.compose.runtime.Immutable

/**
 * One topic row inside a channel.
 *
 * [feed] is produced by the same mapper the aggregated feed uses, so title fallback,
 * excerpt, author, reply count and relative time never drift between the two surfaces.
 * [pinned] is reserved for connectors that expose it; the domain [Topic] has no pin
 * flag today, so the production adapter maps it as `false` (reported, not faked).
 */
@Immutable
data class ChannelTopic(
    val topicId: String,
    val feed: FeedItem,
    val pinned: Boolean = false,
    /**
     * The topic's own first picture, as the payload reported it.
     *
     * The rows used to paint the *channel's* logo on every topic because the feed row carries
     * no image at all — the same board artwork repeated down the list. A topic with a real
     * image now shows it; a topic without one keeps the author's initials disc instead of
     * borrowing the board's logo, so the list never claims a cover the thread does not have.
     */
    val coverUrl: String? = null,
) {
    val id: String
        get() = feed.id
}

/** One bounded page of channel topics plus the opaque token for the next page. */
@Immutable
data class ChannelTopicPage(
    val items: List<ChannelTopic>,
    val nextToken: PageToken? = null,
    val hasMore: Boolean = nextToken != null,
    val totalItems: Long? = null,
    val totalPages: Long? = null,
    /** First-page side payload reported by the source's browse connector; null otherwise. */
    val meta: ai.saniou.thread.domain.source.ChannelBrowseMeta? = null,
    /** Rows this page dropped because a local content-block rule matched them. */
    val hiddenBlocked: Int = 0,
)

/** One real topic aggregation hub offered by the source's topic tab. */
@Immutable
data class ChannelTopicHub(
    val id: String,
    val name: String,
    val description: String = "",
    val channelName: String = "",
)

enum class ChannelTopicHubPickerPhase { Loading, Ready, Error }

/** Topic-hub picker state; its presence is exactly "the sheet is open". */
@Immutable
data class ChannelTopicHubPicker(
    val items: List<ChannelTopicHub> = emptyList(),
    val phase: ChannelTopicHubPickerPhase = ChannelTopicHubPickerPhase.Loading,
    val error: String? = null,
)

enum class ChannelCatalogPhase { Loading, Refreshing, Ready, Error }

enum class ChannelTopicsPhase { Idle, Loading, Refreshing, LoadingMore, Ready }

/** In-forum search lifecycle; independent of the channel topic pager. */
enum class ChannelSearchPhase { Idle, Loading, LoadingMore, Ready }

/**
 * The single immutable state of the Channels page.
 *
 * The page never derives source identity, capabilities or grouping on its own; all of
 * that is precomputed here by [ChannelReducer] from repository emissions.
 */
@Immutable
data class ChannelState(
    val sources: List<ChannelSource> = emptyList(),
    val selectedSourceId: String? = null,
    val groups: List<ChannelGroup> = emptyList(),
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
    val catalogPhase: ChannelCatalogPhase = ChannelCatalogPhase.Loading,
    val catalogError: String? = null,
    val topics: List<ChannelTopic> = emptyList(),
    /** Roving keyboard cursor for the topic list (J/K); reducer state. */
    val focusedTopicId: String? = null,
    val topicsPhase: ChannelTopicsPhase = ChannelTopicsPhase.Idle,
    val topicsError: String? = null,
    /** Topic rows hidden by local content-block rules on the current read. */
    val blockedCount: Int = 0,
    val loadMoreError: String? = null,
    val bannerMessage: String? = null,
    /**
     * A failed local preference write (pin/sort).
     *
     * Kept apart from [bannerMessage] because the write fails *while* the same event also
     * starts a topic reload, and a reload clears [bannerMessage] (it describes the old read).
     * This one describes a stored value, so it must survive until the reader dismisses it or
     * the next successful write replaces it — otherwise the failure would flash and vanish.
     */
    val preferencesError: String? = null,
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
    val detail: ChannelDetail? = null,
    val detailPhase: ChannelDetailPhase = ChannelDetailPhase.Idle,
    val detailError: String? = null,
    /** Channel whose follow request is in flight; null when idle. */
    val followPendingChannelId: String? = null,
    /** Channel awaiting the unfollow confirmation sheet; null when closed. */
    val followConfirmChannelId: String? = null,
    val followError: String? = null,
    /** Open topic-hub picker; null keeps the sheet closed. */
    val topicHubPicker: ChannelTopicHubPicker? = null,
    /** In-forum search term; blank means the pane shows the normal channel topics. */
    val searchQuery: String = "",
    val searchSubmitted: String = "",
    val searchResults: List<ChannelTopic> = emptyList(),
    val searchPhase: ChannelSearchPhase = ChannelSearchPhase.Idle,
    val searchError: String? = null,
    val searchToken: PageToken? = null,
    val searchHasMore: Boolean = false,
    /** Forum-family state: browse axes, sign state, pins and the forum sheets. */
    val forums: ChannelForumsState = ChannelForumsState(),
) {
    val selectedSource: ChannelSource?
        get() = sources.firstOrNull { it.id == selectedSourceId }

    val selectedChannel: ChannelItem?
        get() = selectedChannelId?.let(::channel)

    /**
     * Canonical public URL of [channel], or null when the source does not address it.
     *
     * Derived from what the source declares ([ChannelSource.publicBaseUrl], the catalog's
     * `slug`/`name`) and the source family — see [channelShareUrl]. The page hides 分享
     * when this is null, so no button can end up with nothing to share.
     */
    fun shareUrlFor(channel: ChannelItem): String? = channelShareUrl(
        family = selectedSource?.accent,
        channelId = channel.id,
        channelName = channel.name,
        slug = channel.slug,
        publicBaseUrl = selectedSource?.publicBaseUrl.orEmpty(),
    )

    /** Share URL of the selected board; null keeps the share entry off the header. */
    val selectedChannelShareUrl: String?
        get() = selectedChannel?.let(::shareUrlFor)

    val selectedGroup: ChannelGroup?
        get() = selectedChannelId?.let { id ->
            groups.firstOrNull { group -> group.channels.any { it.containsChannel(id) } }
        }

    val hasActiveFilter: Boolean
        get() = filter.isNotBlank()

    val isCatalogLoading: Boolean
        get() = (catalogPhase == ChannelCatalogPhase.Loading ||
            catalogPhase == ChannelCatalogPhase.Refreshing) && groups.isEmpty()

    val isTopicsLoading: Boolean
        get() = topicsPhase == ChannelTopicsPhase.Loading && topics.isEmpty()

    /** Groups narrowed by the client-side title filter; expansion is applied by the page. */
    val visibleGroups: List<ChannelGroup>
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
    fun catalogEmptyReason(): ThreadEmptyReason? = when {
        visibleGroups.isNotEmpty() -> null
        isCatalogLoading -> null
        catalogPhase == ChannelCatalogPhase.Error -> ThreadEmptyReason.Error
        groups.isNotEmpty() && hasActiveFilter -> ThreadEmptyReason.FilteredEmpty
        else -> ThreadEmptyReason.NoContent
    }

    /** C16 reason for an empty topic pane; null while loading or when rows exist. */
    fun topicsEmptyReason(): ThreadEmptyReason? = when {
        topics.isNotEmpty() -> null
        topicsPhase == ChannelTopicsPhase.Loading ||
            topicsPhase == ChannelTopicsPhase.Refreshing -> null
        topicsError != null -> ThreadEmptyReason.Error
        else -> ThreadEmptyReason.NoContent
    }

    fun channel(id: String): ChannelItem? =
        groups.firstNotNullOfOrNull { group -> group.channels.findChannel(id) }

    fun group(id: String): ChannelGroup? = groups.firstOrNull { it.id == id }

    fun topic(topicId: String): ChannelTopic? = topics.firstOrNull { it.topicId == topicId }

    fun detailTopic(topicId: String): ChannelTopic? =
        detail?.threads?.firstOrNull { it.topicId == topicId }

    val isDetailOpen: Boolean
        get() = detailChannelId != null

    /** True when the sheet should render rows; false while loading or after failure. */
    val hasDetailRows: Boolean
        get() = detail != null && detailPhase == ChannelDetailPhase.Ready

    /** Real follow state for [channelId]: the open detail wins over catalog metadata. */
    fun isChannelFollowed(channelId: String): Boolean? {
        val reported = if (detailChannelId == channelId) {
            detail?.isFollowed
        } else {
            channel(channelId)?.isFollowed
        }
        return reported
            ?: channelId.takeIf { it in forums.favoriteChannelIds }?.let { true }
    }

    /** True when this source can toggle 关注 at all: a real connector or the local list. */
    val supportsFollowActions: Boolean
        get() = selectedSource?.let {
            it.supportsChannelFollow || it.supportsLocalFavorite
        } == true

    fun isFollowPending(channelId: String): Boolean = followPendingChannelId == channelId

    val isTopicHubPickerOpen: Boolean
        get() = topicHubPicker != null

    /** True while the pane shows search results instead of the channel's own topics. */
    val isSearching: Boolean
        get() = searchSubmitted.isNotBlank()

    /** Rows the topics pane should render: search hits while searching, else topics. */
    val paneTopics: List<ChannelTopic>
        get() = if (isSearching) searchResults else topics

    val supportsSearch: Boolean
        get() = selectedSource?.supportsInChannelSearch == true
}

/** Page events. Every mutation flows through [ChannelReducer]. */
sealed interface ChannelEvent {
    data class SourcesLoaded(
        val sources: List<ChannelSource>,
        val preferredSourceId: String? = null,
    ) : ChannelEvent

    data class SelectSource(val sourceId: String) : ChannelEvent

    data class ChannelsObserved(
        val sourceId: String,
        val channels: List<ChannelItem>,
    ) : ChannelEvent

    data class ChannelsObserveFailed(val sourceId: String, val message: String) : ChannelEvent

    data object Refresh : ChannelEvent

    data class ChannelsRefreshFinished(val sourceId: String) : ChannelEvent

    data class ChannelsRefreshFailed(val sourceId: String, val message: String) : ChannelEvent

    data class ToggleGroup(val groupId: String) : ChannelEvent

    data class ToggleChannelChildren(val channelId: String) : ChannelEvent

    data class SelectChannel(val channelId: String) : ChannelEvent

    /**
     * Selects a channel named by a route. Applied immediately when the catalog
     * already knows the id; otherwise remembered in
     * [ChannelState.pendingChannelId] and applied by the next catalog arrival.
     */
    data class SelectChannelById(val channelId: String) : ChannelEvent

    data object ShowChannelList : ChannelEvent

    data class FilterChanged(val query: String) : ChannelEvent

    data object RefreshTopics : ChannelEvent

    data object LoadMore : ChannelEvent

    data object Retry : ChannelEvent

    data class TopicsLoaded(
        val sourceId: String,
        val channelId: String,
        val token: PageToken?,
        val append: Boolean,
        val page: ChannelTopicPage,
    ) : ChannelEvent

    data class TopicsFailed(
        val sourceId: String,
        val channelId: String,
        val append: Boolean,
        val message: String,
        val staleToken: Boolean = false,
    ) : ChannelEvent

    data object DismissBanner : ChannelEvent

    data class OpenTopic(val topicId: String) : ChannelEvent

    // ---- Roving topic cursor (J/K, Home/End, Enter/O) ----
    data object FocusTopicNext : ChannelEvent
    data object FocusTopicPrevious : ChannelEvent
    data object FocusTopicFirst : ChannelEvent
    data object FocusTopicLast : ChannelEvent
    data object OpenFocusedTopic : ChannelEvent

    /** Opens the forum-detail sheet for [channelId] and requests its real payload. */
    data class OpenChannelDetail(val channelId: String) : ChannelEvent

    data object CloseChannelDetail : ChannelEvent

    data object RetryChannelDetail : ChannelEvent

    data class ChannelDetailLoaded(
        val channelId: String,
        val detail: ChannelDetail?,
    ) : ChannelEvent

    data class ChannelDetailFailed(val channelId: String, val message: String) : ChannelEvent

    /** Hot thread inside the open detail sheet; opens the existing thread route. */
    data class OpenChannelDetailThread(val topicId: String) : ChannelEvent

    /** Toggles follow; a followed channel opens the confirm sheet before unfollowing. */
    data class ToggleChannelFollow(val channelId: String) : ChannelEvent

    /** Moves a local favorite one step inside 我的关注. */
    data class MoveChannelFavorite(val channelId: String, val up: Boolean) : ChannelEvent

    data object ConfirmChannelFollow : ChannelEvent

    data object CancelChannelFollow : ChannelEvent

    data class ChannelFollowSucceeded(
        val channelId: String,
        val followed: Boolean,
        val message: String? = null,
    ) : ChannelEvent

    data class ChannelFollowFailed(val channelId: String, val message: String) : ChannelEvent

    /**
     * Shares the board's canonical URL through the platform share surface.
     *
     * The header only renders the entry when [ChannelState.shareUrlFor] answers, and the
     * reducer repeats that gate: a board a source cannot address never reaches the port.
     */
    data class ShareChannel(val channelId: String) : ChannelEvent

    /** What the share port answered: its own message, or the reason it refused. */
    data class ShareChannelFinished(val message: String) : ChannelEvent

    /** Opens the real topic-hub picker for the selected source. */
    data object OpenTopicHubs : ChannelEvent

    data object CloseTopicHubs : ChannelEvent

    data class TopicHubsLoaded(
        val sourceId: String,
        val hubs: List<ChannelTopicHub>,
    ) : ChannelEvent

    data class TopicHubsFailed(val sourceId: String, val message: String) : ChannelEvent

    data class OpenTopicHub(val hub: ChannelTopicHub) : ChannelEvent

    /** Types into the in-forum search field; [ChannelEvent.SubmitSearch] starts the read. */
    data class SearchQueryChanged(val query: String) : ChannelEvent

    data object SubmitSearch : ChannelEvent

    data object ClearSearch : ChannelEvent

    data object LoadMoreSearch : ChannelEvent

    data class SearchLoaded(
        val sourceId: String,
        val channelId: String,
        val token: PageToken?,
        val append: Boolean,
        val page: ChannelTopicPage,
    ) : ChannelEvent

    data class SearchFailed(
        val sourceId: String,
        val channelId: String,
        val append: Boolean,
        val message: String,
        val staleToken: Boolean = false,
    ) : ChannelEvent
}

/** One-shot side effects executed by [ChannelStore]; the reducer itself stays pure. */
sealed interface ChannelEffect {
    data class ObserveChannels(val sourceId: String) : ChannelEffect

    data class RefreshChannels(val sourceId: String) : ChannelEffect

    data class LoadTopics(
        val sourceId: String,
        val channelId: String,
        val token: PageToken?,
        val append: Boolean,
    ) : ChannelEffect

    data class OpenThread(val topic: ChannelTopic) : ChannelEffect

    data class LoadChannelDetail(val sourceId: String, val channelId: String) : ChannelEffect

    data class SetChannelFollow(
        val sourceId: String,
        val channelId: String,
        val channelName: String,
        val follow: Boolean,
    ) : ChannelEffect

    /** Writes one **local** favorite (NMB 我的关注) through the settings store. */
    data class SetChannelFavorite(
        val sourceId: String,
        val channelId: String,
        val follow: Boolean,
    ) : ChannelEffect

    /** Persists the new position of one local favorite. */
    data class MoveChannelFavoriteEffect(
        val sourceId: String,
        val channelId: String,
        val up: Boolean,
    ) : ChannelEffect

    /** Hand one board's canonical URL to the platform share surface. */
    data class ShareChannel(val title: String, val link: String) : ChannelEffect

    data class LoadTopicHubs(val sourceId: String) : ChannelEffect

    data class OpenTopicHub(val hub: ChannelTopicHub) : ChannelEffect

    data class SearchChannel(
        val sourceId: String,
        val channelId: String,
        val channelName: String,
        val query: String,
        val token: PageToken?,
        val append: Boolean,
    ) : ChannelEffect
}

/** Reducer result; effects are ordered and executed after the state is committed. */
@Immutable
data class ChannelReduction(
    val state: ChannelState,
    val effects: List<ChannelEffect> = emptyList(),
)
