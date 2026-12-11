package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.SearchHitPage
import ai.saniou.thread.domain.model.search.SearchMode
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.model.search.GlobalSearchType
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.search.SearchChannel
import ai.saniou.thread.feature.search.SearchMedia
import ai.saniou.thread.feature.search.SearchPageData
import ai.saniou.thread.feature.search.SearchPost
import ai.saniou.thread.feature.search.SearchRequest
import ai.saniou.thread.feature.search.SearchSourceIssueKind
import ai.saniou.thread.feature.search.SearchSourceIssue
import ai.saniou.thread.feature.search.SearchTab
import ai.saniou.thread.feature.search.SearchTag
import ai.saniou.thread.feature.search.SearchTopic
import ai.saniou.thread.feature.search.SearchUser
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.nmb.NmbSource
import ai.saniou.thread.data.source.tieba.TiebaSource

/**
 * Turns one source's real payload into the Search page's rows.
 *
 * Kept out of [DomainSearchDependencies] because the mapping is the part that has to be
 * exact (highlight markup, media strip, user enrichment, local-cache labelling) and it is
 * shared by the token path, the grouped path and the local path. A mapper never invents a
 * field: a source that reports no media produces an empty strip, no `intro` produces no
 * intro line, and only a cache-backed hit is labelled 本地缓存.
 */
internal class SearchResultMapper(
    private val nowMs: () -> Long,
) {
    fun topicsOf(
        page: SearchHitPage,
        source: Source,
        accent: ThreadSource,
        isLocal: Boolean = false,
    ): List<SearchTopic> = page.topics.items.map {
        it.toSearchTopic(source, accent, nowMs(), isLocal)
    }

    fun postsOf(
        page: SearchHitPage,
        source: Source,
        accent: ThreadSource,
        topicTitles: Map<String, String>,
        isLocal: Boolean = false,
    ): List<SearchPost> = page.posts.map { it.toSearchPost(source, accent, topicTitles, isLocal) }

    fun usersOf(
        page: SearchHitPage,
        source: Source,
        accent: ThreadSource,
    ): List<SearchUser> = page.users.map { it.toSearchUser(source, accent) }

    fun channelsOf(
        page: SearchHitPage,
        source: Source,
        accent: ThreadSource,
    ): List<SearchChannel> = page.channels.map { it.toSearchChannel(source, accent) }

    fun tagsOf(
        page: SearchHitPage,
        source: Source,
        accent: ThreadSource,
    ): List<SearchTag> = page.tags.mapNotNull { it.toSearchTag(source, accent) }

    /** The grouped payload Discourse returns from `/search.json` (and the semantic twin). */
    fun groupedTopicsOf(
        grouped: ForumSearchResult,
        source: Source,
        accent: ThreadSource,
    ): List<SearchTopic> = grouped.topics.map { it.toSearchTopic(source, accent, nowMs(), false) }

    fun groupedPostsOf(
        grouped: ForumSearchResult,
        source: Source,
        accent: ThreadSource,
        topicTitles: Map<String, String>,
    ): List<SearchPost> = grouped.posts.map { post ->
        val sourceId = post.sourceId?.takeIf { it.isNotBlank() } ?: source.id
        SearchPost(
            id = post.id,
            topicId = post.topicId,
            sourceId = sourceId,
            sourceName = source.name,
            topicTitle = topicTitles["$sourceId:${post.topicId}"],
            excerpt = post.content.plainExcerpt(),
            authorName = post.author.displayAuthorName(source.capabilities),
            showAuthorAvatar = source.capabilities.supportsAuthorAvatars,
            timeLabel = relativeTimeLabel(nowMs(), post.createdAt.toEpochMilliseconds()),
            accent = accent,
            // Discourse's post blurb is markup with `<b>` spans; keep it verbatim.
            excerptMarkup = post.content.takeIf { it.containsMarkup() },
            media = post.images.map { it.toSearchMedia() }.take(MEDIA_LIMIT),
        )
    }

    fun groupedUsersOf(
        grouped: ForumSearchResult,
        source: Source,
        accent: ThreadSource,
    ): List<SearchUser> = grouped.users.mapNotNull { user ->
        val id = user.id.ifBlank { user.name }
        if (id.isBlank()) return@mapNotNull null
        SearchUser(
            id = id,
            sourceId = source.id,
            sourceName = source.name,
            name = user.name.ifBlank { id },
            accent = accent,
            avatarUrl = user.avatar,
        )
    }

    fun groupedChannelsOf(
        grouped: ForumSearchResult,
        source: Source,
        accent: ThreadSource,
    ): List<SearchChannel> = grouped.categories.map { it.toSearchChannel(source, accent) }

    fun groupedTagsOf(
        grouped: ForumSearchResult,
        source: Source,
        accent: ThreadSource,
    ): List<SearchTag> = grouped.tags.mapNotNull { it.toSearchTag(source, accent) }

    private fun Topic.toSearchTopic(
        fallbackSource: Source,
        accent: ThreadSource,
        now: Long,
        isLocal: Boolean,
    ): SearchTopic {
        val sourceId = sourceId.ifBlank { fallbackSource.id }
        return SearchTopic(
            id = id,
            sourceId = sourceId,
            sourceName = sourceName.ifBlank { fallbackSource.name },
            title = titleOf().displayTitle(fallbackSource.capabilities),
            excerpt = (summary?.takeIf { it.isNotBlank() } ?: content).plainExcerpt(),
            usesPlaceholderSentinels = fallbackSource.capabilities.usesPlaceholderSentinels,
            authorName = author.displayAuthorName(fallbackSource.capabilities),
            showAuthorAvatar = fallbackSource.capabilities.supportsAuthorAvatars,
            replyCount = commentCount,
            channelId = channelId,
            channelName = channelName,
            timeLabel = relativeTimeLabel(now, createdAt.toEpochMilliseconds()),
            link = sourceUrl,
            accent = accent,
            excerptMarkup = content.takeIf { it.containsMarkup() },
            media = images.map { it.toSearchMedia() }.take(MEDIA_LIMIT),
            isLocal = isLocal,
        )
    }

    private fun Comment.toSearchPost(
        source: Source,
        accent: ThreadSource,
        topicTitles: Map<String, String>,
        isLocal: Boolean,
    ): SearchPost = SearchPost(
        id = id,
        topicId = topicId,
        sourceId = sourceId?.takeIf { it.isNotBlank() } ?: source.id,
        sourceName = source.name,
        topicTitle = topicTitles["${sourceId ?: source.id}:$topicId"],
        excerpt = content.plainExcerpt(),
        authorName = author.displayAuthorName(source.capabilities),
        showAuthorAvatar = source.capabilities.supportsAuthorAvatars,
        timeLabel = relativeTimeLabel(nowMs(), createdAt.toEpochMilliseconds()),
        accent = accent,
        excerptMarkup = content.takeIf { it.containsMarkup() },
        media = images.map { it.toSearchMedia() }.take(MEDIA_LIMIT),
        isLocal = isLocal,
    )

    private fun Author.toSearchUser(
        source: Source,
        accent: ThreadSource,
    ): SearchUser = SearchUser(
        id = id.ifBlank { name },
        sourceId = source.id,
        sourceName = source.name,
        name = name.ifBlank { id },
        accent = accent,
        // Only source-reported enrichment survives; nothing is synthesised from rank.
        level = level,
        avatarUrl = avatar,
        intro = intro?.plainExcerpt(60),
    )

    private fun Channel.toSearchChannel(
        source: Source,
        accent: ThreadSource,
    ): SearchChannel = SearchChannel(
        id = id,
        sourceId = source.id,
        sourceName = source.name,
        name = (displayName ?: name).ifBlank { id },
        description = descriptionText.orEmpty().plainExcerpt(120),
        accent = accent,
    )

    private fun String.toSearchTag(
        source: Source,
        accent: ThreadSource,
    ): SearchTag? {
        val value = trim()
        if (value.isBlank()) return null
        return SearchTag(
            tag = value,
            sourceId = source.id,
            sourceName = source.name,
            accent = accent,
        )
    }

    private fun Image.toSearchMedia(): SearchMedia = SearchMedia(
        url = originalUrl,
        thumbnailUrl = thumbnailUrl?.takeIf { it.isNotBlank() },
        isVideo = (extension ?: "").lowercase() in VIDEO_EXTENSIONS,
    )

    private fun Topic.titleOf(): String = title?.takeIf { it.isNotBlank() }
        ?: content.lineSequence().firstOrNull()?.trim().orEmpty().take(80)

    private companion object {
        const val MEDIA_LIMIT = 3
        val VIDEO_EXTENSIONS = setOf("mp4", "mov", "webm", "m4v", "avi")
    }
}

internal fun String.containsMarkup(): Boolean =
    contains("<b>") || contains("<strong>") || contains("<em>") || contains("<i>") ||
        contains("<a ") || contains("<br") || contains("<details") ||
        contains("search-highlight")

internal fun String.plainExcerpt(limit: Int = 160): String = replace(Regex("<[^>]+>"), " ")
    .replace(Regex("\\s+"), " ")
    .trim()
    .take(limit)

/** Page request for one tab; the fingerprint carries everything that changes the set. */
internal fun searchPageRequest(
    query: String,
    tab: SearchTab,
    spec: SearchSpec,
    token: PageToken?,
    limit: Int,
): PageRequest = PageRequest(
    anchor = token?.let(PageAnchor::After) ?: PageAnchor.Start,
    limit = limit,
    queryFingerprint = pagingQueryFingerprint(
        "keyword" to query,
        "tab" to tab.name,
        "type" to (spec.typeFilter ?: tab.typeFilterOf()).value,
        "sort" to spec.sort.name,
        "mode" to spec.mode.name,
        "filters" to spec.filters.fingerprint(),
    ),
)

/** Which server-side result family a tab asks for. */
internal fun SearchTab.typeFilterOf(): SearchTypeFilter = when (this) {
    SearchTab.All, SearchTab.Topics -> SearchTypeFilter.TOPIC
    SearchTab.Posts -> SearchTypeFilter.POST
    SearchTab.Users -> SearchTypeFilter.USER
    SearchTab.Tags -> SearchTypeFilter.TAG
}

/** Which cache family a local tab asks for. */
internal fun SearchTab.localTypes(): Set<GlobalSearchType> = when (this) {
    SearchTab.All -> setOf(GlobalSearchType.TOPIC, GlobalSearchType.COMMENT)
    SearchTab.Topics -> setOf(GlobalSearchType.TOPIC)
    SearchTab.Posts -> setOf(GlobalSearchType.COMMENT)
    SearchTab.Users, SearchTab.Tags -> emptySet()
}

internal fun ForumSearchRequest.withPage(page: Int): ForumSearchRequest =
    copy(page = page)
