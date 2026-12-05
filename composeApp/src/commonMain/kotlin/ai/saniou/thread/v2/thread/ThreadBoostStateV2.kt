package ai.saniou.thread.v2.thread

import androidx.compose.runtime.Immutable

/**
 * Boost value types (`discourse-boosts`).
 *
 * Kept in their own file so the thread state stays about the reading surface: these are the
 * shapes the reducer, the page and the wiring all pass around, and none of them knows how a
 * boost is fetched.
 */

/**
 * Which boost an overlay is about. Ids only: the page resolves the row from state, so a
 * stale target cannot resurrect a boost the server already dropped.
 */
@Immutable
data class BoostRefV2(
    val postId: String,
    val boostId: String,
)

/**
 * The boost composer.
 *
 * [postId] is the floor being boosted and is the only target: the sheet is a child of one
 * post, so a reply draft and a boost draft can never share text.
 */
@Immutable
data class BoostComposerV2(
    val postId: String = "",
    val text: String = "",
    val sending: Boolean = false,
    val error: String? = null,
) {
    val open: Boolean get() = postId.isNotBlank()
    val canSubmit: Boolean get() = text.isNotBlank() && !sending
}

/**
 * One Boost: a reader's short recommendation attached to a floor.
 *
 * [body] is the server-rendered `cooked` HTML and is drawn with the same `BodyMarkupV2`
 * grammar as a post body — a second parser here would render the same markup two ways.
 * [canDelete] and [canFlag] are the server's own per-boost permissions for the signed-in
 * user; the page never derives them from authorship, because a moderator may delete a
 * boost they did not write.
 */
@Immutable
data class ThreadBoostV2(
    val id: String,
    val authorId: String,
    val authorName: String,
    val avatarUrl: String? = null,
    val body: String = "",
    val canDelete: Boolean = false,
    val canFlag: Boolean = false,
    /** `null` = the server did not report the flag state (not the same as "not flagged"). */
    val userFlagStatus: Int? = null,
) {
    /** True only when the server actually reported a flag; an absent status is not a flag. */
    val alreadyFlagged: Boolean get() = (userFlagStatus ?: 0) > 0

    /** True when the reader may open an action menu at all. */
    val hasActions: Boolean get() = canDelete || (canFlag && !alreadyFlagged)
}
