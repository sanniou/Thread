package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseSearchPost
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.source.TopicSearchConnector
import ai.saniou.thread.domain.source.TopicSearchHit
import ai.saniou.thread.network.SaniouResult

/**
 * In-topic search: `GET /search.json?q=<term> topic:<topicId>&page=N&type_filter=topic`.
 *
 * The query composition is the reference client's
 * (CFluxDo `lib/providers/topic_search_provider.dart:114-119`): the bare term first, then the
 * `topic:` filter, and `type_filter=topic` so the server pages the post hits. Pagination is
 * one-based on Discourse (CFluxDo `lib/services/discourse/_search.dart:11-21`), which is what
 * the existing `search` profile declares; the adapter converts through [NumberedPageTokens]
 * and never exposes a page number.
 *
 * This is deliberately a separate port from the site-wide search connector: the surface is
 * "floors of one topic", not "grouped site search", and its hits carry a post number instead
 * of a topic.
 */
class DiscourseTopicSearchConnector internal constructor(
    private val context: DiscourseConnectorContext,
    sourceType: SourceType = SourceType.DISCOURSE,
) : TopicSearchConnector {
    override val sourceId: String get() = context.sourceId

    private val pagingFamily = PagingFamily.of(context.sourceId, sourceType)

    override suspend fun searchInTopic(
        topicId: String,
        term: String,
        request: PageRequest,
    ): Result<Page<TopicSearchHit>> = runCatching {
        val query = term.trim()
        require(query.isNotEmpty()) { "搜索词不能为空" }
        val tokens = NumberedPageTokens(
            pagingFamily,
            PagingSurfaces.SEARCH,
            pagingQueryFingerprint(request, "thread" to topicId, "keyword" to query),
        )
        val page = tokens.nativePageOf(request)
        val response = context.api.search(
            query = "$query topic:$topicId",
            page = page,
            typeFilter = TOPIC_TYPE_FILTER,
        ).dataOrThrowSearch()
        val hits = response.posts.map { it.toTopicSearchHit() }
        // Discourse reports no total for search; `more_posts` / `more_full_page_results`
        // are its explicit signals, and a full page is only the last-resort fallback.
        val hasMore = response.moreFullPageResults
            ?: response.morePosts
            ?: (hits.size >= tokens.pageSize)
        tokens.page(hits, page, hasMore)
    }

    private companion object {
        /** Only `type_filter=topic` makes the server page the post results at all. */
        const val TOPIC_TYPE_FILTER = "topic"
    }
}

private fun DiscourseSearchPost.toTopicSearchHit(): TopicSearchHit = TopicSearchHit(
    postNumber = postNumber.toLong(),
    postId = id.toString(),
    // `blurb` is the highlighted snippet the server prepared for search. When it is absent
    // the hit carries an empty blurb instead of the full `cooked` body: a preview row that
    // silently dumps the whole post is not a preview, and the reader can always load the
    // floor by `postNumber`.
    blurb = blurb,
    username = username.takeIf(String::isNotBlank),
)

private fun <T> SaniouResult<T>.dataOrThrowSearch(): T = when (this) {
    is SaniouResult.Success -> data
    is SaniouResult.Error -> throw ex as? Exception ?: RuntimeException(ex.message, ex)
}
