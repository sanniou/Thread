package ai.saniou.thread.v2.thread

import androidx.compose.runtime.Immutable

/**
 * Port models shared by [ThreadDependenciesV2] and its wiring/fakes.
 *
 * Kept apart from the port itself so the interface file stays readable; these are the shapes
 * the reading page consumes, never domain payloads.
 */

@Immutable
data class ThreadReactionUpdateV2(
    val reactions: List<ThreadReactionV2> = emptyList(),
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
data class NestedRepliesPageV2(
    val replies: List<ThreadNestedReplyV2> = emptyList(),
    val nextCursor: String? = null,
    val total: Int? = null,
)

@Immutable
data class SetLikeV2(
    val topicId: String,
    val postId: String,
    val liked: Boolean,
)

/** One non-body field that changed in a revision, already labelled for the sheet. */
@Immutable
data class ThreadRevisionFieldV2(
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
data class ThreadRevisionV2(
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
    val metaChanges: List<ThreadRevisionFieldV2> = emptyList(),
) {
    val hasPrevious: Boolean get() = previousRevision != null && previousRevision != currentRevision

    val hasNext: Boolean get() = nextRevision != null && nextRevision != currentRevision

    val actorLabel: String get() = displayName ?: username

    val hasMultipleVersions: Boolean get() = versionCount > 1
}

/** One AI topic summary, already reduced to what the sheet renders. */
@Immutable
data class ThreadSummaryV2(
    val text: String = "",
    val algorithm: String? = null,
    val outdated: Boolean = false,
    val canRegenerate: Boolean = false,
    val newPostsSinceSummary: Int = 0,
    val done: Boolean = true,
)

/** One reader who is typing in this topic. */
@Immutable
data class ThreadTypingUserV2(
    val id: String,
    val username: String,
    val name: String? = null,
    val avatarUrl: String? = null,
)

/** The presence roster and its cursor. */
@Immutable
data class ThreadPresenceV2(
    val users: List<ThreadTypingUserV2> = emptyList(),
    val messageId: Long = -1,
)

/** What a live message means for the open page. */
enum class ThreadLiveKindV2 {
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
data class ThreadLiveEventV2(
    val channel: String,
    val messageId: Long,
    val kind: ThreadLiveKindV2,
    val postId: String? = null,
    val postNumber: Long? = null,
    val notificationLevel: Int? = null,
    val entering: List<ThreadTypingUserV2> = emptyList(),
    val leavingUserIds: List<String> = emptyList(),
)

/** One poll's answer; [retryAfterSeconds] is the server's own 429 backoff. */
@Immutable
data class ThreadLivePollV2(
    val events: List<ThreadLiveEventV2> = emptyList(),
    val retryAfterSeconds: Int? = null,
)
