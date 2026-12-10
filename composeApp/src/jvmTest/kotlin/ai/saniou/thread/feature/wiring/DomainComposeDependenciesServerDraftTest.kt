package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.RemoteDraft
import ai.saniou.thread.domain.model.forum.RemoteDraftConflictException
import ai.saniou.thread.domain.model.forum.RemoteDraftSaveResult
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.source.DefaultConnectorRegistry
import ai.saniou.thread.domain.source.DraftConnector
import ai.saniou.thread.feature.compose.ComposeDraft
import ai.saniou.thread.feature.compose.ComposeDraftOrigin
import ai.saniou.thread.feature.compose.ComposeDraftSaveOutcome
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Server-draft merge at the wiring layer: the local repository and the connector are both
 * real adapters, only the transport stub is fake.
 */
class DomainComposeDependenciesServerDraftTest {

    private fun dependencies(
        store: FakePostDraftStore,
        connector: FakeServerDraftConnector,
    ): DomainComposeDependencies {
        val capabilities: SourceCapabilities = posting(requiresTitle = true)
            .copy(supportsServerDrafts = true)
        val source = fakeComposeSource("discourse", capabilities)
        val registry = DefaultConnectorRegistry(
            sources = setOf(source),
            draftConnectors = setOf(connector),
        )
        return DomainComposeDependencies(
            sourceRepository = FakeComposeSourceRepository(listOf(source)),
            postRepository = FakePostRepository(),
            draftRepository = store,
            draftConnectorRegistry = registry,
        )
    }

    private fun local(store: FakePostDraftStore, at: Long, body: String) {
        store.stored[PostDraftKey("discourse", PostDraftTargetKind.CHANNEL, "5").stableKey] =
            SavedPostDraft(
                key = PostDraftKey("discourse", PostDraftTargetKind.CHANNEL, "5"),
                draft = PostDraft(content = body, title = "本机标题"),
                updatedAtEpochMillis = at,
            )
    }

    @Test
    fun aNewerServerDraftWinsAndKeepsTheLocalSequence() = runTest {
        val store = FakePostDraftStore()
        local(store, at = 100, body = "本机正文")
        val connector = FakeServerDraftConnector(
            remote = RemoteDraft(
                key = "thread:new:5",
                data = """{"reply":"服务器正文","title":"服务器标题"}""",
                sequence = 4,
                updatedAtEpochMillis = 200,
            ),
        )

        val stored = dependencies(store, connector).loadStoredDraft("discourse", "5")

        assertNotNull(stored)
        assertEquals(ComposeDraftOrigin.Server, stored.origin)
        assertEquals("服务器正文", stored.draft.body)
        assertEquals("服务器标题", stored.draft.title)
        assertEquals(4, stored.remoteSequence)
        assertEquals("服务器正文", stored.baseDraft?.body)
    }

    @Test
    fun aNewerLocalDraftStaysButCarriesTheServerBase() = runTest {
        val store = FakePostDraftStore()
        local(store, at = 300, body = "本机新正文")
        val connector = FakeServerDraftConnector(
            remote = RemoteDraft(
                key = "thread:new:5",
                data = """{"reply":"旧服务器正文","title":"旧标题"}""",
                sequence = 2,
                updatedAtEpochMillis = 100,
            ),
        )

        val stored = dependencies(store, connector).loadStoredDraft("discourse", "5")

        assertNotNull(stored)
        assertEquals(ComposeDraftOrigin.Local, stored.origin)
        assertEquals("本机新正文", stored.draft.body)
        assertEquals(2, stored.remoteSequence)
        assertEquals("旧服务器正文", stored.baseDraft?.body)
    }

    @Test
    fun a409IsAnOutcomeWithBothVersionsAndTheBase() = runTest {
        val store = FakePostDraftStore()
        val connector = FakeServerDraftConnector(
            remote = RemoteDraft(
                key = "thread:new:5",
                data = """{"reply":"服务器正文"}""",
                sequence = 9,
            ),
            conflict = true,
        )
        val dependencies = dependencies(store, connector)

        val outcome = dependencies.saveStoredDraft(
            sourceId = "discourse",
            channelId = "5",
            draft = ComposeDraft(title = "本机标题", body = "本机正文"),
            remoteSequence = 8,
            baseDraft = ComposeDraft(title = "基线标题", body = "基线正文"),
        )

        assertIs<ComposeDraftSaveOutcome.Conflict>(outcome)
        assertEquals(9, outcome.remoteSequence)
        assertTrue(outcome.canForce)
        assertEquals("本机正文", outcome.local.body)
        assertEquals("服务器正文", outcome.remote.body)
        assertEquals("基线正文", outcome.base?.body)
        // The local copy is already durable before the dialog opens.
        assertEquals("本机正文", store.stored.values.single().draft.content)
    }

    @Test
    fun aSuccessfulSaveReturnsTheNewSequenceAndTheServerPayload() = runTest {
        val connector = FakeServerDraftConnector()
        val dependencies = dependencies(FakePostDraftStore(), connector)

        val outcome = dependencies.saveStoredDraft(
            sourceId = "discourse",
            channelId = "5",
            draft = ComposeDraft(title = "标题", body = "正文"),
            remoteSequence = 1,
            baseDraft = null,
        )

        assertIs<ComposeDraftSaveOutcome.Saved>(outcome)
        assertEquals(2, outcome.remoteSequence)
        assertEquals(
            """{"reply":"正文","title":"标题","action":"create_topic","categoryId":5}""",
            connector.remote?.data,
        )
    }
}

private class FakeServerDraftConnector(
    var remote: RemoteDraft? = null,
    private val conflict: Boolean = false,
) : DraftConnector {
    override val sourceId: String = "discourse"
    override val supportsForceSave: Boolean = true

    override fun composerDraftKey(targetKind: PostDraftTargetKind, targetId: String): String =
        "thread:new:$targetId"

    override suspend fun getDrafts(offset: Int, limit: Int): Result<List<RemoteDraft>> =
        Result.success(listOfNotNull(remote))

    override suspend fun getDraft(key: String): Result<RemoteDraft?> = Result.success(remote)

    override suspend fun saveDraft(
        key: String,
        data: String,
        sequence: Int,
        force: Boolean,
    ): Result<RemoteDraftSaveResult> {
        if (conflict) return Result.failure(RemoteDraftConflictException())
        val next = sequence + 1
        remote = RemoteDraft(key = key, data = data, sequence = next)
        return Result.success(RemoteDraftSaveResult(next))
    }

    override suspend fun deleteDraft(key: String, sequence: Int): Result<Unit> {
        remote = null
        return Result.success(Unit)
    }
}
