package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.PageToken
/** Builds a window/page request from the current state. */
internal fun ThreadStateV2.request(
    token: PageToken? = null,
    postNumber: Int? = null,
    postIds: List<String> = emptyList(),
    jump: JumpRequest? = null,
): ThreadRequestV2 = ThreadRequestV2(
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
private fun ThreadStateV2.voteFilter(): String? =
    if (dialect.supportsVoteOrder && isQa && voteOrder == ThreadOrderV2.Latest) {
        VOTE_ORDER_ACTIVITY_FILTER
    } else {
        null
    }

/** `TopicView::ACTIVITY_FILTER`, the value `discourse-post-voting` sends for 最新 order. */
internal const val VOTE_ORDER_ACTIVITY_FILTER = "activity"

internal fun ThreadStateV2.reduction(vararg effects: ThreadEffectV2): ThreadReductionV2 =
    ThreadReductionV2(this, effects.toList())

internal fun ThreadStateV2.reduction(effects: List<ThreadEffectV2>): ThreadReductionV2 =
    ThreadReductionV2(this, effects)

internal fun List<ThreadPostV2>.replaced(post: ThreadPostV2): List<ThreadPostV2> =
    map { if (it.id == post.id) post else it }

internal fun ThreadStateV2.clearErrors(): ThreadStateV2 = copy(
    errorMessage = null,
    bannerMessage = null,
    pageErrors = emptyList(),
    windowError = null,
)

/**
 * Records a scroll target.
 *
 * [ThreadScrollV2.nonce] is bumped on every request so the page's `LaunchedEffect` re-runs even
 * when the reader is asked to stay on the same post (the anchor after prepending an earlier
 * window). The [ThreadEffectV2.ScrollToPost] effect stays for the store/tests.
 */
internal fun ThreadStateV2.withScroll(postId: String, highlight: Boolean = true): ThreadStateV2 = copy(
    focusPostId = postId,
    highlightPostId = if (highlight) postId else highlightPostId,
    scrollRequest = ThreadScrollV2(
        postId = postId,
        nonce = (scrollRequest?.nonce ?: 0) + 1,
        highlight = highlight,
    ),
)

internal fun ThreadStateV2.replyIds(): Set<String> =
    posts.filter { it.kind != PostKindV2.Original }.map { it.id }.toSet()

internal fun ThreadStateV2.earliestReplyFloor(): Long? =
    posts.filter { it.kind != PostKindV2.Original }.mapNotNull { it.floor }.minOrNull()

internal fun ThreadStateV2.latestFloor(): Long? = posts.mapNotNull { it.floor }.maxOrNull()

/** Request for the window at one edge, or null when the stream/existing posts say there is none. */
internal fun ThreadStateV2.edgeRequest(earlier: Boolean): ThreadRequestV2? {
    if (!serverWindows) return null
    val loaded = replyIds()
    val ids = if (earlier) {
        ThreadWindowV2.earlierIds(stream, loaded)
    } else {
        ThreadWindowV2.laterIds(stream, loaded)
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
