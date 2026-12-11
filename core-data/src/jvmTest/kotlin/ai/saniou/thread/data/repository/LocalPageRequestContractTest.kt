package ai.saniou.thread.data.repository

import ai.saniou.thread.data.contract.ktorfitContract
import ai.saniou.thread.data.manager.CdnManager
import ai.saniou.thread.data.source.nmb.NmbSource
import ai.saniou.thread.data.source.nmb.remote.createNmbXdApi
import ai.saniou.thread.db.table.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.paging.LocalPageRequests
import ai.saniou.thread.domain.paging.PageAnchor
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Instant

/**
 * The UI side of the paging contract, driven through the real stores.
 *
 * Every page in composeApp builds its request with [LocalPageRequests]; those are the
 * exact strings a repository/adaptor validates. Hand-built page-local fingerprints
 * (`library-history`, `inbox-All`) used to reject the *first* page as
 * `StalePageToken`. These tests fail the same way if the shared builder and a
 * validator ever drift apart again: `.getOrThrow()` would throw on page one.
 */
class LocalPageRequestContractTest {

    @Test
    fun libraryHistoryFirstPageLoadsAndTheTokenAppends() = runBlocking {
        TestDb().use { db ->
            (1..5).forEach { index ->
                db.seedTopic("h$index", "历史 $index")
                db.database.historyQueries.insertHistory(
                    type = "post",
                    itemId = "h$index",
                    sourceId = SOURCE_ID,
                    accessTime = index * 10L,
                )
            }
            val repository = HistoryRepositoryImpl(db.database, TestSourceCatalog())

            val first = repository.getHistoryPage(
                typeFilter = null,
                request = LocalPageRequests.history(typeFilter = null, limit = 2),
            ).getOrThrow()
            assertEquals(listOf("h5", "h4"), first.items.postIds())

            val next = assertNotNull(first.next, "five rows at two per page leave a token")
            val second = repository.getHistoryPage(
                typeFilter = null,
                request = LocalPageRequests.history(
                    typeFilter = null,
                    anchor = PageAnchor.After(next),
                    limit = 2,
                ),
            ).getOrThrow()
            assertEquals(listOf("h3", "h2"), second.items.postIds())
        }
    }

    @Test
    fun readLaterFirstPageLoadsAndTheTokenAppends() = runBlocking {
        TestDb().use { db ->
            val repository = ReadLaterRepositoryImpl(db.database)
            (1..4).forEach { index -> repository.add(readLaterItem("t$index", index * 10L)).getOrThrow() }

            val first = repository.getPage(LocalPageRequests.readLater(limit = 2)).getOrThrow()
            assertEquals(listOf("t4", "t3"), first.items.map(ReadLaterItem::targetId))

            val next = assertNotNull(first.next, "four rows at two per page leave a token")
            val second = repository.getPage(
                LocalPageRequests.readLater(anchor = PageAnchor.After(next), limit = 2),
            ).getOrThrow()
            assertEquals(listOf("t2", "t1"), second.items.map(ReadLaterItem::targetId))
        }
    }

    @Test
    fun inboxFirstPageLoadsAndTheTokenAppends() = runBlocking {
        TestDb().use { db ->
            val repository = InboxRepositoryImpl(db.database)
            (1..4).forEach { index -> repository.upsert(inboxEvent("e$index", index * 10L)) }
            val filter = InboxFilter()

            val first = repository.getInboxPage(
                filter = filter,
                request = LocalPageRequests.inbox(filter, limit = 2),
            ).getOrThrow()
            assertEquals(listOf("e4", "e3"), first.items.map(InboxEvent::id))

            val next = assertNotNull(first.next, "four rows at two per page leave a token")
            val second = repository.getInboxPage(
                filter = filter,
                request = LocalPageRequests.inbox(
                    filter = filter,
                    anchor = PageAnchor.After(next),
                    limit = 2,
                ),
            ).getOrThrow()
            assertEquals(listOf("e2", "e1"), second.items.map(InboxEvent::id))
        }
    }

    /** Search is the local NMB cache: the adaptor folds the request string into its token. */
    @Test
    fun searchFirstPageLoadsAndTheTokenAppends() = runBlocking {
        TestDb().use { db ->
            (1..21).forEach { index -> db.seedTopic("s$index", "命中 $index") }
            val source = nmbSource(db)
            val spec = SearchSpec(typeFilter = SearchTypeFilter.TOPIC)

            val first = source.searchPage(
                query = "命中",
                spec = spec,
                request = LocalPageRequests.search("命中", spec),
            ).getOrThrow()
            assertEquals(LocalPageRequests.SEARCH_PAGE_SIZE, first.topics.items.size)

            val next = assertNotNull(first.topics.next, "21 local hits at 20 per page leave a token")
            val second = source.searchPage(
                query = "命中",
                spec = spec,
                request = LocalPageRequests.search("命中", spec, anchor = PageAnchor.After(next)),
            ).getOrThrow()
            assertEquals(1, second.topics.items.size)
        }
    }

    private fun nmbSource(db: TestDb): NmbSource {
        val api = ktorfitContract().ktorfit.createNmbXdApi()
        return NmbSource(
            nmbXdApi = api,
            db = db.database,
            settingsRepository = SettingsRepositoryImpl(db.database),
            cdnManager = CdnManager(api),
        )
    }

    private suspend fun TestDb.seedTopic(id: String, title: String) {
        database.topicQueries.upsertTopic(
            Topic(
                id = id,
                sourceId = SOURCE_ID,
                channelId = "4",
                commentCount = 0,
                authorId = "u",
                authorName = "作者",
                title = title,
                content = title,
                summary = title,
                agreeCount = 0,
                disagreeCount = 0,
                isCollected = false,
                createdAt = 1_700_000_000,
                lastReplyAt = 1_700_000_000,
                lastVisitedAt = null,
                lastViewedCommentId = null,
            ),
        )
    }

    private fun readLaterItem(targetId: String, at: Long) = ReadLaterItem(
        id = ReadLaterItem.idOf(SOURCE_ID, "Topic", targetId),
        sourceId = SOURCE_ID,
        sourceType = "Topic",
        targetId = targetId,
        title = "稍后读 $targetId",
        createdAt = Instant.fromEpochMilliseconds(at),
    )

    private fun inboxEvent(id: String, occurredAt: Long) = InboxEvent(
        id = id,
        kind = InboxKind.REPLY,
        sourceId = SOURCE_ID,
        title = "消息 $id",
        summary = "summary",
        reference = null,
        occurredAt = Instant.fromEpochMilliseconds(occurredAt),
        priority = 0,
    )

    private fun List<ai.saniou.thread.domain.model.history.HistoryItem>.postIds(): List<String> =
        map { (it as HistoryPost).post.id }

    private companion object {
        const val SOURCE_ID = "nmb"
    }
}
