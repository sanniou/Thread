package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.search.SearchChannelV2
import ai.saniou.thread.v2.search.SearchPageV2Data
import ai.saniou.thread.v2.search.SearchPostV2
import ai.saniou.thread.v2.search.SearchSourceIssueKindV2
import ai.saniou.thread.v2.search.SearchSourceIssueV2
import ai.saniou.thread.v2.search.SearchTagV2
import ai.saniou.thread.v2.search.SearchTopicV2
import ai.saniou.thread.v2.search.SearchUserV2

/**
 * Folds one page per source into the single page the Search port returns.
 *
 * Deduplication is by row key, so two sources that both surface the same cached thread keep
 * one row; issues are kept per source because the pane lists which sources failed rather than
 * one merged error. Tokens stay keyed by source id: a continuation is only meaningful for the
 * source that issued it.
 */
internal fun List<Pair<Source, Result<SourcePage>>>.mergeHits(
    mapper: SearchResultMapper,
): SearchPageV2Data {
        val topics = LinkedHashMap<String, ai.saniou.thread.v2.search.SearchTopicV2>()
        val posts = LinkedHashMap<String, ai.saniou.thread.v2.search.SearchPostV2>()
        val users = LinkedHashMap<String, ai.saniou.thread.v2.search.SearchUserV2>()
        val channels = LinkedHashMap<String, ai.saniou.thread.v2.search.SearchChannelV2>()
        val tags = LinkedHashMap<String, ai.saniou.thread.v2.search.SearchTagV2>()
        val issues = mutableListOf<SearchSourceIssueV2>()
        val nextTokens = linkedMapOf<String, PageToken>()

        forEach { (source, result) ->
            val accent = SourceIdentityTableV2.accentFor(source.id)
            result.fold(
                onSuccess = { hit ->
                    val page = hit.page
                    mapper.topicsOf(page, source, accent, hit.isLocal).forEach {
                        topics.getOrPut(it.key) { it }
                    }
                    val titles = topics.values.associate { it.key to it.title }
                    mapper.postsOf(page, source, accent, titles, hit.isLocal).forEach {
                        posts.getOrPut(it.key) { it }
                    }
                    mapper.usersOf(page, source, accent).forEach { users.getOrPut(it.key) { it } }
                    mapper.channelsOf(page, source, accent).forEach {
                        channels.getOrPut(it.key) { it }
                    }
                    mapper.tagsOf(page, source, accent).forEach { tags.getOrPut(it.key) { it } }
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
        return SearchPageV2Data(
            topics = topics.values.toList(),
            posts = posts.values.toList(),
            users = users.values.toList(),
            channels = channels.values.toList(),
            tags = tags.values.toList(),
            issues = issues,
            // A continuation is only meaningful for the tab that asked for it: the reducer
            // stores it under that tab, so one tab's cursor can never drive another's.
            tokens = nextTokens,
            hasMore = nextTokens.isNotEmpty(),
        )
    }
