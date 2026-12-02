package ai.saniou.thread.data.repository

import ai.saniou.thread.domain.model.activity.ActivityCenterSnapshot
import ai.saniou.thread.domain.model.activity.ActivityKind
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.activity.IdentityLoginKind
import ai.saniou.thread.domain.model.activity.IdentityValidity
import ai.saniou.thread.domain.model.activity.ProductActionRecord
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionStatus
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.activity.SourceIdentityStatus
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.operations.DiagnosticExport
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.operations.SourceHealth
import ai.saniou.thread.domain.model.operations.SourceOperationalState
import ai.saniou.thread.domain.repository.IdentityRepository
import ai.saniou.thread.domain.repository.OperationsRepository
import ai.saniou.thread.domain.repository.PostDraftRepository
import ai.saniou.thread.domain.repository.ProductActionExecutor
import ai.saniou.thread.domain.repository.ProductActionHistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActivityCenterRepositoryImplTest {
    @Test
    fun snapshotAggregatesIdentitiesSourcesDraftsAndActionsInPriorityOrder() = runBlocking {
        val operations = OperationsSnapshot(
            sources = listOf(
                SourceHealth(
                    id = "offline",
                    name = "Offline",
                    kind = ContentSourceKind.FORUM,
                    state = SourceOperationalState.OFFLINE,
                    enabled = true,
                    primaryItemCount = 3,
                    message = "等待网络",
                ),
                SourceHealth(
                    id = "disabled",
                    name = "Disabled",
                    kind = ContentSourceKind.FORUM,
                    state = SourceOperationalState.DISABLED,
                    enabled = false,
                    primaryItemCount = 0,
                ),
                SourceHealth(
                    id = "nmb",
                    name = "NMB",
                    kind = ContentSourceKind.FORUM,
                    state = SourceOperationalState.READY,
                    enabled = true,
                    primaryItemCount = 10,
                ),
            ),
        )
        val identities = listOf(
            identity("nmb", "NMB", IdentityValidity.EXPIRED, occurredAt = 10, message = "凭证失效"),
            identity("tieba", "Tieba", IdentityValidity.ANONYMOUS, occurredAt = 20),
            identity("plain", "Plain", IdentityValidity.NOT_APPLICABLE, occurredAt = 30),
            identity("valid", "Valid", IdentityValidity.VALID, occurredAt = 40),
        )
        val drafts = listOf(
            draft("nmb", "t1", content = "draft body", updatedAt = 15),
            draft("ghost", "t2", content = "orphan draft", updatedAt = 25),
        )
        val records = listOf(
            record("run", ProductActionStatus.RUNNING, "orphaned", startedAt = 1),
            record("ok", ProductActionStatus.SUCCEEDED, "done", startedAt = 2),
        )
        val history = RecordingProductActionHistory(records)
        val repository = ActivityCenterRepositoryImpl(
            operationsRepository = StaticOperationsRepository(operations),
            identityRepository = StaticIdentityRepository(identities),
            postDraftRepository = StaticPostDraftRepository(drafts),
            actionHistoryRepository = history,
            actionExecutor = StaticExecutor(emptySet()),
        )

        val snapshot = repository.observe().first()

        assertEquals(operations, snapshot.operations)
        assertEquals(identities, snapshot.identities)
        assertEquals(drafts, snapshot.drafts)
        assertEquals(2, snapshot.actionRecords.size)
        val interrupted = snapshot.actionRecords.single { it.id == "run" }
        assertEquals(ProductActionStatus.FAILED, interrupted.status)
        assertEquals("上次运行在完成前中断，可安全重试", interrupted.message)

        val items = snapshot.items
        assertEquals(
            listOf(ActivityState.ACTION_REQUIRED, ActivityState.ACTION_REQUIRED),
            items.take(2).map { it.state },
            items.map { "${it.id}:${it.state}" }.joinToString(),
        )
        assertEquals(
            listOf(
                ActivityState.FAILED,
                ActivityState.FAILED,
                ActivityState.READY,
                ActivityState.READY,
                ActivityState.READY,
                ActivityState.COMPLETED,
            ),
            items.drop(2).map { it.state },
        )

        val identityItem = assertNotNull(items.firstOrNull { it.id == "identity:nmb" })
        assertEquals(ActivityKind.AUTHENTICATION, identityItem.kind)
        assertEquals("凭证失效", identityItem.summary)
        assertEquals("nmb", identityItem.deepLink?.sourceId)

        val sourceItem = assertNotNull(items.firstOrNull { it.id == "source:forum:disabled" })
        assertEquals(ActivityKind.SOURCE, sourceItem.kind)
        assertEquals(ProductActionType.SET_SOURCE_ENABLED, sourceItem.primaryAction?.type)
        assertEquals(true, sourceItem.primaryAction?.enabledValue)

        val offlineItem = assertNotNull(items.firstOrNull { it.id == "source:forum:offline" })
        assertEquals(ProductActionType.REFRESH_SOURCE, offlineItem.primaryAction?.type)
        assertEquals(ProductActionType.CLEAR_SOURCE_DIAGNOSTIC, offlineItem.secondaryAction?.type)

        val availableDraft = assertNotNull(items.firstOrNull { it.id == "draft:nmb:topic:t1" })
        assertEquals(ActivityState.READY, availableDraft.state)
        assertEquals("t1", availableDraft.deepLink?.contentId)

        val orphanDraft = assertNotNull(items.firstOrNull { it.id == "draft:ghost:topic:t2" })
        assertEquals(ActivityState.ACTION_REQUIRED, orphanDraft.state)
        assertNull(orphanDraft.deepLink)
        assertEquals(ProductActionType.DISCARD_DRAFT, orphanDraft.secondaryAction?.type)

        assertEquals(2, snapshot.draftCount)
        assertEquals(2, snapshot.actionRequiredCount)
        assertEquals(2, snapshot.failedCount)

        repository.clearCompletedActions()
        assertEquals(1, history.clearCalls)
    }

    @Test
    fun runningActionPresentInTheExecutorIsNotMarkedInterrupted() = runBlocking {
        val history = RecordingProductActionHistory(
            listOf(record("run", ProductActionStatus.RUNNING, "active", startedAt = 1)),
        )
        val repository = ActivityCenterRepositoryImpl(
            operationsRepository = StaticOperationsRepository(OperationsSnapshot()),
            identityRepository = StaticIdentityRepository(emptyList()),
            postDraftRepository = StaticPostDraftRepository(emptyList()),
            actionHistoryRepository = history,
            actionExecutor = StaticExecutor(setOf("active")),
        )

        val snapshot = repository.observe().first()

        val running = snapshot.actionRecords.single()
        assertEquals(ProductActionStatus.RUNNING, running.status)
        assertEquals(ActivityState.RUNNING, snapshot.items.single().state)
        assertEquals(1, snapshot.runningCount)
        assertNull(running.message)
        assertTrue(snapshot.items.single().deepLink != null)
    }

    private fun identity(
        id: String,
        name: String,
        validity: IdentityValidity,
        occurredAt: Long,
        message: String? = null,
    ) = SourceIdentityStatus(
        sourceId = id,
        sourceName = name,
        validity = validity,
        loginKind = IdentityLoginKind.API,
        supportsLogin = true,
        lastValidatedAtEpochMillis = occurredAt,
        message = message,
    )

    private fun draft(sourceId: String, targetId: String, content: String, updatedAt: Long) =
        SavedPostDraft(
            key = PostDraftKey(sourceId, PostDraftTargetKind.TOPIC, targetId),
            draft = PostDraft(content = content),
            updatedAtEpochMillis = updatedAt,
        )

    private fun record(
        id: String,
        status: ProductActionStatus,
        conflictKey: String,
        startedAt: Long,
    ) = ProductActionRecord(
        id = id,
        type = ProductActionType.REFRESH_SOURCE,
        conflictKey = conflictKey,
        label = "Action $id",
        status = status,
        startedAtEpochMillis = startedAt,
        finishedAtEpochMillis = if (status == ProductActionStatus.RUNNING) null else startedAt + 1,
    )
}

private class StaticOperationsRepository(
    private val snapshot: OperationsSnapshot,
) : OperationsRepository {
    override fun observe(): Flow<OperationsSnapshot> = flowOf(snapshot)
    override suspend fun clearRefreshDiagnostic(sourceId: String) = Unit
    override suspend fun exportDiagnostic(): DiagnosticExport =
        DiagnosticExport(payload = "{}", generatedAtEpochMillis = 0, sourceCount = 0)
}

private class StaticIdentityRepository(
    private val identities: List<SourceIdentityStatus>,
) : IdentityRepository {
    override fun observe(): Flow<List<SourceIdentityStatus>> = flowOf(identities)
    override suspend fun markAuthenticated(sourceId: String, validatedAtEpochMillis: Long) = Unit
    override suspend fun markExpired(sourceId: String, message: String?, detectedAtEpochMillis: Long) = Unit
    override suspend fun clear(sourceId: String) = Unit
}

private class StaticPostDraftRepository(
    private val drafts: List<SavedPostDraft>,
) : PostDraftRepository {
    override fun observeAll(): Flow<List<SavedPostDraft>> = flowOf(drafts)
    override suspend fun get(key: PostDraftKey): SavedPostDraft? = drafts.firstOrNull { it.key == key }
    override suspend fun save(draft: SavedPostDraft) = Unit
    override suspend fun discard(key: PostDraftKey) = Unit
}

private class RecordingProductActionHistory(
    private val records: List<ProductActionRecord>,
) : ProductActionHistoryRepository {
    var clearCalls = 0
    override fun observe(): Flow<List<ProductActionRecord>> = flowOf(records)
    override suspend fun upsert(record: ProductActionRecord) = Unit
    override suspend fun clearCompleted() {
        clearCalls += 1
    }
}

private class StaticExecutor(
    running: Set<String>,
) : ProductActionExecutor {
    override val runningConflictKeys: StateFlow<Set<String>> = MutableStateFlow(running)
    override suspend fun execute(request: ProductActionRequest) =
        Result.failure<ai.saniou.thread.domain.model.activity.ProductActionResult>(
            UnsupportedOperationException("not used"),
        )
}
