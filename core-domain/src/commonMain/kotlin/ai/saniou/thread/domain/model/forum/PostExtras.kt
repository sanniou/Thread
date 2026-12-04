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
) {
    val isEmpty: Boolean
        get() = polls.isEmpty() && reactions.isEmpty() && !acceptedAnswer &&
            !canAcceptAnswer && !canUnacceptAnswer
}
