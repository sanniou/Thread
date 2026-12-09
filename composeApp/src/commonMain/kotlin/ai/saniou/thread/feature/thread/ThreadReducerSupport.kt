package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.PageToken
/** Builds a window/page request from the current state. */
internal fun ThreadState.request(
    token: PageToken? = null,
    postNumber: Int? = null,
    postIds: List<String> = emptyList(),
    jump: JumpRequest? = null,
): ThreadRequest = ThreadRequest(
    topicId = header?.topicId.orEmpty(),
    sourceId = header?.sourceId.orEmpty(),
    token = token,
    poOnly = poOnly,
    reverse = reverse,
    privateMessage = header?.privateMessage == true,
    window = serverWindows,
    postNumber = postNumber,
    postIds = postIds,
    jump = jump,
    // A view filter and the Q&A order are mutually exclusive server modes; the view filter
    // wins because the reader picked it explicitly after opening the topic.
    filter = viewFilter.filter ?: voteFilter(),
    usernameFilters = viewFilter.usernameFilter,
    filterTopLevelReplies = viewFilter.topLevelOnly,
)

/**
 * The server-side post filter implied by the 排序 control, or null when there is none.
 *
 * Only a Q&A topic whose source advertises the switch produces a filter: `activity` is the
 * plugin's chronological order, and the vote order is the server default (no filter).
 */
private fun ThreadState.voteFilter(): String? =
    if (dialect.supportsVoteOrder && isQa && voteOrder == ThreadOrder.Latest) {
        VOTE_ORDER_ACTIVITY_FILTER
    } else {
        null
    }

/** `TopicView::ACTIVITY_FILTER`, the value `discourse-post-voting` sends for 最新 order. */
internal const val VOTE_ORDER_ACTIVITY_FILTER = "activity"

internal fun ThreadState.reduction(vararg effects: ThreadEffect): ThreadReduction =
    ThreadReduction(this, effects.toList())

internal fun ThreadState.reduction(effects: List<ThreadEffect>): ThreadReduction =
    ThreadReduction(this, effects)

internal fun List<ThreadPost>.replaced(post: ThreadPost): List<ThreadPost> =
    map { if (it.id == post.id) post else it }

internal fun ThreadState.clearErrors(): ThreadState = copy(
    errorMessage = null,
    bannerMessage = null,
    pageErrors = emptyList(),
    windowError = null,
)

/**
 * Records a scroll target.
 *
 * [ThreadScroll.nonce] is bumped on every request so the page's `LaunchedEffect` re-runs even
 * when the reader is asked to stay on the same post (the anchor after prepending an earlier
 * window). The [ThreadEffect.ScrollToPost] effect stays for the store/tests.
 */
internal fun ThreadState.withScroll(postId: String, highlight: Boolean = true): ThreadState = copy(
    focusPostId = postId,
    highlightPostId = if (highlight) postId else highlightPostId,
    scrollRequest = ThreadScroll(
        postId = postId,
        nonce = (scrollRequest?.nonce ?: 0) + 1,
        highlight = highlight,
    ),
)

internal fun ThreadState.replyIds(): Set<String> =
    posts.filter { it.kind != PostKind.Original }.map { it.id }.toSet()

internal fun ThreadState.earliestReplyFloor(): Long? =
    posts.filter { it.kind != PostKind.Original }.mapNotNull { it.floor }.minOrNull()

internal fun ThreadState.latestFloor(): Long? = posts.mapNotNull { it.floor }.maxOrNull()

/** Request for the window at one edge, or null when the stream/existing posts say there is none. */
internal fun ThreadState.edgeRequest(earlier: Boolean): ThreadRequest? {
    if (!serverWindows) return null
    val loaded = replyIds()
    val ids = if (earlier) {
        ThreadWindow.earlierIds(stream, loaded)
    } else {
        ThreadWindow.laterIds(stream, loaded)
    }
    if (ids.isNotEmpty()) {
        return request(postIds = ids)
    }
    // No usable stream position: fall back to the floor just outside the loaded range.
    val floor = if (earlier) {
        (earliestReplyFloor()?.minus(1))?.takeIf { it > 0 }
    } else {
        latestFloor()?.plus(1)
    }?.toInt() ?: return null
    return request(postNumber = floor)
}
