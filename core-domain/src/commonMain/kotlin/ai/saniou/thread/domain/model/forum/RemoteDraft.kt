package ai.saniou.thread.domain.model.forum

/**
 * One server-side composer draft.
 *
 * [data] is the connector-owned composer payload (Discourse stores it as a JSON string);
 * [sequence] is the optimistic-lock counter used by `POST /drafts.json`.
 */
data class RemoteDraft(
    val key: String,
    val data: String,
    val sequence: Int = 0,
    val title: String? = null,
    val excerpt: String? = null,
    val updatedAtEpochMillis: Long? = null,
    val username: String? = null,
    val avatar: String? = null,
    val topicId: String? = null,
    val archetype: String? = null,
)

/** Result of saving a server draft: the new optimistic-lock sequence. */
data class RemoteDraftSaveResult(val sequence: Int)

/** The server rejected a draft save because another device advanced the sequence (HTTP 409). */
class RemoteDraftConflictException(
    message: String = "Draft sequence conflict",
) : Exception(message)
