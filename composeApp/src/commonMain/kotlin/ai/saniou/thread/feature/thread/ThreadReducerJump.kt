package ai.saniou.thread.feature.thread

import ai.saniou.thread.domain.paging.JumpAccuracy
import ai.saniou.thread.feature.dialect.PostIdentity
import ai.saniou.thread.domain.paging.JumpRequest
import ai.saniou.thread.domain.paging.JumpTarget

/**
 * Floor jumps of the thread reader.
 *
 * The adapter owns the page arithmetic: the reducer only decides *which* jump to ask for and
 * focuses whatever row the source actually returned. A `NEAREST_PAGE` landing that does not
 * contain the requested floor therefore stays visible as a notice instead of pretending the
 * reader arrived where they asked.
 */

object ThreadReducerJump {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction = when (event) {
        ThreadEvent.JumpToFirstUnread -> onJumpToFirstUnread(state)
        ThreadEvent.OpenJumpDialog -> onOpenJumpDialog(state)
        is ThreadEvent.JumpInputChanged ->
            state.copy(jumpInput = event.input, jumpError = null).reduction()
        ThreadEvent.SubmitJump -> onSubmitJump(state)
        is ThreadEvent.JumpToFloor -> onSubmitJump(state.copy(jumpInput = event.input))
        is ThreadEvent.RevealPost -> onRevealPost(state, event.postId)
        ThreadEvent.DismissJumpDialog ->
            state.copy(jumpDialogOpen = false, jumpError = null).reduction()
        else -> state.reduction()
    }

private fun onRevealPost(state: ThreadState, postId: String): ThreadReduction {
    val post = state.post(postId) ?: return state.reduction()
    return state.withScroll(post.id).reduction(ThreadEffect.ScrollToPost(post.id))
}

private fun onJumpToFirstUnread(state: ThreadState): ThreadReduction {
    val targetId = state.firstUnreadPostId
        ?: return state.reduction(ThreadEffect.Notify("没有未读回复"))
    val post = state.post(targetId)
    if (post != null) {
        return state.withScroll(post.id).reduction(ThreadEffect.ScrollToPost(post.id))
    }
    // A window source knows the unread post id but may not have loaded it yet: the id's
    // position in the stream is its post number, so the jump is a real window request.
    val floor = state.stream.indexOf(targetId)
    if (state.serverWindows && floor >= 0) {
        return jumpToFloor(state, (floor + 1).toLong())
    }
    return state.reduction(ThreadEffect.Notify("未读楼层还未加载"))
}

private fun onOpenJumpDialog(state: ThreadState): ThreadReduction {
    val capability = jumpCapability(state) ?: return state.reduction()
    if (!state.dialect.supportsJump || capability.accuracy == JumpAccuracy.UNSUPPORTED) {
        return state.reduction()
    }
    // Prefill what this source actually addresses. A page-jump source (NMB) has no floor at
    // all — a reply's `No.<id>` is its post id, not a page — so seeding the field with a floor
    // asked the adapter for a page numbered 65-million-something and landed nowhere.
    val prefill = when (capability.target) {
        JumpTarget.PAGE -> (state.pageIndex ?: 1).toString()
        else -> state.focusPostId?.let { state.post(it)?.floor?.takeIf { floor -> floor > 0 } }
            ?.toString()
            .orEmpty()
    }
    return state.copy(
        jumpDialogOpen = true,
        jumpInput = prefill,
        jumpError = null,
    ).reduction()
}

private fun onSubmitJump(state: ThreadState): ThreadReduction {
    val capability = jumpCapability(state)
    if (!state.dialect.supportsJump || capability == null ||
        capability.accuracy == JumpAccuracy.UNSUPPORTED
    ) {
        return state.copy(jumpError = "该来源不支持跳转").reduction()
    }
    val input = state.jumpInput.trim().removePrefix("#").removePrefix("No.")
    val target = input.toLongOrNull()
        ?: return state.copy(
            jumpError = if (capability.target == JumpTarget.PAGE) "请输入页码" else "请输入楼层数字",
        ).reduction()
    if (target <= 0) {
        return state.copy(
            jumpError = if (capability.target == JumpTarget.PAGE) "页码必须大于 0" else "楼层必须大于 0",
        ).reduction()
    }
    if (capability.target == JumpTarget.PAGE) {
        val maximum = state.totalPages?.takeIf { it > 0 }
        if (maximum != null && target > maximum) {
            return state.copy(jumpError = "页码超出范围（共 $maximum 页）").reduction()
        }
    }
    if (capability.target == JumpTarget.POST_NUMBER) {
        val maximum = when {
            state.usesServerWindows -> state.highestFloor.takeIf { it > 0 }
            state.totalItems != null -> state.totalItems + 1
            else -> null
        }
        if (maximum != null && target > maximum) {
            return state.copy(jumpError = "楼层超出范围（共 $maximum 楼）").reduction()
        }
        val post = state.posts.firstOrNull { it.floor == target }
        if (post != null) {
            return state.copy(
                jumpDialogOpen = false,
                jumpError = null,
            ).withScroll(post.id).reduction(ThreadEffect.ScrollToPost(post.id))
        }
    }
    return jumpTo(state, target, capability.target)
}

/**
 * The declared jump target, with one honest fallback.
 *
 * A no-floor source that reports `pageIndex` is a paged source: its counter reads `3/52`,
 * so the jump dialog must ask for a page even when the page payload omitted the capability
 * object. Floor sources still need the declaration — inventing a floor target would ask the
 * pager for a number the source never promised.
 */
private fun jumpCapability(state: ThreadState): ai.saniou.thread.domain.paging.JumpCapability? =
    state.jumpCapability ?: if (
        state.identity == PostIdentity.ThreadNo && state.pageIndex != null
    ) {
        ai.saniou.thread.domain.paging.JumpCapability(
            target = JumpTarget.PAGE,
            accuracy = JumpAccuracy.EXACT,
        )
    } else {
        null
    }

/** Requests the adapter-resolved page; the reducer focuses what the source actually returned. */
private fun jumpTo(
    state: ThreadState,
    value: Long,
    target: JumpTarget,
): ThreadReduction {
    val next = state.copy(
        jumpDialogOpen = false,
        jumpError = null,
        pendingFocusFloor = value.takeIf { target == JumpTarget.POST_NUMBER },
        loadingPage = ThreadPageLoad.Jump,
        windowError = null,
        nextToken = null,
        previousToken = null,
    )
    val request = next.request(
        jump = JumpRequest(target = target, value = value),
    )
    return next.reduction(ThreadEffect.LoadPage(request, ThreadPageLoad.Jump))
}

private fun jumpToFloor(state: ThreadState, floor: Long): ThreadReduction {
    val target = state.jumpCapability?.target ?: JumpTarget.POST_NUMBER
    return jumpTo(state, floor, target)
}
}
