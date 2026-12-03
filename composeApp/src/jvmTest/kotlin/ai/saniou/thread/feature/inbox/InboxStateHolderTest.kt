package ai.saniou.thread.feature.inbox

import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.content.LinkResolution
import ai.saniou.thread.domain.repository.ContentLinkRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.feature.inbox.InboxContract.Event
import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class InboxStateHolderTest {

    @Test
    fun initialPagingUsesTheDefaultFilter() = runTest {
        val harness = InboxHarness(backgroundScope)
        collectInboxPaging(backgroundScope, harness.holder)
        runCurrent()

        assertEquals(listOf(InboxFilter()), harness.repository.filters)
        assertEquals(InboxFilter(), harness.state.filter)
    }

    @Test
    fun filterEventsAreReducedAndRestartPagingWithTheSameFilter() = runTest {
        val harness = InboxHarness(backgroundScope)
        collectInboxPaging(backgroundScope, harness.holder)
        runCurrent()

        harness.holder.onEvent(Event.UnreadOnlyChanged(true))
        harness.holder.onEvent(Event.IncludeMutedChanged(true))
        harness.holder.onEvent(Event.SourceChanged("source-a"))
        harness.holder.onEvent(Event.KindChanged(InboxKind.MENTION))
        runCurrent()

        val expected = InboxFilter(
            unreadOnly = true,
            includeMuted = true,
            sourceId = "source-a",
            kind = InboxKind.MENTION,
        )
        assertEquals(expected, harness.state.filter)
        assertEquals(expected, harness.repository.filters.last())
    }

    @Test
    fun queryChangesAreTruncatedBeforeReachingTheRepository() = runTest {
        val harness = InboxHarness(backgroundScope)
        collectInboxPaging(backgroundScope, harness.holder)
        runCurrent()

        harness.holder.onEvent(Event.QueryChanged("q".repeat(200)))
        runCurrent()

        assertEquals(160, harness.state.filter.query.length)
        assertEquals(160, harness.repository.filters.last().query.length)
    }

    @Test
    fun summaryIsCollectedIntoState() = runTest {
        val harness = InboxHarness(backgroundScope)
        val summary = InboxSummary(total = 4, unread = 2)
        harness.repository.summary.value = summary
        runCurrent()

        assertEquals(summary, harness.state.summary)
    }

    @Test
    fun markReadIsForwardedWithItsFlag() = runTest {
        val harness = InboxHarness(backgroundScope)

        harness.holder.onEvent(Event.MarkRead("event-1"))
        harness.holder.onEvent(Event.MarkRead("event-1", read = false))
        runCurrent()

        assertEquals(
            listOf("event-1" to true, "event-1" to false),
            harness.repository.markReadCalls,
        )
        assertNull(harness.state.message)
    }

    @Test
    fun markAllReadUsesTheCurrentFilterAndShowsTheSuccessMessage() = runTest {
        val harness = InboxHarness(backgroundScope)
        harness.holder.onEvent(Event.UnreadOnlyChanged(true))
        runCurrent()

        harness.holder.onEvent(Event.MarkAllRead)
        runCurrent()

        assertEquals(
            listOf(InboxFilter(unreadOnly = true)),
            harness.repository.markAllReadCalls,
        )
        assertEquals("all-read", harness.state.message)
    }

    @Test
    fun sourceMuteUsesTheMatchingSuccessMessage() = runTest {
        val harness = InboxHarness(backgroundScope)

        harness.holder.onEvent(Event.SetSourceMuted("source-a", muted = true))
        runCurrent()
        assertEquals("muted:source-a", harness.state.message)

        harness.holder.onEvent(Event.MessageShown)
        harness.holder.onEvent(Event.SetSourceMuted("source-a", muted = false))
        runCurrent()
        assertEquals("unmuted:source-a", harness.state.message)
        assertEquals(
            listOf("source-a" to true, "source-a" to false),
            harness.repository.mutes,
        )
    }

    @Test
    fun deleteIsForwardedWithItsId() = runTest {
        val harness = InboxHarness(backgroundScope)

        harness.holder.onEvent(Event.Delete("event-1"))
        runCurrent()

        assertEquals(listOf("event-1"), harness.repository.deleted)
    }

    @Test
    fun mutationFailurePrefersTheThrowableMessage() = runTest {
        val harness = InboxHarness(backgroundScope)
        harness.repository.markAllReadFailure = IllegalStateException("offline")

        harness.holder.onEvent(Event.MarkAllRead)
        runCurrent()

        assertEquals("offline", harness.state.message)
    }

    @Test
    fun mutationFailureWithoutMessageUsesTheFallback() = runTest {
        val harness = InboxHarness(backgroundScope)
        harness.repository.markAllReadFailure = IllegalStateException()

        harness.holder.onEvent(Event.MarkAllRead)
        runCurrent()

        assertEquals("action-failed", harness.state.message)
    }

    @Test
    fun messageShownClearsTheSnackbar() = runTest {
        val harness = InboxHarness(backgroundScope)
        harness.holder.onEvent(Event.MarkAllRead)
        runCurrent()
        assertTrue(harness.state.message != null)

        harness.holder.onEvent(Event.MessageShown)

        assertNull(harness.state.message)
    }

    @Test
    fun openReferenceResolvesOnceAndEmitsExternalEffect() = runTest {
        val harness = InboxHarness(backgroundScope)
        val effects = harness.collectEffects()
        val reference = articleReference()
        harness.links.result = LinkResolution.External("https://example.com/a")

        harness.holder.onEvent(Event.OpenReference(reference))
        runCurrent()

        assertEquals(listOf(reference), harness.links.resolved)
        assertEquals(listOf(InboxEffect.OpenExternal("https://example.com/a")), effects)
    }

    @Test
    fun openReferenceEmitsTheResolvedInternalReference() = runTest {
        val harness = InboxHarness(backgroundScope)
        val effects = harness.collectEffects()
        val reference = articleReference()
        val internal = ContentReference(ContentReferenceKind.TOPIC, "topic-1", sourceId = "source-a")
        harness.links.result = LinkResolution.Internal(internal, availableOffline = true)

        harness.holder.onEvent(Event.OpenReference(reference))
        runCurrent()

        assertEquals(listOf(InboxEffect.OpenInternal(internal)), effects)
    }

    @Test
    fun unsupportedReferenceEmitsTheReason() = runTest {
        val harness = InboxHarness(backgroundScope)
        val effects = harness.collectEffects()
        harness.links.result = LinkResolution.Unsupported("cannot open")

        harness.holder.onEvent(Event.OpenReference(articleReference()))
        runCurrent()

        assertEquals(listOf(InboxEffect.Unsupported("cannot open")), effects)
    }

}

private fun articleReference(): ContentReference =
    ContentReference(ContentReferenceKind.ARTICLE, "article-1")

private fun CoroutineScope.collectEffects(holder: InboxStateHolder): List<InboxEffect> {
    val effects = mutableListOf<InboxEffect>()
    launch { holder.effects.collect { effects += it } }
    return effects
}

private fun collectInboxPaging(scope: CoroutineScope, holder: InboxStateHolder) {
    scope.launch {
        holder.state
            .map { it.inboxPagingData }
            .distinctUntilChanged()
            .collectLatest { paging -> paging.collect { } }
    }
}

private class InboxHarness(private val scope: CoroutineScope) {
    val repository = FakeInboxRepository()
    val links = FakeContentLinkRepository()

    val holder = InboxStateHolder(
        dependencies = InboxDependencies(
            repository = repository,
            links = links,
            texts = InboxTextResolver { text ->
                when (text) {
                    InboxText.AllMarkedRead -> "all-read"
                    is InboxText.SourceMuted -> "muted:${text.sourceId}"
                    is InboxText.SourceUnmuted -> "unmuted:${text.sourceId}"
                    InboxText.ActionFailed -> "action-failed"
                }
            },
        ),
        scope = scope,
    )

    val state: InboxUiState get() = holder.state.value

    fun collectEffects(): List<InboxEffect> = scope.collectEffects(holder)
}

private class FakeContentLinkRepository : ContentLinkRepository {
    val resolved = mutableListOf<ContentReference>()
    var result: LinkResolution = LinkResolution.Unsupported("not configured")

    override suspend fun resolveUrl(url: String): LinkResolution = error("resolveUrl is not used")

    override suspend fun resolveReference(reference: ContentReference): LinkResolution {
        resolved += reference
        return result
    }
}

private class FakeInboxRepository : InboxRepository {
    val filters = mutableListOf<InboxFilter>()
    val summary = MutableStateFlow(InboxSummary())
    val markReadCalls = mutableListOf<Pair<String, Boolean>>()
    val markAllReadCalls = mutableListOf<InboxFilter>()
    val mutes = mutableListOf<Pair<String, Boolean>>()
    val deleted = mutableListOf<String>()
    var markAllReadFailure: Throwable? = null

    override fun getInbox(filter: InboxFilter): Flow<PagingData<InboxEvent>> {
        filters += filter
        return flowOf(PagingData.empty())
    }

    override fun observeSummary(): Flow<InboxSummary> = summary

    override fun observeRecent(limit: Int): Flow<List<InboxEvent>> = flowOf(emptyList())

    override suspend fun upsert(event: InboxEvent) = Unit

    override suspend fun markRead(id: String, read: Boolean) {
        markReadCalls += id to read
    }

    override suspend fun markAllRead(filter: InboxFilter) {
        markAllReadCalls += filter
        markAllReadFailure?.let { throw it }
    }

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean) {
        mutes += sourceId to muted
    }

    override suspend fun delete(id: String) {
        deleted += id
    }
}
