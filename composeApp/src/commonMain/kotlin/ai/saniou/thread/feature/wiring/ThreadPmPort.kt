package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.feature.thread.PmParticipant

/**
 * Discourse PM participant management, addressed by topic id.
 *
 * The reader carries no source id on its participant actions, so the topic→source
 * map is injected. Every method fails loudly when the source has no capable
 * connector — the sheet is only reachable when [supports] is true, so a failure
 * here means the capability changed under the page, not a silent no-op.
 */
internal class ThreadPmPort(
    private val registry: ConnectorRegistry?,
    private val sourceIdFor: (topicId: String) -> String?,
) {
    fun supports(sourceId: String): Boolean =
        registry?.privateMessages(sourceId)?.supportsParticipantManagement == true

    suspend fun participants(topicId: String): Result<List<PmParticipant>> {
        val connector = connector(topicId) ?: return unsupported()
        return connector.participants(topicId).map { participants ->
            participants.map { participant ->
                PmParticipant(
                    userId = participant.userId,
                    username = participant.username,
                    name = participant.name,
                )
            }
        }
    }

    suspend fun addParticipant(topicId: String, username: String): Result<Unit> {
        val connector = connector(topicId) ?: return unsupported()
        return connector.addParticipant(topicId, username)
    }

    suspend fun removeParticipant(topicId: String, username: String): Result<Unit> {
        val connector = connector(topicId) ?: return unsupported()
        return connector.removeParticipant(topicId, username)
    }

    private fun connector(topicId: String) =
        sourceIdFor(topicId)?.let { registry?.privateMessages(it) }

    private fun <T> unsupported(): Result<T> =
        Result.failure(UnsupportedOperationException("该来源未接入私信参与者"))
}
