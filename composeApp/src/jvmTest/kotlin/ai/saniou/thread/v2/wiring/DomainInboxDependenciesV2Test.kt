package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.content.ContentReference
import ai.saniou.thread.domain.model.content.ContentReferenceKind
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxFilterCounts
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxPage
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.InboxPagingRepository
import ai.saniou.thread.domain.repository.InboxRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.inbox.InboxFilterKindV2
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Inbox adapter: chip -> repository filter mapping, real totals/counts, actor
 * and absolute-time mapping, and the source mute writes.
 */
class DomainInboxDependenciesV2Test {

    private val now = 1_700_100_000_000L

    @Test
    fun eachChipMapsToARealRepositoryFilter() = runTest {
        val paging = FakeInboxPaging()
        val dependencies = dependencies(paging)

        dependencies.loadPage(InboxFilterKindV2.All, offset = 0, limit = 50).getOrThrow()
        dependencies.loadPage(InboxFilterKindV2.Unread, offset = 50, limit = 50).getOrThrow()
        dependencies.loadPage(InboxFilterKindV2.Mentions, offset = 0, limit = 50).getOrThrow()
        dependencies.loadPage(InboxFilterKindV2.System, offset = 0, limit = 50).getOrThrow()

        assertEquals(
            listOf(
                InboxFilter() to 0,
                InboxFilter(unreadOnly = true) to 50,
                InboxFilter(kind = InboxKind.MENTION) to 0,
                InboxFilter(systemOnly = true) to 0,
            ),
            paging.filterCalls,
        )
    }

    @Test
    fun pageCarriesRepositoryTotalsCountsAndMappedRows() = runTest {
        val paging = FakeInboxPaging(
            page = InboxPage(
                items = listOf(event(id = "m1", actor = "岛民甲")),
                total = 81,
                limit = 50,
                offset = 0,
            ),
            counts = InboxFilterCounts(all = 81, unread = 40, mentions = 3, system = 2),
        )
        val dependencies = dependencies(paging)

        val page = dependencies.loadPage(InboxFilterKindV2.All, offset = 0, limit = 50).getOrThrow()

        assertEquals(81, page.totalCount)
        assertEquals(81, page.counts.all)
        assertEquals(40, page.counts.unread)
        val item = page.items.single()
        assertEquals("岛民甲", item.actorName)
        assertEquals("A岛", item.sourceName)
        assertEquals("刚刚", item.timeLabel)
        assertTrue(item.absoluteTimeLabel.isNotBlank())
        assertTrue(item.canOpenContent)
    }

    @Test
    fun markAllReadUsesTheActiveChipFilter() = runTest {
        val inbox = FakeInboxRepository()
        val dependencies = dependencies(FakeInboxPaging(), inbox = inbox)

        dependencies.markAllRead(InboxFilterKindV2.Unread).getOrThrow()
        dependencies.markAllRead(InboxFilterKindV2.Mentions).getOrThrow()

        assertEquals(
            listOf(InboxFilter(unreadOnly = true), InboxFilter(kind = InboxKind.MENTION)),
            inbox.markAllReadFilters,
        )
    }

    @Test
    fun muteSourcesJoinTheCatalogWithStoredPreferences() = runTest {
        val paging = FakeInboxPaging(mutedSourceIds = setOf("tieba"))
        val dependencies = dependencies(paging)

        val sources = dependencies.muteSources().getOrThrow()

        assertEquals(listOf("nmb", "tieba"), sources.map { it.sourceId })
        assertEquals(listOf("A岛", "贴吧"), sources.map { it.name })
        assertEquals(listOf(false, true), sources.map { it.muted })
    }

    @Test
    fun setSourceMutedWritesThroughTheRepository() = runTest {
        val inbox = FakeInboxRepository()
        val dependencies = dependencies(FakeInboxPaging(), inbox = inbox)

        dependencies.setSourceMuted("nmb", muted = true).getOrThrow()

        assertEquals(listOf("nmb" to true), inbox.muteCalls)
    }

    private fun dependencies(
        paging: FakeInboxPaging,
        inbox: FakeInboxRepository = FakeInboxRepository(),
    ) = DomainInboxDependenciesV2(
        inboxRepository = inbox,
        sourceRepository = InboxFakeSourceRepository(sources()),
        inboxPaging = paging,
        nowMs = { now },
    )

    private fun event(id: String, actor: String?) = InboxEvent(
        id = id,
        kind = InboxKind.MENTION,
        sourceId = "nmb",
        title = "有人提到了你",
        summary = "摘要",
        reference = ContentReference(
            kind = ContentReferenceKind.TOPIC,
            id = "42",
            sourceId = "nmb",
            canonicalUrl = "https://nmb.example/t/42",
        ),
        occurredAt = Instant.fromEpochMilliseconds(now - 1_000),
        actorName = actor,
    )

    private fun sources(): List<Source> = listOf(inboxSource("nmb", "A岛"), inboxSource("tieba", "贴吧"))
}

private fun inboxSource(id: String, name: String): Source = object : Source {
    override val id: String = id
    override val name: String = name
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = SourceCapabilities()
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "登录")

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())

    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)

    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not part of this adapter"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

private class InboxFakeSourceRepository(
    private val sources: List<Source>,
) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.success(AggregatedFeedPage(emptyList()))

    override fun getAvailableSources(): List<Source> = sources

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(sources)

    override fun getSource(sourceId: String): Source? = sources.firstOrNull { it.id == sourceId }
}

private class FakeInboxPaging(
    private val page: InboxPage = InboxPage(items = emptyList(), total = 0),
    private val counts: InboxFilterCounts = InboxFilterCounts(),
    private val mutedSourceIds: Set<String> = emptySet(),
) : InboxPagingRepository {
    val filterCalls = mutableListOf<Pair<InboxFilter, Int>>()

    override suspend fun getInboxPage(filter: InboxFilter, limit: Int, offset: Int): InboxPage {
        filterCalls += filter to offset
        return page
    }

    override suspend fun getInboxFilterCounts(): InboxFilterCounts = counts

    override fun observeMutedSourceIds(): Flow<Set<String>> = flowOf(mutedSourceIds)

    override suspend fun getInboxEvent(id: String): InboxEvent? = page.items.firstOrNull { it.id == id }
}

private class FakeInboxRepository : InboxRepository {
    val markAllReadFilters = mutableListOf<InboxFilter>()
    val muteCalls = mutableListOf<Pair<String, Boolean>>()

    override fun getInbox(filter: InboxFilter): Flow<PagingData<InboxEvent>> =
        flowOf(PagingData.empty())

    override fun observeSummary(): Flow<InboxSummary> = flowOf(InboxSummary())

    override suspend fun upsert(event: InboxEvent) = Unit

    override suspend fun markRead(id: String, read: Boolean) = Unit

    override suspend fun markAllRead(filter: InboxFilter) {
        markAllReadFilters += filter
    }

    override suspend fun setSourceMuted(sourceId: String, muted: Boolean) {
        muteCalls += sourceId to muted
    }

    override suspend fun delete(id: String) = Unit
}
