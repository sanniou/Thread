package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.forum.Comment

/**
 * Source-side resolution of an in-body `>>No.N` quote.
 *
 * NMB's reply id is **not** a floor: jumping to it as a page asks the API for page
 * 65-million-something and fails with 页码超出范围. The reference endpoint
 * (`GET /Home/Forum/ref?id=`) is the only way to turn that id into a real post, so the
 * reader asks this port instead of reusing [ThreadEvent.JumpToFloor] for every source.
 *
 * The defaults are honest: a source without the endpoint reports unsupported and the
 * reader shows 引用不可用 rather than inventing a location.
 */
interface ThreadReferencePort {
    /** True when [resolveReference] is backed by a real endpoint for [sourceId]. */
    fun resolvesReferences(sourceId: String): Boolean = false

    suspend fun resolveReference(sourceId: String, id: Long): Result<Comment> =
        Result.failure(UnsupportedOperationException("该来源没有引用接口"))
}
