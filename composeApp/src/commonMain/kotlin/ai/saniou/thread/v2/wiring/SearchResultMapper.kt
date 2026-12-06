package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.theme.ThreadSourceV2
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
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.search.SearchChannelV2
import ai.saniou.thread.v2.search.SearchMediaV2
import ai.saniou.thread.v2.search.SearchPageV2Data
import ai.saniou.thread.v2.search.SearchPostV2
import ai.saniou.thread.v2.search.SearchRequestV2
import ai.saniou.thread.v2.search.SearchSourceIssueKindV2
import ai.saniou.thread.v2.search.SearchSourceIssueV2
import ai.saniou.thread.v2.search.SearchTabV2
import ai.saniou.thread.v2.search.SearchTagV2
import ai.saniou.thread.v2.search.SearchTopicV2
import ai.saniou.thread.v2.search.SearchUserV2
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.nmb.NmbSource
import ai.saniou.thread.data.source.tieba.TiebaSource

/**
 * Turns one source's real payload into the Search page's rows.
 *
 * Kept out of [DomainSearchDependenciesV2] because the mapping is the part that has to be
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
        accent: ThreadSourceV2,
        isLocal: Boolean = false,
    ): List<SearchTopicV2> = page.topics.items.map {
        it.toSearchTopic(source, accent, nowMs(), isLocal)
    }

    fun postsOf(
        page: SearchHitPage,
        source: Source,
        accent: ThreadSourceV2,
        topicTitles: Map<String, String>,
        isLocal: Boolean = false,
    ): List<SearchPostV2> = page.posts.map { it.toSearchPost(source, accent, topicTitles, isLocal) }

    fun usersOf(
        page: SearchHitPage,
        source: Source,
        accent: ThreadSourceV2,
    ): List<SearchUserV2> = page.users.map { it.toSearchUser(source, accent) }

    fun channelsOf(
        page: SearchHitPage,
        source: Source,
        accent: ThreadSourceV2,
    ): List<SearchChannelV2> = page.channels.map { it.toSearchChannel(source, accent) }

    fun tagsOf(
        page: SearchHitPage,
        source: Source,
        accent: ThreadSourceV2,
    ): List<SearchTagV2> = page.tags.mapNotNull { it.toSearchTag(source, accent) }

    /** The grouped payload Discourse returns from `/search.json` (and the semantic twin). */
    fun groupedTopicsOf(
        grouped: ForumSearchResult,
        source: Source,
        accent: ThreadSourceV2,
    ): List<SearchTopicV2> = grouped.topics.map { it.toSearchTopic(source, accent, nowMs(), false) }

    fun groupedPostsOf(
        grouped: ForumSearchResult,
        source: Source,
        accent: ThreadSourceV2,
        topicTitles: Map<String, String>,
    ): List<SearchPostV2> = grouped.posts.map { post ->
        val sourceId = post.sourceId?.takeIf { it.isNotBlank() } ?: source.id
        SearchPostV2(
            id = post.id,
            topicId = post.topicId,
            sourceId = sourceId,
            sourceName = source.name,
            topicTitle = topicTitles["$sourceId:${post.topicId}"],
            excerpt = post.content.plainExcerpt(),
            authorName = post.author.name,
            timeLabel = relativeTimeLabelV2(nowMs(), post.createdAt.toEpochMilliseconds()),
            accent = accent,
            // Discourse's post blurb is markup with `<b>` spans; keep it verbatim.
            excerptMarkup = post.content.takeIf { it.containsMarkup() },
            media = post.images.map { it.toSearchMedia() }.take(MEDIA_LIMIT),
        )
    }

    fun groupedUsersOf(
        grouped: ForumSearchResult,
        source: Source,
        accent: ThreadSourceV2,
    ): List<SearchUserV2> = grouped.users.mapNotNull { user ->
        val id = user.id.ifBlank { user.name }
        if (id.isBlank()) return@mapNotNull null
        SearchUserV2(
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
        accent: ThreadSourceV2,
    ): List<SearchChannelV2> = grouped.categories.map { it.toSearchChannel(source, accent) }

    fun groupedTagsOf(
        grouped: ForumSearchResult,
        source: Source,
        accent: ThreadSourceV2,
    ): List<SearchTagV2> = grouped.tags.mapNotNull { it.toSearchTag(source, accent) }

    private fun Topic.toSearchTopic(
        fallbackSource: Source,
        accent: ThreadSourceV2,
        now: Long,
        isLocal: Boolean,
    ): SearchTopicV2 {
        val sourceId = sourceId.ifBlank { fallbackSource.id }
        return SearchTopicV2(
            id = id,
            sourceId = sourceId,
            sourceName = sourceName.ifBlank { fallbackSource.name },
            title = titleOf(),
            excerpt = (summary?.takeIf { it.isNotBlank() } ?: content).plainExcerpt(),
            authorName = author.name,
            replyCount = commentCount,
            channelId = channelId,
            channelName = channelName,
            timeLabel = relativeTimeLabelV2(now, createdAt.toEpochMilliseconds()),
            link = sourceUrl,
            accent = accent,
            excerptMarkup = content.takeIf { it.containsMarkup() },
            media = images.map { it.toSearchMedia() }.take(MEDIA_LIMIT),
            isLocal = isLocal,
        )
    }

    private fun Comment.toSearchPost(
        source: Source,
        accent: ThreadSourceV2,
        topicTitles: Map<String, String>,
        isLocal: Boolean,
    ): SearchPostV2 = SearchPostV2(
        id = id,
        topicId = topicId,
        sourceId = sourceId?.takeIf { it.isNotBlank() } ?: source.id,
        sourceName = source.name,
        topicTitle = topicTitles["${sourceId ?: source.id}:$topicId"],
        excerpt = content.plainExcerpt(),
        authorName = author.name,
        timeLabel = relativeTimeLabelV2(nowMs(), createdAt.toEpochMilliseconds()),
        accent = accent,
        excerptMarkup = content.takeIf { it.containsMarkup() },
        media = images.map { it.toSearchMedia() }.take(MEDIA_LIMIT),
        isLocal = isLocal,
    )

    private fun Author.toSearchUser(
        source: Source,
        accent: ThreadSourceV2,
    ): SearchUserV2 = SearchUserV2(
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
        accent: ThreadSourceV2,
    ): SearchChannelV2 = SearchChannelV2(
        id = id,
        sourceId = source.id,
        sourceName = source.name,
        name = (displayName ?: name).ifBlank { id },
        description = descriptionText.orEmpty().plainExcerpt(120),
        accent = accent,
    )

    private fun String.toSearchTag(
        source: Source,
        accent: ThreadSourceV2,
    ): SearchTagV2? {
        val value = trim()
        if (value.isBlank()) return null
        return SearchTagV2(
            tag = value,
            sourceId = source.id,
            sourceName = source.name,
            accent = accent,
        )
    }

    private fun Image.toSearchMedia(): SearchMediaV2 = SearchMediaV2(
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
    tab: SearchTabV2,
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
internal fun SearchTabV2.typeFilterOf(): SearchTypeFilter = when (this) {
    SearchTabV2.All, SearchTabV2.Topics -> SearchTypeFilter.TOPIC
    SearchTabV2.Posts -> SearchTypeFilter.POST
    SearchTabV2.Users -> SearchTypeFilter.USER
    SearchTabV2.Tags -> SearchTypeFilter.TAG
}

/** Which cache family a local tab asks for. */
internal fun SearchTabV2.localTypes(): Set<GlobalSearchType> = when (this) {
    SearchTabV2.All -> setOf(GlobalSearchType.TOPIC, GlobalSearchType.COMMENT)
    SearchTabV2.Topics -> setOf(GlobalSearchType.TOPIC)
    SearchTabV2.Posts -> setOf(GlobalSearchType.COMMENT)
    SearchTabV2.Users, SearchTabV2.Tags -> emptySet()
}

internal fun ForumSearchRequest.withPage(page: Int): ForumSearchRequest =
    copy(page = page)
