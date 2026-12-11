package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.paging.NumberedPageTokens
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.paging.PagingSurfaces
import ai.saniou.thread.domain.paging.pagingQueryFingerprint
import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseNestedNodeDto
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.source.NestedContext
import ai.saniou.thread.domain.source.NestedNode
import ai.saniou.thread.domain.source.NestedThreadConnector
import ai.saniou.thread.network.HttpStatusException
import ai.saniou.thread.network.SaniouResult
import kotlin.time.Instant

/**
 * Nested (tree) topic view through the Discourse `/n/topic/...` plugin routes.
 *
 * The routes belong to an optional plugin: a site without it answers 404, and that must
 * surface as "该站点未启用嵌套视图" rather than an empty tree (an empty tree would claim
 * the topic has no replies). Every other status keeps the server's own message.
 *
 * Page numbers are owned by the adapter: `page` on the wire is **zero-based**
 * (CFluxDo `lib/services/discourse/_nested.dart:8-25` and `:51-66`) and is converted
 * through [NumberedPageTokens] with the `nested` profile, so callers only ever see a
 * [PageRequest] and a [Page.next] token.
 */
class DiscourseNestedThreadConnector internal constructor(
    private val context: DiscourseConnectorContext,
    sourceType: SourceType = SourceType.DISCOURSE,
) : NestedThreadConnector {
    override val sourceId: String get() = context.sourceId

    private val pagingFamily = PagingFamily.of(context.sourceId, sourceType)

    private fun tokens(topicId: String, sort: String, request: PageRequest): NumberedPageTokens =
        NumberedPageTokens(
            pagingFamily,
            PagingSurfaces.NESTED,
            pagingQueryFingerprint(request, "thread" to topicId, "sort" to sort),
        )

    override suspend fun getNestedRoots(
        topicId: String,
        sort: String,
        request: PageRequest,
    ): Result<Page<NestedNode>> = runCatching {
        val pageTokens = tokens(topicId, sort, request)
        val page = pageTokens.nativePageOf(request)
        val response = context.api.getNestedRoots(
            topicId = topicId,
            sort = sort,
            page = page,
            // `track_visit` only on the initial load: re-recording the visit while paging
            // would push the server-side read position back on every page. The reference
            // client does the same (CFluxDo `nested_topic_provider.dart:153-158` vs `:338`).
            trackVisit = true.takeIf { request.anchor is PageAnchor.Start },
        ).nestedDataOrThrow()
        val roots = response.roots.map { it.toDomainNode(depth = 0) }
        // `has_more_roots` is the server's own explicit signal; a full page is not evidence.
        pageTokens.page(roots, page, hasMore = response.hasMoreRoots)
    }

    override suspend fun getNestedContext(
        topicId: String,
        postNumber: Long,
        sort: String,
    ): Result<NestedContext> = runCatching {
        val response = context.api.getNestedContext(
            topicId = topicId,
            postNumber = postNumber,
            sort = sort,
            trackVisit = true,
        ).nestedDataOrThrow()
        val target = response.targetPost?.toDomainNode(depth = 0)
            ?: throw IllegalStateException("服务器未返回目标楼层")
        // 祖先链按"从根到父"的顺序返回，深度用链上位置推导：服务端不报 depth，
        // 而链本身的顺序就是深度信息。截断标记直接透传，UI 据此说明链条不完整。
        val ancestors = response.ancestorChain.mapIndexed { index, dto ->
            dto.toDomainNode(depth = index + 1)
        }
        val parentFloor = target.parentPostNumber
            ?: ancestors.lastOrNull()?.postNumber
        NestedContext(
            ancestors = ancestors,
            target = target.copy(parentPostNumber = parentFloor),
            ancestorsTruncated = response.ancestorsTruncated,
        )
    }

    override suspend fun getNestedChildren(
        topicId: String,
        postNumber: Long,
        sort: String,
        depth: Int,
        request: PageRequest,
    ): Result<Page<NestedNode>> = runCatching {
        val pageTokens = tokens(topicId, sort, request)
        val page = pageTokens.nativePageOf(request)
        val response = context.api.getNestedChildren(
            topicId = topicId,
            postNumber = postNumber,
            sort = sort,
            page = page,
            depth = depth,
        ).nestedDataOrThrow()
        val children = response.children.map { it.toDomainNode(depth = depth) }
        // `has_more` is the server's own explicit signal for this branch.
        pageTokens.page(children, page, hasMore = response.hasMore)
    }
}

/**
 * Maps one nested node.
 *
 * [depth] is the request-relative depth (`depth=1` asks for direct children), which is what
 * the contract documents; the payload itself carries no depth field.
 */
private fun DiscourseNestedNodeDto.toDomainNode(depth: Int): NestedNode = NestedNode(
    postId = id.toString(),
    postNumber = postNumber.toLong(),
    parentPostNumber = replyToPostNumber?.toLong(),
    depth = depth,
    authorName = username,
    createdAtMillis = createdAt?.let { value ->
        runCatching { Instant.parse(value).toEpochMilliseconds() }.getOrNull()
    },
    cooked = cooked,
    // Only the server-reported count. `null` means "not reported" and must not become 0,
    // otherwise the reader would claim a branch has no replies left.
    childCount = directReplyCount,
)

/** Nested payloads are plugin routes: 404 means the site has no nested view at all. */
private fun <T> SaniouResult<T>.nestedDataOrThrow(): T = when (this) {
    is SaniouResult.Success -> data
    is SaniouResult.Error -> throw ex.asNestedFailure()
}

private fun Throwable.asNestedFailure(): Throwable =
    if (this is HttpStatusException && statusCode == 404) {
        NestedViewUnavailableException()
    } else {
        this
    }

/** The site has no nested-view plugin; [message] is the user-facing copy. */
class NestedViewUnavailableException : RuntimeException("该站点未启用嵌套视图")
