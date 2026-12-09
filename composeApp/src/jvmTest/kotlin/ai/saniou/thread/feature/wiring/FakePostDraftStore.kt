package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.repository.PostDraftRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * In-memory `PostDraftRepository` for wiring tests. Mirrors the real repository's
 * observable shape without touching settings storage; `observeAll` snapshots the map
 * because the adapters only call `.first()`.
 */
internal class FakePostDraftStore : PostDraftRepository {
    val stored: MutableMap<String, SavedPostDraft> = linkedMapOf()
    val discarded: MutableList<PostDraftKey> = mutableListOf()

    override fun observeAll(): Flow<List<SavedPostDraft>> = flowOf(stored.values.toList())

    override suspend fun get(key: PostDraftKey): SavedPostDraft? = stored[key.stableKey]

    override suspend fun save(draft: SavedPostDraft) {
        stored[draft.key.stableKey] = draft
    }

    override suspend fun discard(key: PostDraftKey) {
        stored.remove(key.stableKey)
        discarded += key
    }
}
