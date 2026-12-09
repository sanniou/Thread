package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.repository.PostDraftRepository
import kotlinx.coroutines.flow.first

/**
 * Topic-scoped reply drafts.
 *
 * `loadDraft` runs *before* the thread read, so the source id is not known yet: the
 * draft index is scanned by topic id, which is unique within a source. Once the
 * thread loaded, [sourceIdFor] answers directly and save/discard use the exact key.
 */
internal class ThreadDraftPort(
    private val repository: PostDraftRepository?,
    private val nowMs: () -> Long,
    private val sourceIdFor: (topicId: String) -> String?,
) {
    suspend fun save(topicId: String, text: String) {
        val target = repository ?: return
        val sourceId = sourceIdFor(topicId) ?: return
        target.save(
            SavedPostDraft(
                key = PostDraftKey(sourceId, PostDraftTargetKind.TOPIC, topicId),
                draft = PostDraft(content = text),
                updatedAtEpochMillis = nowMs(),
            ),
        )
    }

    suspend fun load(topicId: String): String? {
        val target = repository ?: return null
        val match = topicDraft(target, topicId) ?: return null
        return match.draft.content.takeIf { it.isNotBlank() }
    }

    suspend fun discard(topicId: String) {
        val target = repository ?: return
        val sourceId = sourceIdFor(topicId)
        if (sourceId != null) {
            target.discard(PostDraftKey(sourceId, PostDraftTargetKind.TOPIC, topicId))
            return
        }
        val match = topicDraft(target, topicId) ?: return
        target.discard(match.key)
    }

    private suspend fun topicDraft(
        target: PostDraftRepository,
        topicId: String,
    ): SavedPostDraft? = runCatching { target.observeAll().first() }
        .getOrDefault(emptyList())
        .firstOrNull { entry ->
            entry.key.targetKind == PostDraftTargetKind.TOPIC && entry.key.targetId == topicId
        }
}
