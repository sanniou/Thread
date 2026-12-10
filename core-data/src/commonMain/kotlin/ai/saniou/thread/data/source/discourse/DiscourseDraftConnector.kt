package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.source.discourse.remote.dto.toDomain
import ai.saniou.thread.domain.model.forum.RemoteDraft
import ai.saniou.thread.domain.model.forum.RemoteDraftConflictException
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.RemoteDraftSaveResult
import ai.saniou.thread.domain.source.DraftConnector

/** Server-side composer drafts with optimistic-lock sequences (409 surfaces as a conflict). */
class DiscourseDraftConnector internal constructor(
    private val context: DiscourseConnectorContext,
) : DraftConnector {
    override val sourceId: String get() = context.sourceId

    override val supportsForceSave: Boolean get() = true

    override fun composerDraftKey(targetKind: PostDraftTargetKind, targetId: String): String? =
        when (targetKind) {
            PostDraftTargetKind.CHANNEL -> newTopicDraftKey(targetId)
            PostDraftTargetKind.TOPIC -> replyDraftKey(context.sourceId, targetId)
        }

    override suspend fun getDrafts(offset: Int, limit: Int): Result<List<RemoteDraft>> =
        discourseCall { context.api.getDrafts(offset, limit) }
            .map { response -> response.drafts.map { it.toDomain() } }

    override suspend fun getDraft(key: String): Result<RemoteDraft?> =
        try {
            when (val result = context.api.getDraft(key)) {
                is ai.saniou.thread.network.SaniouResult.Success -> {
                    val draft = result.data
                    Result.success(
                        RemoteDraft(
                            key = key,
                            data = draft.draft?.let { element ->
                                if (element is kotlinx.serialization.json.JsonPrimitive) {
                                    element.content
                                } else {
                                    element.toString()
                                }
                            }.orEmpty(),
                            sequence = draft.draftSequence,
                        ),
                    )
                }

                is ai.saniou.thread.network.SaniouResult.Error -> {
                    if (result.ex.isNotFound()) Result.success(null)
                    else Result.failure(result.ex.asException())
                }
            }
        } catch (error: Exception) {
            Result.failure(error)
        }

    override suspend fun saveDraft(
        key: String,
        data: String,
        sequence: Int,
        force: Boolean,
    ): Result<RemoteDraftSaveResult> = try {
        when (val result = context.api.saveDraft(
            draftKey = key,
            data = data,
            sequence = sequence,
            forceSave = force.takeIf { it },
        )) {
            is ai.saniou.thread.network.SaniouResult.Success ->
                Result.success(RemoteDraftSaveResult(result.data.draftSequence))

            is ai.saniou.thread.network.SaniouResult.Error ->
                if (result.ex.isConflict()) {
                    Result.failure(RemoteDraftConflictException())
                } else {
                    Result.failure(result.ex.asException())
                }
        }
    } catch (error: Exception) {
        Result.failure(error)
    }

    override suspend fun deleteDraft(key: String, sequence: Int): Result<Unit> = try {
        when (val result = context.api.deleteDraft(key, sequence.takeIf { it > 0 })) {
            is ai.saniou.thread.network.SaniouResult.Success -> Result.success(Unit)
            is ai.saniou.thread.network.SaniouResult.Error ->
                if (result.ex.isNotFound()) Result.success(Unit)
                else Result.failure(result.ex.asException())
        }
    } catch (error: Exception) {
        Result.failure(error)
    }
}

/** Stable composer draft keys; the posting connector and the draft connector share them. */
internal fun newTopicDraftKey(channelId: String): String = "thread:new:$channelId"

internal fun replyDraftKey(sourceId: String, topicId: String): String = "thread:$sourceId:$topicId"
