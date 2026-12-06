package ai.saniou.thread.domain.model.user

import kotlin.time.Instant

/**
 * One post of the signed-in user that the server still holds in a moderation queue.
 *
 * Only the owner (or staff) can see these rows, and the public serializers deliberately omit
 * some fields:
 * - [topicId] is `null` for a queued **new topic** (the topic does not exist yet) and set for a
 *   queued reply;
 * - the reply target floor (`reply_to_post_number`) exists in the server's reviewable record but
 *   is not part of any serializer the author may read, so it is not modelled here. A caller that
 *   needs it must capture it at submit time — inventing it would be a guess.
 */
data class PendingPost(
    /** Server reviewable id; the withdraw route addresses this, not the post id. */
    val id: String,
    val raw: String = "",
    val title: String? = null,
    /** `null` = queued new topic; non-null = queued reply inside that topic. */
    val topicId: String? = null,
    val categoryId: String? = null,
    val createdAt: Instant? = null,
) {
    val isNewTopic: Boolean get() = topicId == null
}

/**
 * The extra activity slices a profile can offer beyond the plain `user_actions` filters.
 *
 * Each slice is a different endpoint with a different paging shape, which is why they are not
 * expressed as more `getActions` filter ids:
 * - [Reactions] — `discourse-reactions`, cursor (`before_reaction_user_id`);
 * - [Boosts] — `discourse-boosts`, cursor (`before_boost_id`);
 * - [Votes] — `discourse-topic-voting`, numbered page + `more_topics_url`;
 * - [Solved] — `discourse-solved`, offset with **no** end marker (one page only).
 *
 * [label] is the chip text; a source that cannot serve a slice hides its chip entirely rather
 * than showing a list that is always empty.
 */
enum class UserHistorySlice(val label: String) {
    Reactions("表情回应"),
    Boosts("Boost"),
    Votes("投票"),
    Solved("已解决"),
}
