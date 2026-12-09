package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.search.SearchChannel
import ai.saniou.thread.feature.search.SearchPageData
import ai.saniou.thread.feature.search.SearchPost
import ai.saniou.thread.feature.search.SearchSourceIssueKind
import ai.saniou.thread.feature.search.SearchSourceIssue
import ai.saniou.thread.feature.search.SearchTag
import ai.saniou.thread.feature.search.SearchTopic
import ai.saniou.thread.feature.search.SearchUser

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
): SearchPageData {
        val topics = LinkedHashMap<String, ai.saniou.thread.feature.search.SearchTopic>()
        val posts = LinkedHashMap<String, ai.saniou.thread.feature.search.SearchPost>()
        val users = LinkedHashMap<String, ai.saniou.thread.feature.search.SearchUser>()
        val channels = LinkedHashMap<String, ai.saniou.thread.feature.search.SearchChannel>()
        val tags = LinkedHashMap<String, ai.saniou.thread.feature.search.SearchTag>()
        val issues = mutableListOf<SearchSourceIssue>()
        val nextTokens = linkedMapOf<String, PageToken>()

        forEach { (source, result) ->
            val accent = SourceIdentityTable.accentFor(source.id)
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
                    issues += SearchSourceIssue(
                        sourceId = source.id,
                        sourceName = source.name,
                        kind = if (error.isUnsupportedSearch()) {
                            SearchSourceIssueKind.Unsupported
                        } else {
                            SearchSourceIssueKind.Failed
                        },
                        message = error.message ?: "搜索失败",
                    )
                },
            )
        }
        return SearchPageData(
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
