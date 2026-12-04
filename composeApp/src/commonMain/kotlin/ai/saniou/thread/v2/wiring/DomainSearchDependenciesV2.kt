@file:OptIn(kotlin.time.ExperimentalTime::class)

package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.pagingQueryFingerprint
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.search.ForumSearchRequest
import ai.saniou.thread.domain.model.search.ForumSearchResult
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.search.SearchChannelV2
import ai.saniou.thread.v2.search.SearchDependenciesV2
import ai.saniou.thread.v2.search.SearchPageV2Data
import ai.saniou.thread.v2.search.SearchPostV2
import ai.saniou.thread.v2.search.SearchSourceIssueKindV2
import ai.saniou.thread.v2.search.SearchSourceIssueV2
import ai.saniou.thread.v2.search.SearchSourceV2
import ai.saniou.thread.v2.search.SearchSuggestionV2
import ai.saniou.thread.v2.search.SearchTagV2
import ai.saniou.thread.v2.search.SearchTopicV2
import ai.saniou.thread.v2.search.SearchUserV2
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlin.time.Clock

/**
 * Production adapter from [ConnectorRegistry] to the Search port.
 *
 * Topic pages are token-backed: `Source.getSearchPage` owns the one-based
 * search base and returns an opaque next token. A source without that token
 * endpoint keeps its grouped first page (posts/users/tags from the connector)
 * but is reported as [SearchSourceIssueKindV2.Unsupported] instead of
 * pretending it can continue forever on page one.
 *
 * Per-source failures are collected into [SearchPageV2Data.issues] so one
 * broken source cannot blank the others.
 */
class DomainSearchDependenciesV2(
    private val sourceRepository: SourceRepository,
    private val registry: ConnectorRegistry,
    private val nowMs: () -> Long = { currentTimeMs() },
) : SearchDependenciesV2 {

    override suspend fun sources(): List<SearchSourceV2> = searchableSources().map { source ->
        SearchSourceV2(
            id = source.id,
            name = source.name,
            accent = SourceIdentityTableV2.accentFor(source.id),
            supportsSuggestions = source.capabilities.supportsSearchSuggestions,
        )
    }

    override suspend fun search(
        sourceId: String?,
        query: String,
        tokens: Map<String, PageToken>,
    ): Result<SearchPageV2Data> {
        val normalized = normalizeQuery(query)
            ?: return Result.success(SearchPageV2Data())
        val allTargets = targets(sourceId)
        // A continuation only asks sources that returned a token; a source with no
        // token endpoint must not silently repeat its grouped first page forever.
        val targets = if (tokens.isEmpty()) {
            allTargets
        } else {
            allTargets.filter { it.id in tokens }
        }
        if (targets.isEmpty()) return Result.success(SearchPageV2Data())
        val now = nowMs()
        val outcomes = supervisorScope {
            targets.map { source ->
                async { source to searchSource(source, normalized, tokens[source.id]) }
            }.awaitAll()
        }

        val topics = LinkedHashMap<String, SearchTopicV2>()
        val posts = LinkedHashMap<String, SearchPostV2>()
        val users = LinkedHashMap<String, SearchUserV2>()
        val channels = LinkedHashMap<String, SearchChannelV2>()
        val tags = LinkedHashMap<String, SearchTagV2>()
        val issues = mutableListOf<SearchSourceIssueV2>()
        val nextTokens = linkedMapOf<String, PageToken>()

        outcomes.forEach { (source, result) ->
            val accent = SourceIdentityTableV2.accentFor(source.id)
            result.fold(
                onSuccess = { hit ->
                    hit.grouped?.let { grouped ->
                        grouped.topics.forEach { topic ->
                            val mapped = topic.toSearchTopic(source, accent, now)
                            topics.getOrPut(mapped.key) { mapped }
                        }
                        grouped.posts.forEach { post ->
                            val sid = post.sourceId?.takeIf { it.isNotBlank() } ?: source.id
                            val mapped = SearchPostV2(
                                id = post.id,
                                topicId = post.topicId,
                                sourceId = sid,
                                sourceName = source.name,
                                topicTitle = topics["$sid:${post.topicId}"]?.title,
                                excerpt = post.content.plainExcerpt(),
                                authorName = post.author.name,
                                timeLabel = relativeTimeLabelV2(
                                    now,
                                    post.createdAt.toEpochMilliseconds(),
                                ),
                                accent = accent,
                            )
                            posts.getOrPut(mapped.key) { mapped }
                        }
                        grouped.users.forEach { user ->
                            val id = user.id.ifBlank { user.name }
                            if (id.isBlank()) return@forEach
                            val mapped = SearchUserV2(
                                id = id,
                                sourceId = source.id,
                                sourceName = source.name,
                                name = user.name.ifBlank { id },
                                accent = accent,
                            )
                            users.getOrPut(mapped.key) { mapped }
                        }
                        grouped.categories.forEach { channel ->
                            val mapped = SearchChannelV2(
                                id = channel.id,
                                sourceId = source.id,
                                sourceName = source.name,
                                name = (channel.displayName ?: channel.name).ifBlank { channel.id },
                                description = channel.descriptionText.orEmpty().plainExcerpt(120),
                                accent = accent,
                            )
                            channels.getOrPut(mapped.key) { mapped }
                        }
                        grouped.tags.forEach { tag ->
                            val value = tag.trim()
                            if (value.isBlank()) return@forEach
                            val mapped = SearchTagV2(
                                tag = value,
                                sourceId = source.id,
                                sourceName = source.name,
                                accent = accent,
                            )
                            tags.getOrPut(mapped.key) { mapped }
                        }
                    }
                    hit.topics.forEach { topic ->
                        val mapped = topic.toSearchTopic(source, accent, now)
                        topics.getOrPut(mapped.key) { mapped }
                    }
                    hit.nextToken?.let { nextTokens[source.id] = it }
                    hit.issue?.let { issues += it }
                },
                onFailure = { error ->
                    issues += SearchSourceIssueV2(
                        sourceId = source.id,
                        sourceName = source.name,
                        kind = if (error.isUnsupportedSearch()) {
                            SearchSourceIssueKindV2.Unsupported
                        } else {
                            SearchSourceIssueKindV2.Failed
                        },
                        message = error.message ?: "搜索失败",
                    )
                },
            )
        }

        return Result.success(
            SearchPageV2Data(
                topics = topics.values.toList(),
                posts = posts.values.toList(),
                users = users.values.toList(),
                channels = channels.values.toList(),
                tags = tags.values.toList(),
                issues = issues,
                tokens = nextTokens,
                hasMore = nextTokens.isNotEmpty(),
            ),
        )
    }

    override suspend fun recent(sourceId: String?): Result<List<String>> {
        val targets = targets(sourceId)
        if (targets.isEmpty()) return Result.success(emptyList())
        val lists = supervisorScope {
            targets.map { source ->
                async { registry.search(source.id)?.recentSearches() }
            }.awaitAll()
        }
        val terms = lists
            .mapNotNull { it?.getOrNull() }
            .flatten()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(RECENT_LIMIT)
        return Result.success(terms)
    }

    override suspend fun clearRecent(sourceId: String?): Result<Unit> {
        val targets = targets(sourceId)
        if (targets.isEmpty()) return Result.success(Unit)
        val outcomes = supervisorScope {
            targets.map { source ->
                async {
                    registry.search(source.id)?.clearRecentSearches()
                        ?: Result.failure(
                            UnsupportedOperationException(
                                "Source '${source.id}' does not expose recent searches",
                            ),
                        )
                }
            }.awaitAll()
        }
        val firstFailure = outcomes.firstOrNull { it.isFailure }?.exceptionOrNull()
        return if (outcomes.all { it.isFailure }) {
            Result.failure(
                firstFailure ?: IllegalStateException("No source cleared its recent searches"),
            )
        } else {
            Result.success(Unit)
        }
    }

    override suspend fun suggest(
        sourceId: String?,
        query: String,
    ): Result<List<SearchSuggestionV2>> {
        val normalized = normalizeQuery(query) ?: return Result.success(emptyList())
        val targets = if (sourceId == null) {
            searchableSources().filter { it.capabilities.supportsSearchSuggestions }
        } else {
            targets(sourceId)
        }
        if (targets.isEmpty()) return Result.success(emptyList())
        val lists = supervisorScope {
            targets.map { source ->
                async { source to registry.search(source.id)?.suggest(normalized, false) }
            }.awaitAll()
        }
        val suggestions = lists
            .flatMap { (source, result) ->
                result?.getOrNull().orEmpty()
                    .filter { it.text.isNotBlank() }
                    .map { suggestion ->
                        SearchSuggestionV2(
                            text = suggestion.text.trim(),
                            sourceId = source.id,
                            sourceName = source.name,
                            isForum = suggestion.isForum,
                        )
                    }
            }
            .distinctBy { it.key }
            .take(SUGGESTION_LIMIT)
        return Result.success(suggestions)
    }

    /**
     * One source's token page plus, on the first page only, the grouped extras
     * (posts/users/channels/tags) that `Source.getSearchPage` does not carry.
     */
    private suspend fun searchSource(
        source: Source,
        query: String,
        token: PageToken?,
    ): Result<SearchHit> {
        val profile = source.pagingProfile(PagingSurfaces.SEARCH)
        if (profile != null) {
            val request = PageRequest(
                anchor = token?.let(PageAnchor::After) ?: PageAnchor.Start,
                limit = profile.pageSize,
                queryFingerprint = pagingQueryFingerprint(
                    "keyword" to query,
                    "type" to SearchTypeFilter.TOPIC.value,
                ),
            )
            val tokenPage = runCatching {
                source.getSearchPage(query, SearchTypeFilter.TOPIC, request).getOrThrow()
            }
            tokenPage.fold(
                onSuccess = { page ->
                    val grouped = if (token == null) firstGroupedPage(source, query).getOrNull() else null
                    return Result.success(
                        SearchHit(topics = page.items, grouped = grouped, nextToken = page.next),
                    )
                },
                onFailure = { error ->
                    if (error !is UnsupportedOperationException) return Result.failure(error)
                    // A source that declares a profile but has no token endpoint keeps
                    // its grouped first page and reports the missing token support.
                },
            )
        }

        if (token != null) {
            return Result.failure(
                UnsupportedOperationException("来源 '${source.name}' 不支持令牌搜索翻页"),
            )
        }
        val grouped = firstGroupedPage(source, query).getOrElse {
            return Result.failure(it)
        }
        return Result.success(
            SearchHit(
                topics = grouped.topics,
                grouped = grouped,
                nextToken = null,
                issue = SearchSourceIssueV2(
                    sourceId = source.id,
                    sourceName = source.name,
                    kind = SearchSourceIssueKindV2.Unsupported,
                    message = "该来源未接入令牌搜索，仅显示第一页",
                ),
            ),
        )
    }

    private suspend fun firstGroupedPage(source: Source, query: String): Result<ForumSearchResult> {
        val connector = registry.search(source.id)
            ?: return Result.failure(
                UnsupportedOperationException("Source '${source.id}' does not expose grouped search"),
            )
        return runCatching {
            connector.search(ForumSearchRequest(query, page = 1)).getOrThrow()
        }
    }

    /** Sources that advertise search or actually register a search connector. */
    private fun searchableSources(): List<Source> = sourceRepository
        .getAvailableSources()
        .filter { it.capabilities.supportsSearch || registry.search(it.id) != null }

    private fun targets(sourceId: String?): List<Source> {
        if (sourceId == null) return searchableSources()
        return searchableSources()
            .filter { it.id == sourceId }
            .ifEmpty { listOfNotNull(sourceRepository.getSource(sourceId)) }
    }

    private data class SearchHit(
        val topics: List<Topic>,
        val grouped: ForumSearchResult?,
        val nextToken: PageToken?,
        val issue: SearchSourceIssueV2? = null,
    )

    private companion object {
        const val RECENT_LIMIT = 12
        const val SUGGESTION_LIMIT = 8
    }
}

private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()

private fun Topic.toSearchTopic(
    fallbackSource: Source,
    accent: ai.saniou.coreui.v2.theme.ThreadSourceV2,
    now: Long,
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
        channelName = channelName,
        timeLabel = relativeTimeLabelV2(now, createdAt.toEpochMilliseconds()),
        link = sourceUrl,
        accent = accent,
    )
}

private fun Topic.titleOf(): String = title?.takeIf { it.isNotBlank() }
    ?: content.lineSequence().firstOrNull()?.trim().orEmpty().take(80)

private fun normalizeQuery(query: String): String? {
    val normalized = query
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(200)
    return normalized.ifBlank { null }
}

private fun String.plainExcerpt(limit: Int = 160): String = replace(Regex("<[^>]+>"), " ")
    .replace(Regex("\\s+"), " ")
    .trim()
    .take(limit)

private fun Throwable.isUnsupportedSearch(): Boolean =
    this is UnsupportedOperationException ||
        message?.contains("does not expose grouped search", ignoreCase = true) == true
