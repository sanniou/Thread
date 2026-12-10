package ai.saniou.thread.feature.channels

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.SourceCapabilities
import androidx.compose.runtime.Immutable

/**
 * Catalog models and the pure tree/group helpers the Channels page renders.
 *
 * Extracted from `ChannelState.kt` so the page state file stays about state and events; the
 * grouping/nesting rules are unchanged and stay pure.
 */

/** One source as the channel browser sees it. Capabilities are never re-derived in the page. */
@Immutable
data class ChannelSource(
    val id: String,
    val name: String,
    val accent: ThreadSource,
    val capabilities: SourceCapabilities = SourceCapabilities.Default,
    /**
     * True when the wired connector registry actually has a `ForumDetailConnector`
     * for this source. This is connector existence, not a declared capability, so
     * the page never renders a detail action that would fail at the port.
     */
    val supportsForumDetail: Boolean = false,
    /** True when the wired registry has a real `ChannelFollowConnector` for this source. */
    val supportsChannelFollow: Boolean = false,
    /**
     * True when the reader can keep a **local** 我的关注 for this source.
     *
     * Set for NMB, whose site has no follow endpoint; the list is the reader's own ordered
     * set and every write reports whether it landed. A source with a real follow connector
     * keeps using it ([supportsChannelFollow]) and does not need this flag.
     */
    val supportsLocalFavorite: Boolean = false,
    /** True when the wired registry has a real `TopicHubConnector` for this source. */
    val supportsTopicHub: Boolean = false,
    /**
     * True when the wired registry holds a real in-forum search connector
     * (`searchChannelPage`). The topics pane then offers 「吧内搜索」; without it the
     * entry is absent rather than broken.
     */
    val supportsInChannelSearch: Boolean = false,
    /** True when the registry holds a real `ForumRuleConnector` for this source. */
    val supportsForumRules: Boolean = false,
    /** True when the registry holds a real `ChannelSignConnector` (签到 / 一键签到). */
    val supportsChannelSign: Boolean = false,
    /** True when the registry holds a real `ChannelTopicsConnector` (sort / essence chips). */
    val supportsChannelSort: Boolean = false,
    /** True when the registry holds a real `ChannelRosterConnector` (吧务). */
    val supportsChannelRoster: Boolean = false,
    /** True when the registry holds a real `ChannelNotifyLevelConnector` (订阅级别). */
    val supportsChannelNotifyLevel: Boolean = false,
    /**
     * The instance's public web root, exactly as the source declares it (`Source.publicBaseUrl`).
     *
     * Empty means “this source has no public web address” — the board share stays hidden
     * instead of a guessed host. Discourse returns its configured base URL here; Tieba keeps
     * its web forum host in [channelShareUrl].
     */
    val publicBaseUrl: String = "",
)

/**
 * One channel in the source catalog.
 *
 * [children] is the real sub-channel tree where the connector exposes one (Discourse
 * categories). Flat connectors keep [parentId] so the presentation tree can still nest
 * entries without inventing a hierarchy in the page.
 */
@Immutable
data class ChannelItem(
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
    /** Real channel chrome from the catalog; null/blank means the source did not send it. */
    val color: String? = null,
    val emoji: String? = null,
    val logoUrl: String? = null,
    val bannerUrl: String? = null,
    val children: List<ChannelItem> = emptyList(),
    /** Catalog-provided follow state; `null` means the source did not report it. */
    val isFollowed: Boolean? = null,
    /**
     * Category slug as the source declared it (`Channel.slug`); Discourse needs it to build
     * `/c/{slug}/{id}`. Null keeps the board unshareable rather than guessing a path.
     */
    val slug: String? = null,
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
data class ChannelGroup(
    val id: String,
    val name: String,
    val channels: List<ChannelItem>,
) {
    val channelCount: Int
        get() = channels.sumOf { it.flattenedCount() }
}

internal const val UNGROUPED = "未分组"

/**
 * Builds presentation groups from a source catalog. Flat connectors that only carry
 * `parentId` are nested here; connectors that already build a tree keep their children.
 * Group order follows repository order so the connector stays in charge of ranking.
 */
internal fun List<ChannelItem>.toChannelGroups(): List<ChannelGroup> =
    nestChannelTree()
        .groupBy { it.groupName.ifBlank { UNGROUPED } }
        .map { (name, channels) ->
            ChannelGroup(id = name, name = name, channels = channels)
        }

private fun List<ChannelItem>.nestChannelTree(): List<ChannelItem> {
    val ids = mapTo(HashSet()) { it.id }
    val childrenByParent = filter { channel ->
        val parentId = channel.parentId
        parentId != null && parentId in ids && parentId != channel.id
    }.groupBy { it.parentId.orEmpty() }
    if (childrenByParent.isEmpty()) return this

    val childIds = childrenByParent.values.flatten().mapTo(HashSet()) { it.id }

    fun attach(channel: ChannelItem, seen: Set<String>): ChannelItem {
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

internal fun ChannelItem.filteredBy(query: String): ChannelItem? {
    val selfMatches = title.contains(query, ignoreCase = true) ||
        name.contains(query, ignoreCase = true) ||
        description.contains(query, ignoreCase = true)
    if (selfMatches) return this
    val matchingChildren = children.mapNotNull { it.filteredBy(query) }
    return if (matchingChildren.isEmpty()) null else copy(children = matchingChildren)
}

internal fun ChannelItem.containsChannel(id: String): Boolean =
    this.id == id || children.any { it.containsChannel(id) }

internal fun List<ChannelItem>.findChannel(id: String): ChannelItem? {
    forEach { channel ->
        if (channel.id == id) return channel
        channel.children.findChannel(id)?.let { return it }
    }
    return null
}

internal fun ChannelItem.flattenedCount(): Int = 1 + children.sumOf { it.flattenedCount() }
