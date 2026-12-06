package ai.saniou.thread.v2.profile

import ai.saniou.thread.domain.model.user.UserHistorySlice
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageToken
import androidx.compose.runtime.Immutable

/**
 * One chip of the activity tab.
 *
 * A chip is either a **filter id on `/user_actions.json`** ([actionFilter]) or a **separate plugin
 * endpoint** ([slice]). They cannot be expressed the same way because they page differently:
 * action filters use `offset`, reactions/boosts use a cursor, votes use a page number and solved
 * has no continuation signal at all.
 *
 * Which chips exist is decided by the source, not by this enum: the page renders a chip only when
 * [ProfileStateV2.activityFilters] contains it.
 *
 * Notes on the ids, verified against the reference client:
 * - `1` is the public "like" action type.
 * - `2`, `6`, `7`, `9`, `11` are `UserAction.private_types` — the server refuses another user's
 *   stream, so they are never offered.
 * - `3` (bookmark) has no rows any more (bookmarks moved to their own model).
 * - 已解决 is the `discourse-solved` endpoint (`/solution/by_user.json`), **not** action type
 *   `15`: CFluxDo's tab list uses the pseudo-filter `solved` mapped to that endpoint
 *   (`lib/pages/user_profile_page.dart:249-261,345-347`), and no reference client sends `15`.
 *   The old `15` chip was therefore an unproven claim and is replaced by the real endpoint.
 */
enum class ProfileActivityFilterV2(
    val label: String,
    /** `/user_actions.json` filter id, or `null` when this chip is a plugin endpoint. */
    val actionFilter: String?,
    /** Plugin endpoint this chip reads, or `null` when it is a `user_actions` filter. */
    val slice: UserHistorySlice? = null,
) {
    /** Blank filter: the server answers every public action type it can show. */
    All("全部", null),
    Likes("点赞", "1"),
    Reactions("表情回应", null, UserHistorySlice.Reactions),
    Boosts("Boost", null, UserHistorySlice.Boosts),
    Votes("投票", null, UserHistorySlice.Votes),
    Solved("已解决", null, UserHistorySlice.Solved),
    ;

    /** True when this chip reads its own plugin endpoint instead of `user_actions`. */
    val isSlice: Boolean get() = slice != null

    /**
     * Whether [list] holds the rows this chip asked for.
     *
     * Both halves are compared: a `user_actions` chip matches on the filter id and requires
     * `slice == null`, a plugin chip matches on the slice and requires `filter == null`. Without
     * that second half the reactions and solved chips (both `filter == null`) would be
     * indistinguishable and a late response could be shown under the wrong chip.
     */
    fun matches(list: ProfileActionListV2): Boolean =
        list.filter == actionFilter && list.slice == slice
}


/** One user-actions row (`/user_actions.json`). */
@Immutable
data class ProfileActionV2(
    val id: String,
    val topicId: String,
    val postNumber: Int,
    val title: String,
    val excerpt: String,
    val timeLabel: String,
    val link: String = "",
    /**
     * Row kind as the endpoint reported it (a reaction emoji, "Boost"), or `null`.
     *
     * When present it replaces the post-number guess: a reaction on the opening post is not
     * "主题", it is that reaction.
     */
    val actionLabel: String? = null,
) {
    /**
     * Derived from the real post number, or the server-reported kind.
     *
     * The connector's `kind` is an opaque id, so it is never used here; only [actionLabel] —
     * text the endpoint actually sent — can override the post-number fallback.
     */
    val label: String
        get() = actionLabel?.takeIf { it.isNotBlank() }
            ?: if (postNumber <= 1) "主题" else "回复 #$postNumber"
}

/** One bounded actions page plus the opaque token for the next read. */
@Immutable
data class ProfileActionPageV2(
    val items: List<ProfileActionV2>,
    val nextToken: PageToken? = null,
) {
    val hasMore: Boolean get() = nextToken != null
}

