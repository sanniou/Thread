package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.model.forum.Comment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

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

/**
 * Opens an in-body `>>No.N` reference the one honest way: resolve it through the source's
 * reference endpoint, then reveal the post the reader actually loaded.
 *
 * Shared by the reading store's quote chip and the Channels reader's body chips so the two
 * surfaces cannot drift. An NMB id is a post id, never a floor: an unresolvable reference
 * says so instead of asking the pager for page 65-million-something.
 */
internal fun openThreadReference(
    dependencies: ThreadDependencies,
    state: () -> ThreadState,
    scope: CoroutineScope,
    refId: Long,
    onEvent: (ThreadEvent) -> Unit,
) {
    if (refId <= 0) return
    val sourceId = state().header?.sourceId ?: return
    if (!dependencies.resolvesReferences(sourceId)) {
        onEvent(ShowNotice("引用不可用：该来源没有引用接口"))
        return
    }
    scope.launch {
        dependencies.resolveReference(sourceId, refId).fold(
            onSuccess = { comment ->
                val current = state()
                val post = current.post(comment.id)
                    ?: comment.floor.takeIf { it > 0 }?.let { floor ->
                        current.posts.firstOrNull { it.floor == floor }
                    }
                when {
                    post != null -> onEvent(ThreadEvent.RevealPost(post.id))
                    comment.topicId == current.header?.topicId ->
                        onEvent(ShowNotice("引用不可用：该楼层不在已加载范围内"))
                    else -> onEvent(ShowNotice("引用不可用：引用属于另一主题，当前页无法打开"))
                }
            },
            onFailure = { error ->
                onEvent(ShowNotice("引用不可用：${error.presentableMessage()}"))
            },
        )
    }
}
