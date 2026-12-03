package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.forum.PostAttachment
import androidx.compose.runtime.Immutable

/** One thread window request; [cursor] is filled when the connector pages by cursor. */
@Immutable
data class ThreadRequestV2(
    val topicId: String,
    val sourceId: String,
    val page: Int = 1,
    val cursor: String? = null,
    val poOnly: Boolean = false,
    val reverse: Boolean = false,
    /** The route was opened from a PM folder; the page keeps the flag on reloads. */
    val privateMessage: Boolean = false,
)

/** What the composer sends; quote/reply targets are ids, never UI models. */
@Immutable
data class ReplyDraftV2(
    val topicId: String,
    val sourceId: String,
    val text: String,
    val replyToPostId: String? = null,
    val quotePostId: String? = null,
    val attachment: PostAttachment? = null,
)

/**
 * One report reason the server offers, in presentation form.
 *
 * [requiresMessage] marks reasons whose server entry asks for an explanation;
 * the picker still allows an empty message because the connector decides.
 */
@Immutable
data class ReportReasonV2(
    val id: Int,
    val label: String,
    val requiresMessage: Boolean = false,
)

/**
 * The narrow port the thread page needs. Wiring adapts `TopicRepository` /
 * `PostRepository` to this; previews and tests use fakes.
 */
interface ThreadDependenciesV2 {
    suspend fun loadThread(request: ThreadRequestV2): Result<ThreadPageDataV2>

    /** Returns the authoritative like count when the source reports one. */
    suspend fun setPostLiked(request: SetLikeV2): Result<Long?> = Result.success(null)

    suspend fun setPostSaved(topicId: String, postId: String, saved: Boolean): Result<Unit> =
        Result.success(Unit)

    suspend fun sendReply(draft: ReplyDraftV2): Result<ThreadPostV2?> = Result.success(null)

    suspend fun reportPost(topicId: String, postId: String): Result<Unit> = Result.success(Unit)

    /** Server flag/report reasons for the picker; empty when the source exposes none. */
    suspend fun reportReasons(topicId: String): Result<List<ReportReasonV2>> =
        Result.success(emptyList())

    /** Report with a reader-chosen reason and optional message. */
    suspend fun reportPost(
        topicId: String,
        postId: String,
        reasonId: Int?,
        message: String?,
    ): Result<Unit> = reportPost(topicId, postId)

    suspend fun deletePost(topicId: String, postId: String): Result<Unit> = Result.success(Unit)

    suspend fun blockAuthor(sourceId: String, authorId: String): Result<Unit> = Result.success(Unit)

    suspend fun markRead(sourceId: String, topicId: String, postIds: Set<String>): Result<Unit> =
        Result.success(Unit)

    suspend fun saveDraft(topicId: String, text: String) = Unit

    /** Stored reply text for this topic, or null when none exists. */
    suspend fun loadDraft(topicId: String): String? = null

    suspend fun discardDraft(topicId: String) = Unit

    /** Platform file picker; null when unavailable or cancelled. */
    suspend fun pickAttachment(): PostAttachment? = null

    fun copyText(text: String) = Unit

    fun share(title: String, link: String) = Unit

    fun openEditor(postId: String) = Unit

    /** Emoji picker is a platform service; a no-op hides it. */
    fun openEmojiPicker() = Unit

    /**
     * `true` only when this source can read and change a PM topic's recipient set.
     * The reader hides the participants entry for every other source.
     */
    fun supportsPmParticipants(sourceId: String): Boolean = false

    suspend fun pmParticipants(topicId: String): Result<List<PmParticipantV2>> =
        Result.failure(UnsupportedOperationException("私信参与者尚未接入"))

    suspend fun addPmParticipant(topicId: String, username: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("邀请私信参与者尚未接入"))

    suspend fun removePmParticipant(topicId: String, username: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("移除私信参与者尚未接入"))
}

@Immutable
data class SetLikeV2(
    val topicId: String,
    val postId: String,
    val liked: Boolean,
)
