package ai.saniou.thread.domain.model.forum

/**
 * One server-side AI summary of a topic (`discourse-ai`).
 *
 * The plugin's own serializer is `{summarized_text, algorithm, outdated, can_regenerate,
 * new_posts_since_summary, updated_at, done}`. [done] false means the plugin is still streaming
 * the answer through MessageBus; the reader keeps the partial text and does not offer
 * "regenerate" until it is done.
 */
data class TopicSummary(
    val text: String,
    val algorithm: String? = null,
    val outdated: Boolean = false,
    val canRegenerate: Boolean = false,
    val newPostsSinceSummary: Int = 0,
    val updatedAt: String? = null,
    val done: Boolean = true,
)

/** One side of a `Hash#diff` change (`[previous, current]` or `{previous, current}`). */
data class RevisionFieldChange(
    val previous: String? = null,
    val current: String? = null,
)

/**
 * One post revision (`GET /posts/{id}/revisions/{version}.json`).
 *
 * The navigation fields (`first`, `previous`, `current`, `next`, `last`) are the server's own
 * neighbours, so a history sheet never has to guess which version came before. [inlineDiff]
 * is the plugin's single-column HTML diff (`<ins>`/`<del>`); the two side-by-side variants are
 * kept because the reference's desktop mode renders them.
 */
data class PostRevision(
    val postId: String,
    val firstRevision: Int,
    val previousRevision: Int?,
    val currentRevision: Int,
    val nextRevision: Int?,
    val lastRevision: Int,
    val currentVersion: Int,
    val versionCount: Int,
    val username: String,
    val displayName: String? = null,
    val actingUserName: String? = null,
    val avatarUrl: String? = null,
    val createdAt: String? = null,
    val editReason: String? = null,
    val previousHidden: Boolean = false,
    val currentHidden: Boolean = false,
    val canEdit: Boolean = false,
    val diffError: Boolean = false,
    val inlineDiff: String? = null,
    val sideBySideDiff: String? = null,
    val sideBySideMarkdownDiff: String? = null,
    val titleChange: RevisionFieldChange? = null,
    val tagsChange: RevisionFieldChange? = null,
    val categoryChange: RevisionFieldChange? = null,
    val replyToPostNumberChange: RevisionFieldChange? = null,
    val wikiChange: RevisionFieldChange? = null,
    val localeChange: RevisionFieldChange? = null,
) {
    /** True when the revision has a real predecessor to navigate to. */
    val hasPrevious: Boolean get() = previousRevision != null && previousRevision != currentRevision

    val hasNext: Boolean get() = nextRevision != null && nextRevision != currentRevision

    val hasMultipleVersions: Boolean get() = versionCount > 1

    /** Non-body fields that changed in this revision, already labelled for the sheet. */
    val metaChanges: List<Pair<String, RevisionFieldChange>>
        get() = buildList {
            titleChange?.let { add("标题" to it) }
            tagsChange?.let { add("标签" to it) }
            categoryChange?.let { add("分类" to it) }
            replyToPostNumberChange?.let { add("回复楼层" to it) }
            wikiChange?.let { add("Wiki" to it) }
            localeChange?.let { add("语言" to it) }
        }
}

/** What kind of event a MessageBus message on a topic channel carries. */
enum class TopicLiveKind {
    /** A new post was created (`type=created`). */
    PostCreated,

    /** A post changed; the payload names its id but not the new body. */
    PostChanged,

    /** `reload_topic` — the topic itself changed (locked, pinned, deleted…). */
    ReloadTopic,

    /** `notification_level_change` — the reader's watch level changed elsewhere. */
    NotificationLevel,

    /** `discourse-reactions` changed a post's reactions. */
    Reaction,

    /** Presence: somebody started or stopped typing. */
    Typing,

    /** A message this reader does not consume; kept so the cursor still advances. */
    Other,
}

/**
 * One topic/subscription message, already reduced to the facts the reader acts on.
 *
 * [messageId] is the MessageBus cursor: the next poll sends it back so the same message is
 * never delivered twice. [channel] stays on the message because one poll carries several
 * channels (topic, reactions, presence).
 */
data class TopicLiveMessage(
    val channel: String,
    val messageId: Long,
    val kind: TopicLiveKind,
    val postId: String? = null,
    val postNumber: Long? = null,
    val notificationLevel: Int? = null,
    val refreshStream: Boolean = false,
    /** Presence: readers who started typing (`entering_users`). */
    val entering: List<TypingUser> = emptyList(),
    /** Presence: ids of readers who stopped typing (`leaving_user_ids`). */
    val leavingUserIds: List<String> = emptyList(),
    /** Raw `data` object of the message, for plugin channels the caller parses itself. */
    val raw: String? = null,
)

/** One reader who is typing in a topic (presence channel). */
data class TypingUser(
    val id: String,
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
)

/**
 * The presence roster of one topic.
 *
 * [messageId] is the cursor of the presence channel at the moment of the snapshot; polling
 * from it avoids replaying the users who were already there. `-1` means the server did not
 * report one and the channel starts from "now".
 */
data class TypingPresence(
    val users: List<TypingUser> = emptyList(),
    val messageId: Long = -1,
)

/** The answer of one MessageBus poll. */
data class LivePoll(
    val messages: List<TopicLiveMessage> = emptyList(),
    /** `__seq` echoed by the server, when it sent one. */
    val sequence: Long? = null,
    /** Seconds the server asked the client to wait (429 `Retry-After`), when present. */
    val retryAfterSeconds: Int? = null,
)
