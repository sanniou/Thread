package ai.saniou.thread.feature.wiring

import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.NestedNode as DomainNestedNode
import ai.saniou.thread.domain.source.TopicSearchHit as DomainTopicSearchHit
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.thread.NestedChildrenPage
import ai.saniou.thread.feature.thread.NestedContextPage
import ai.saniou.thread.feature.thread.NestedNode
import ai.saniou.thread.feature.thread.NestedRootsPage
import ai.saniou.thread.feature.thread.ThreadNestedDependencies
import ai.saniou.thread.feature.thread.TopicSearchHit
import ai.saniou.thread.feature.thread.TopicSearchPage
import kotlinx.coroutines.CancellationException

/**
 * 树形视图与话题内搜索的生产接线。
 *
 * 两个能力都来自可选插件；缺少连接器时返回 `UnsupportedOperationException("该来源未接入…")`，
 * 而不是空页：空树会声称"这个主题没有回复"，空搜索会声称"没有匹配"，两者都是服务端
 * 从未确认过的事实。
 *
 * 页码只存在于适配器：这里把 [PageToken] 原样包成 [PageAnchor.After]，页大小/页码基准
 * 来自来源自己的分页档案（`nested` 零基、`search` 一基），绝不自己换算页号。
 */
class DomainThreadNestedDependencies(
    private val registry: ConnectorRegistry?,
    /** topic id → 该主题当前加载的来源 id；尚未加载时返回 null。 */
    private val sourceIdFor: (String) -> String?,
    /** (source id, surface) → 该来源声明的分页档案；插件连接器存在但档案缺失也算未接入。 */
    private val profileFor: (String, String) -> PagingProfile?,
    private val nowMs: () -> Long,
) : ThreadNestedDependencies {

    override suspend fun loadNestedRoots(
        topicId: String,
        sort: String,
        token: PageToken?,
    ): Result<NestedRootsPage> = try {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.nestedThread(sourceId)
            ?: return Result.failure(UnsupportedOperationException(NESTED_UNAVAILABLE))
        val profile = profileFor(sourceId, PagingSurfaces.NESTED)
            ?: return Result.failure(UnsupportedOperationException(NESTED_UNAVAILABLE))
        val request = PageRequest(
            anchor = token?.let(PageAnchor::After) ?: PageAnchor.Start,
            limit = profile.pageSize,
            queryFingerprint = nestedFingerprint(topicId, sort),
        )
        val now = nowMs()
        connector.getNestedRoots(topicId, sort, request).map { page ->
            NestedRootsPage(
                roots = page.items.map { it.toNestedNode(now) },
                nextToken = page.next,
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    override suspend fun loadNestedChildren(
        topicId: String,
        postNumber: Long,
        depth: Int,
        sort: String,
        token: PageToken?,
    ): Result<NestedChildrenPage> = try {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.nestedThread(sourceId)
            ?: return Result.failure(UnsupportedOperationException(NESTED_UNAVAILABLE))
        val profile = profileFor(sourceId, PagingSurfaces.NESTED)
            ?: return Result.failure(UnsupportedOperationException(NESTED_UNAVAILABLE))
        val request = PageRequest(
            anchor = token?.let(PageAnchor::After) ?: PageAnchor.Start,
            limit = profile.pageSize,
            queryFingerprint = nestedFingerprint(topicId, sort),
        )
        val now = nowMs()
        connector.getNestedChildren(
            topicId = topicId,
            postNumber = postNumber,
            sort = sort,
            depth = depth,
            request = request,
        ).map { page ->
            NestedChildrenPage(
                nodes = page.items.map { it.toNestedNode(now) },
                nextToken = page.next,
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    override suspend fun loadNestedContext(
        topicId: String,
        postNumber: Long,
        sort: String,
    ): Result<NestedContextPage> = try {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.nestedThread(sourceId)
            ?: return Result.failure(UnsupportedOperationException(NESTED_UNAVAILABLE))
        val now = nowMs()
        connector.getNestedContext(topicId, postNumber, sort).map { context ->
            NestedContextPage(
                ancestors = context.ancestors.map { it.toNestedNode(now) },
                target = context.target.toNestedNode(now),
                ancestorsTruncated = context.ancestorsTruncated,
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    override suspend fun searchInTopic(
        topicId: String,
        term: String,
        token: PageToken?,
    ): Result<TopicSearchPage> = try {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.topicSearch(sourceId)
            ?: return Result.failure(UnsupportedOperationException(SEARCH_UNAVAILABLE))
        val profile = profileFor(sourceId, PagingSurfaces.SEARCH)
            ?: return Result.failure(UnsupportedOperationException(SEARCH_UNAVAILABLE))
        val query = term.trim()
        if (query.isEmpty()) return Result.failure(IllegalArgumentException("搜索词不能为空"))
        val request = PageRequest(
            anchor = token?.let(PageAnchor::After) ?: PageAnchor.Start,
            limit = profile.pageSize,
            queryFingerprint = searchFingerprint(topicId, query),
        )
        connector.searchInTopic(topicId, query, request).map { page ->
            TopicSearchPage(
                hits = page.items.map { it.toTopicSearchHit() },
                nextToken = page.next,
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

    /**
     * The same fingerprint the adapter folds into its own tokens.
     *
     * The connector re-computes the full fingerprint from this request plus `thread`/`sort`, so
     * the two pages of one query must see the same value here; mixing in a page number would
     * make every continuation token stale.
     */
    private fun nestedFingerprint(topicId: String, sort: String): String =
        pagingQueryFingerprint("thread" to topicId, "sort" to sort)

    private fun searchFingerprint(topicId: String, term: String): String =
        pagingQueryFingerprint("thread" to topicId, "keyword" to term)

    private companion object {
        const val NESTED_UNAVAILABLE = "该来源未接入嵌套视图"
        const val SEARCH_UNAVAILABLE = "该来源未接入话题内搜索"
    }
}

/**
 * One domain node in presentation form.
 *
 * [timeLabel] is empty when the server sent no timestamp: rendering "刚刚" would be a time the
 * reader was never given. [childCount] stays `null` when the server did not report it.
 */
private fun DomainNestedNode.toNestedNode(nowMs: Long): NestedNode = NestedNode(
    postId = postId,
    postNumber = postNumber,
    depth = depth,
    authorName = authorName,
    timeLabel = createdAtMillis?.let { relativeTimeLabel(nowMs, it) }.orEmpty(),
    body = cooked,
    childCount = childCount,
    parentPostNumber = parentPostNumber,
)

/** A search hit keeps the server's highlighted blurb verbatim (it may contain `<b>`). */
private fun DomainTopicSearchHit.toTopicSearchHit(): TopicSearchHit = TopicSearchHit(
    postNumber = postNumber,
    postId = postId,
    blurb = blurb,
    authorName = username?.takeIf(String::isNotBlank),
)