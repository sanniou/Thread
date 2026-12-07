package ai.saniou.thread.domain.model.forum

/**
 * One emoji reaction aggregated on a post (`discourse-reactions` `post.reactions[]`).
 *
 * [id] is the reaction value (`heart`, `+1`, `laughing`...), [count] the number of users.
 */
data class PostReaction(
    val id: String,
    val count: Long,
)

/**
 * Plugin-derived post state that is not part of every source's read model.
 *
 * Discourse returns it inline on the post payload: `polls` + `polls_votes` when the
 * poll plugin serialized the post, `reactions`/`current_user_reaction` when
 * `discourse-reactions` is enabled, and `can_accept_answer`/`accepted_answer` when
 * `discourse-solved` is enabled. Sources without those plugins leave the defaults, so
 * a reader can gate the UI on the payload instead of on a hardcoded source id.
 */
data class PostExtras(
    val polls: List<Poll> = emptyList(),
    /** Poll name -> option ids the signed-in reader already voted for. */
    val pollVotes: Map<String, List<String>> = emptyMap(),
    val reactions: List<PostReaction> = emptyList(),
    /** Reaction id the signed-in reader currently has on this post, if any. */
    val currentReaction: String? = null,
    val acceptedAnswer: Boolean = false,
    val canAcceptAnswer: Boolean = false,
    val canUnacceptAnswer: Boolean = false,
    /**
     * `discourse-policy` state of this floor, or `null` when the plugin did not serialize one.
     *
     * The plugin adds `policy_*` attributes only when `SiteSetting.policy_enabled?` and the post
     * carries `HasPolicy`, so `null` is the honest "this floor has no policy" answer.
     */
    val policy: PostPolicyState? = null,
    /** Server revision counter of this post (`version`); 1 for a post never edited. */
    val version: Int = 1,
    /**
     * `can_view_edit_history` — the server's own gate for the edit-history sheet.
     *
     * Discourse hides the history from non-staff unless the site exposes it, so the reader
     * never derives the affordance from [version] alone.
     */
    val canViewEditHistory: Boolean = false,
) {
    val isEmpty: Boolean
        get() = polls.isEmpty() && reactions.isEmpty() && !acceptedAnswer &&
            !canAcceptAnswer && !canUnacceptAnswer && policy == null &&
            version <= 1 && !canViewEditHistory
}

/**
 * One floor's accept-a-policy state (`plugins/discourse-policy`).
 *
 * [canAccept] / [canRevoke] are the server's own gates (`policy_can_accept` /
 * `policy_can_revoke`); the reader renders a button only for the one the server allows, so a
 * site with `policy_easy_revoke` off does not show a revoke it would reject.
 */
data class PostPolicyState(
    val canAccept: Boolean = false,
    val canRevoke: Boolean = false,
    val accepted: Boolean = false,
    val revoked: Boolean = false,
)
