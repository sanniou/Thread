package ai.saniou.thread.data.repository

import ai.saniou.thread.data.cache.CacheFreshnessStore
import ai.saniou.thread.data.cache.SqlDelightSourceCache
import ai.saniou.thread.data.cache.TopicPollStore
import ai.saniou.thread.domain.cache.DefaultCachePolicyProvider
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.PagedResult
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Poll
import ai.saniou.thread.domain.model.forum.PollOption
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.source.SourceDescriptor
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PagingKind
import ai.saniou.thread.domain.paging.PagingProfile
import ai.saniou.thread.domain.refresh.RefreshCoordinator
import ai.saniou.thread.domain.refresh.RefreshPolicy
import ai.saniou.thread.domain.refresh.RefreshTaskState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class TopicRepositoryImplTest {
    @Test
    fun coldTopicIsFetchedCachedAndServedWithoutRefetchWhileFresh() = runBlocking {
        TestDb().use { db ->
            val source = TestSource(
                id = "nmb",
                capabilitiesValue = SourceCapabilities(commentPageSize = 20),
                topicDetail = { Result.success(topic("t1", commentCount = 41)) },
            )
            val repository = repository(db, source)

            val detail = repository.getTopicDetail("nmb", "t1").first()
            assertEquals("Topic t1", detail.title)
            assertEquals("https://forum.test/t/t1", detail.sourceUrl)
            assertEquals(1, source.topicDetailCalls)
            assertEquals("t1", db.database.topicQueries.getTopic("nmb", "t1").executeAsOne().id)

            repository.getTopicDetail("nmb", "t1").first()
            assertEquals(1, source.topicDetailCalls, "fresh cache must skip the connector")

            repository.getTopicDetail("nmb", "t1", forceRefresh = true).first()
            assertEquals(2, source.topicDetailCalls)

            val metadata = repository.getTopicMetadata("nmb", "t1").first()
            assertEquals(3, metadata.totalPages)
            assertEquals(20, metadata.capabilities.commentPageSize)
            assertEquals("https://forum.test/t/t1", metadata.sourceUrl)
            assertTrue(metadata.tags.isEmpty())
        }
    }

    @Test
    fun aTopicWithoutRepliesStillReportsOnePage() = runBlocking {
        TestDb().use { db ->
            val source = TestSource(
                id = "nmb",
                capabilitiesValue = SourceCapabilities(commentPageSize = 20),
                topicDetail = { Result.success(topic("t0", commentCount = 0)) },
            )
            val repository = repository(db, source)

            // 0 条回复的串仍然有一页（PO 正文），旧公式会算出 0 页，UI 因此不显示任何页码。
            assertEquals(1, repository.getTopicMetadata("nmb", "t0").first().totalPages)
        }
    }

    @Test
    fun aTopicPollSurvivesTheCacheAndClearsWhenTheServerStopsSendingIt() = runBlocking {
        TestDb().use { db ->
            val poll = Poll(
                id = "nmb:thread:t1:poll",
                title = "投票",
                options = listOf(
                    PollOption(id = "1", text = "A", votes = 3, percent = 60f),
                    PollOption(id = "2", text = "B", votes = 2, percent = 40f),
                ),
                totalVotes = 5,
                isMultiSelect = false,
                isExpired = false,
                userVotedOptions = listOf("1"),
            )
            var result = Result.success(topic("t1").copy(poll = poll))
            val source = TestSource(id = "nmb", topicDetail = { result })
            val repository = repository(db, source)

            assertEquals(poll, repository.getTopicDetail("nmb", "t1").first().poll)
            // The DB row has no poll column: a cache hit still has to rebuild it from the store.
            assertEquals(poll, repository.getTopicDetail("nmb", "t1").first().poll)
            assertEquals(1, source.topicDetailCalls, "fresh cache must skip the connector")
            assertEquals(poll, repository.getTopicMetadata("nmb", "t1").first().poll)

            // A later read without a poll must not leave the previous card behind.
            result = Result.success(topic("t1"))
            assertNull(repository.getTopicDetail("nmb", "t1", forceRefresh = true).first().poll)
            assertNull(repository.getTopicMetadata("nmb", "t1").first().poll)
        }
    }

    @Test
    fun refreshFailureServesStaleCacheWhenPolicyAllowsIt() = runBlocking {
        TestDb().use { db ->
            var result = Result.success(topic("t1", title = "Cached title"))
            val source = TestSource(id = "nmb", topicDetail = { result })
            val repository = repository(db, source)

            assertEquals("Cached title", repository.getTopicDetail("nmb", "t1").first().title)

            result = Result.failure(IllegalStateException("HTTP 503"))
            val stale = repository.getTopicDetail("nmb", "t1", forceRefresh = true).first()
            assertEquals("Cached title", stale.title)
            assertEquals(2, source.topicDetailCalls)
        }
    }

    @Test
    fun refreshFailureWithoutCacheSurfacesTheConnectorError() = runBlocking {
        TestDb().use { db ->
            val source = TestSource(
                id = "nmb",
                topicDetail = { Result.failure(IllegalStateException("HTTP 503")) },
            )
            val repository = repository(db, source)

            val error = assertFailsWith<IllegalStateException> {
                repository.getTopicDetail("nmb", "t1").first()
            }
            assertEquals("HTTP 503", error.message)
        }
    }

    @Test
    fun unknownSourceOnlyReadsCacheAndNeverCallsAConnector() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db, source = null)

            val emitted = withTimeoutOrNull(200) {
                repository.getTopicDetail("ghost", "t1").first()
            }
            assertNull(emitted)
            assertNull(db.database.topicQueries.getTopic("ghost", "t1").executeAsOneOrNull())
        }
    }

    @Test
    fun localCommentsAndImagesAreMappedFromCache() = runBlocking {
        TestDb().use { db ->
            val source = TestSource(id = "nmb", topicDetail = { Result.success(topic("t1")) })
            val repository = repository(db, source)
            repository.getTopicDetail("nmb", "t1").first()

            db.database.commentQueries.upsertComment(
                ai.saniou.thread.db.table.forum.Comment(
                    id = "c1",
                    sourceId = "nmb",
                    topicId = "t1",
                    page = 1,
                    userHash = "author",
                    admin = 0,
                    title = null,
                    createdAt = 5,
                    content = "reply body",
                    authorName = "Author",
                    floor = 1,
                    replyToId = null,
                    agreeCount = null,
                    disagreeCount = null,
                    subCommentCount = 0,
                    authorLevel = null,
                    isPo = true,
                )
            )

            val comments = repository.getTopicComments("nmb", "t1", isPoOnly = false).first()
            assertEquals(listOf("c1"), comments.map { it.id })
            assertEquals("reply body", comments.single().content)
            assertTrue(repository.getTopicComments("nmb", "t1", isPoOnly = true).first().isNotEmpty())
            assertTrue(repository.getTopicImages("nmb", "t1").first().isEmpty())
        }
    }

    @Test
    fun tokenCommentPagesAreCachedUnderThePageIndexTheAdapterReported() = runBlocking {
        TestDb().use { db ->
            val source = TestSource(
                id = "nmb",
                capabilitiesValue = SourceCapabilities(commentPageSize = 19),
                pagingProfileValue = { surface ->
                    if (surface == "comments") {
                        PagingProfile(kind = PagingKind.NUMBERED, pageSize = 19, pageBase = 1)
                    } else {
                        null
                    }
                },
                tokenCommentsPage = { request ->
                    Result.success(
                        Page(
                            items = listOf(comment("c31"), comment("c32")),
                            pageIndex = 2,
                        ),
                    )
                },
            )
            val repository = repository(db, source)

            val page = repository.getTopicCommentsPage(
                sourceId = "nmb",
                topicId = "t1",
                isPoOnly = false,
                isReverse = false,
                request = PageRequest(limit = 19, queryFingerprint = "all"),
            ).getOrThrow()

            // The adapter's page index is authoritative for the cache slot; the repository must
            // not recompute it from the anchor (it cannot know the page base).
            assertEquals(2, page.pageIndex)
            assertEquals(listOf("c31", "c32"), page.items.map { it.id })
            val cached = db.database.commentQueries
                .getAllCommentsByTopicId("nmb", "t1")
                .executeAsList()
            assertEquals(listOf("c31", "c32"), cached.map { it.id })
            // startOrder = (pageIndex - 1) * pageSize, so page 2 starts after the 19 rows of page 1.
            val listings = db.database.commentQueries
                .hasCommentListingForPage("nmb", "t1", "all", 2)
                .executeAsOne()
            assertTrue(listings)
        }
    }

    @Test
    fun aTokenCommentPageUsesTheFilterViewModeSoPoAndReversedPagesDoNotOverwriteEachOther() =
        runBlocking {
            TestDb().use { db ->
                val source = TestSource(
                    id = "nmb",
                    tokenCommentsPage = { Result.success(Page(items = listOf(comment("po1")), pageIndex = 1)) },
                )
                val repository = repository(db, source)

                repository.getTopicCommentsPage(
                    sourceId = "nmb",
                    topicId = "t1",
                    isPoOnly = true,
                    isReverse = true,
                    request = PageRequest(limit = 20, queryFingerprint = "po=1&rev=1"),
                ).getOrThrow()

                assertTrue(
                    db.database.commentQueries
                        .hasCommentListingForPage("nmb", "t1", "po_desc", 1)
                        .executeAsOne(),
                )
                assertFalse(
                    db.database.commentQueries
                        .hasCommentListingForPage("nmb", "t1", "all", 1)
                        .executeAsOne(),
                )
            }
        }

    @Test
    fun unsupportedSourceOperationsReturnFailuresInsteadOfThrowing() = runBlocking {
        TestDb().use { db ->
            val repository = repository(db, source = null)

            assertTrue(repository.getSubComments("ghost", "t1", "c1", 1).isFailure)
            assertTrue(
                repository.fetchTopicImagePage("ghost", "t1", "4", "Channel").isFailure,
            )

            val sourceWithoutSubComments = TestSource(id = "nmb")
            val supportedRepository = repository(db, sourceWithoutSubComments)
            assertTrue(
                supportedRepository.getSubComments("nmb", "t1", "c1", 1).exceptionOrNull()
                    is UnsupportedOperationException,
            )
        }
    }

    private fun comment(id: String) = Comment(
        id = id,
        topicId = "t1",
        author = Author("author", "Author"),
        createdAt = Instant.fromEpochMilliseconds(1),
        title = null,
        content = "reply $id",
        isAdmin = false,
        floor = 2,
        sourceId = "nmb",
    )

    private fun repository(db: TestDb, source: TestSource?): TopicRepositoryImpl {
        val database = db.database
        return TopicRepositoryImpl(
            db = database,
            sourceCatalog = TestSourceCatalog(
                descriptors = listOf(SourceDescriptor("nmb", SourceType.NMB, "NMB")),
                sources = listOfNotNull(source),
            ),
            cache = SqlDelightSourceCache(database),
            refreshCoordinator = ImmediateRefreshCoordinator(),
            cachePolicyProvider = DefaultCachePolicyProvider(),
            freshnessStore = CacheFreshnessStore(database),
            pollStore = TopicPollStore(database),
        )
    }

    private fun topic(
        id: String,
        title: String = "Topic $id",
        commentCount: Long = 0,
    ) = Topic(
        id = id,
        channelId = "4",
        channelName = "Channel",
        title = title,
        content = "content",
        summary = "summary",
        author = Author("author", "Author"),
        createdAt = Instant.fromEpochMilliseconds(1),
        commentCount = commentCount,
        sourceId = "nmb",
        sourceName = "nmb",
        sourceUrl = "https://forum.test/t/$id",
        tags = emptyList(),
    )
}
