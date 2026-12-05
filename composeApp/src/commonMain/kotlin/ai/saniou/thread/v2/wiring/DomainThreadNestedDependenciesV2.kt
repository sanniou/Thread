package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.data.paging.pagingQueryFingerprint
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.domain.source.NestedNode
import ai.saniou.thread.domain.source.TopicSearchHit
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.thread.NestedChildrenPageV2
import ai.saniou.thread.v2.thread.NestedContextPageV2
import ai.saniou.thread.v2.thread.NestedNodeV2
import ai.saniou.thread.v2.thread.NestedRootsPageV2
import ai.saniou.thread.v2.thread.ThreadNestedDependenciesV2
import ai.saniou.thread.v2.thread.TopicSearchHitV2
import ai.saniou.thread.v2.thread.TopicSearchPageV2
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
class DomainThreadNestedDependenciesV2(
    private val registry: ConnectorRegistry?,
    /** topic id → 该主题当前加载的来源 id；尚未加载时返回 null。 */
    private val sourceIdFor: (String) -> String?,
    /** (source id, surface) → 该来源声明的分页档案；插件连接器存在但档案缺失也算未接入。 */
    private val profileFor: (String, String) -> PagingProfile?,
    private val nowMs: () -> Long,
) : ThreadNestedDependenciesV2 {

    override suspend fun loadNestedRoots(
        topicId: String,
        sort: String,
        token: PageToken?,
    ): Result<NestedRootsPageV2> = try {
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
            NestedRootsPageV2(
                roots = page.items.map { it.toNestedNodeV2(now) },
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
    ): Result<NestedChildrenPageV2> = try {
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
            NestedChildrenPageV2(
                nodes = page.items.map { it.toNestedNodeV2(now) },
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
    ): Result<NestedContextPageV2> = try {
        val sourceId = sourceIdFor(topicId)
            ?: return Result.failure(IllegalStateException("尚未加载帖子来源"))
        val connector = registry?.nestedThread(sourceId)
            ?: return Result.failure(UnsupportedOperationException(NESTED_UNAVAILABLE))
        val now = nowMs()
        connector.getNestedContext(topicId, postNumber, sort).map { context ->
            NestedContextPageV2(
                ancestors = context.ancestors.map { it.toNestedNodeV2(now) },
                target = context.target.toNestedNodeV2(now),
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
    ): Result<TopicSearchPageV2> = try {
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
            TopicSearchPageV2(
                hits = page.items.map { it.toTopicSearchHitV2() },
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
private fun NestedNode.toNestedNodeV2(nowMs: Long): NestedNodeV2 = NestedNodeV2(
    postId = postId,
    postNumber = postNumber,
    depth = depth,
    authorName = authorName,
    timeLabel = createdAtMillis?.let { relativeTimeLabelV2(nowMs, it) }.orEmpty(),
    body = cooked,
    childCount = childCount,
    parentPostNumber = parentPostNumber,
)

/** A search hit keeps the server's highlighted blurb verbatim (it may contain `<b>`). */
private fun TopicSearchHit.toTopicSearchHitV2(): TopicSearchHitV2 = TopicSearchHitV2(
    postNumber = postNumber,
    postId = postId,
    blurb = blurb,
    authorName = username?.takeIf(String::isNotBlank),
)