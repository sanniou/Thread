package ai.saniou.thread.domain.model.forum

/**
 * Discourse-style topic subscription level (`TopicUser.notification_level`).
 * Sources without subscription semantics simply never expose it.
 */
enum class TopicNotificationLevel(val apiValue: Int) {
    MUTED(0),
    REGULAR(1),
    TRACKING(2),
    WATCHING(3),
    WATCHING_FIRST_POST(4);

    companion object {
        fun fromApiValue(value: Int?): TopicNotificationLevel? =
            entries.firstOrNull { it.apiValue == value }
    }
}

/**
 * A topic read window: the stream order plus the already-loaded posts.
 *
 * Discourse loads a window of posts around a target floor and returns the full id stream so the
 * reader can page by `post_number`. [postPositions] maps post id -> floor number so a caller can
 * resolve `reply_to_post_number` without a second request.
 *
 * @param topic resolved topic header; null for posts-only windows
 * @param posts loaded posts in stream order
 * @param stream full ordered post id stream (may contain ids whose post is not loaded)
 * @param postPositions post id -> post number for every loaded post
 * @param highestPostNumber last floor in the topic
 * @param notificationLevel current subscription level when the server includes it
 * @param validReactions reaction ids the site offers (`topic_view.valid_reactions`);
 *   empty when `discourse-reactions` is not enabled on the site
 */
data class TopicWindow(
    val topic: Topic? = null,
    val posts: List<Comment> = emptyList(),
    val stream: List<String> = emptyList(),
    val postPositions: Map<String, Int> = emptyMap(),
    val highestPostNumber: Int = 0,
    val notificationLevel: TopicNotificationLevel? = null,
    val bookmarked: Boolean = false,
    val suggestedTopics: List<Topic> = emptyList(),
    val validReactions: List<String> = emptyList(),
)

/** Target selector for [ai.saniou.thread.domain.source.TopicStreamConnector.getTopicWindow]. */
data class TopicWindowRequest(
    val topicId: String? = null,
    val slug: String? = null,
    val postNumber: Int? = null,
    /** Ask the server to record a visit (`track_visit=true`). */
    val trackVisit: Boolean = false,
    /** Server-side post filter (`summary`, `all`, `author`...). */
    val filter: String? = null,
    /** Comma separated usernames for `username_filters`. */
    val usernameFilters: String? = null,
    /** Restrict to first-level replies (`filter_top_level_replies=true`). */
    val filterTopLevelReplies: Boolean = false,
) {
    init {
        require(!topicId.isNullOrBlank() || !slug.isNullOrBlank()) {
            "Topic window requires a topic id or slug"
        }
        require(postNumber == null || postNumber > 0) { "Post number must be positive" }
    }
}
