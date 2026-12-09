package ai.saniou.thread.feature.thread

import androidx.compose.runtime.Immutable

/**
 * Port models shared by [ThreadDependencies] and its wiring/fakes.
 *
 * Kept apart from the port itself so the interface file stays readable; these are the shapes
 * the reading page consumes, never domain payloads.
 */

@Immutable
data class ThreadReactionUpdate(
    val reactions: List<ThreadReaction> = emptyList(),
    val mine: String? = null,
)

/**
 * One loaded page of 楼中楼.
 *
 * [nextCursor] is opaque and adapter-owned; `null` means the server declared the end.
 * [total] is the server's own sub-comment count when it reported one, so the page can say
 * "还有 N 条" without dividing anything by a page size.
 */
@Immutable
data class NestedRepliesPage(
    val replies: List<ThreadNestedReply> = emptyList(),
    val nextCursor: String? = null,
    val total: Int? = null,
)

@Immutable
data class SetLike(
    val topicId: String,
    val postId: String,
    val liked: Boolean,
)

/** One non-body field that changed in a revision, already labelled for the sheet. */
@Immutable
data class ThreadRevisionField(
    val label: String,
    val previous: String? = null,
    val current: String? = null,
)

/**
 * One post revision in presentation form.
 *
 * [inlineDiff] is the server's HTML diff (`<ins>`/`<del>`); the reading surface paints it with
 * its body grammar instead of printing raw tags. [diffError] / [hidden] keep the sheet honest
 * when the server withheld the diff.
 */
@Immutable
data class ThreadRevision(
    val postId: String,
    val currentRevision: Int,
    val firstRevision: Int,
    val previousRevision: Int?,
    val nextRevision: Int?,
    val lastRevision: Int,
    val versionCount: Int,
    val username: String,
    val displayName: String? = null,
    val actingUserName: String? = null,
    val avatarUrl: String? = null,
    val timeLabel: String = "",
    val editReason: String? = null,
    val hidden: Boolean = false,
    val diffError: Boolean = false,
    val inlineDiff: String? = null,
    val sideBySideDiff: String? = null,
    val metaChanges: List<ThreadRevisionField> = emptyList(),
) {
    val hasPrevious: Boolean get() = previousRevision != null && previousRevision != currentRevision

    val hasNext: Boolean get() = nextRevision != null && nextRevision != currentRevision

    val actorLabel: String get() = displayName ?: username

    val hasMultipleVersions: Boolean get() = versionCount > 1
}

/** One AI topic summary, already reduced to what the sheet renders. */
@Immutable
data class ThreadSummary(
    val text: String = "",
    val algorithm: String? = null,
    val outdated: Boolean = false,
    val canRegenerate: Boolean = false,
    val newPostsSinceSummary: Int = 0,
    val done: Boolean = true,
)

/** One reader who is typing in this topic. */
@Immutable
data class ThreadTypingUser(
    val id: String,
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
)

/** The presence roster and its cursor. */
@Immutable
data class ThreadPresence(
    val users: List<ThreadTypingUser> = emptyList(),
    val messageId: Long = -1,
)

/** What a live message means for the open page. */
enum class ThreadLiveKind {
    PostCreated,
    PostChanged,
    ReloadTopic,
    NotificationLevel,
    Reaction,
    Typing,
    Other,
}

/** One MessageBus event, mapped to the facts the page acts on. */
@Immutable
data class ThreadLiveEvent(
    val channel: String,
    val messageId: Long,
    val kind: ThreadLiveKind,
    val postId: String? = null,
    val postNumber: Long? = null,
    val notificationLevel: Int? = null,
    val entering: List<ThreadTypingUser> = emptyList(),
    val leavingUserIds: List<String> = emptyList(),
)

/** One poll's answer; [retryAfterSeconds] is the server's own 429 backoff. */
@Immutable
data class ThreadLivePoll(
    val events: List<ThreadLiveEvent> = emptyList(),
    val retryAfterSeconds: Int? = null,
)
