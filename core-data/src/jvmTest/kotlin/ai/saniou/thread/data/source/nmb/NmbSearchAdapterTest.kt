package ai.saniou.thread.data.source.nmb

import ai.saniou.thread.data.contract.ktorfitContract
import ai.saniou.thread.data.manager.CdnManager
import ai.saniou.thread.data.paging.StalePageToken
import ai.saniou.thread.data.repository.SettingsRepositoryImpl
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.source.nmb.remote.createNmbXdApi
import ai.saniou.thread.domain.model.search.SearchSpec
import ai.saniou.thread.domain.model.search.SearchTypeFilter
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * NMB 搜索是**本机缓存检索**，不是远端搜索（参考客户端没有 A 岛搜索接口）。
 *
 * 这个测试固定三件事：
 * 1. 缓存里有命中时一定返回非零行（§1.8 `search.remote` 零行缺陷的另一半）；
 * 2. 翻页按本地命中总数判断，不靠“满页”猜测；
 * 3. 令牌按 kind（主题/回复）与查询分开，串用会过期。
 */
class NmbSearchAdapterTest {

    @Test
    fun cachedTopicsAreFoundInsteadOfZeroRows() = runBlocking {
        TestDb().use { db ->
            seedTopic(db, id = "1", title = "Compose 布局", content = "三栏工作台")
            seedTopic(db, id = "2", title = "Kotlin 协程", content = "取消与收尾")
            val source = source(db)

            val page = source.getSearchPage(
                query = "Compose",
                typeFilter = SearchTypeFilter.TOPIC,
                request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
            ).getOrThrow()

            assertEquals(listOf("1"), page.items.map { it.id })
            assertTrue(page.items.isNotEmpty())
            assertNull(page.next, "one cached hit fits in one page")
            assertEquals(1L, page.totalItems)
        }
    }

    @Test
    fun localPagingUsesTheRealCountNotAFullPageGuess() = runBlocking {
        TestDb().use { db ->
            // 21 hits, 20 per page: page one is full AND has one more behind it.
            (1..21).forEach { id ->
                seedTopic(db, id = "$id", title = "命中 $id", content = "正文 $id")
            }
            val source = source(db)

            val first = source.getSearchPage(
                query = "命中",
                typeFilter = SearchTypeFilter.TOPIC,
                request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
            ).getOrThrow()

            assertEquals(PAGE_SIZE, first.items.size)
            assertEquals(21L, first.totalItems)
            val next = assertNotNull(first.next)

            val second = source.getSearchPage(
                query = "命中",
                typeFilter = SearchTypeFilter.TOPIC,
                request = PageRequest(
                    anchor = PageAnchor.After(next),
                    limit = PAGE_SIZE,
                    queryFingerprint = "all",
                ),
            ).getOrThrow()

            assertEquals(1, second.items.size)
            assertNull(second.next, "21 local hits must end after page two")
            assertFalse(second.hasMore)
        }
    }

    @Test
    fun aFullLastPageStillReportsNoContinuation() = runBlocking {
        TestDb().use { db ->
            // Exactly 20 hits: the page is full but there is nothing after it. A "full page
            // means more" heuristic would fabricate a page two here.
            (1..PAGE_SIZE).forEach { id ->
                seedTopic(db, id = "$id", title = "满页 $id", content = "正文")
            }
            val source = source(db)

            val page = source.getSearchPage(
                query = "满页",
                typeFilter = SearchTypeFilter.TOPIC,
                request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
            ).getOrThrow()

            assertEquals(PAGE_SIZE, page.items.size)
            assertNull(page.next)
            assertFalse(page.hasMore)
        }
    }

    @Test
    fun cachedCommentsAreSearchableThroughThePostFilter() = runBlocking {
        TestDb().use { db ->
            seedTopic(db, id = "1", title = "主题", content = "正文")
            seedComment(db, id = "c1", topicId = "1", content = "缓存里的回复命中")
            val source = source(db)

            val page = source.searchPage(
                query = "回复命中",
                spec = SearchSpec(typeFilter = SearchTypeFilter.POST),
                request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
            ).getOrThrow()

            assertEquals(listOf("c1"), page.posts.map { it.id })
            assertTrue(page.topics.items.isEmpty())
        }
    }

    @Test
    fun topicAndCommentCursorsAreNotInterchangeable() = runBlocking {
        TestDb().use { db ->
            (1..21).forEach { id ->
                seedTopic(db, id = "$id", title = "命中 $id", content = "正文")
            }
            val source = source(db)

            val topicPage = source.getSearchPage(
                query = "命中",
                typeFilter = SearchTypeFilter.TOPIC,
                request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
            ).getOrThrow()
            val token = assertNotNull(topicPage.next)

            val error = assertFailsWith<StalePageToken> {
                source.searchPage(
                    query = "命中",
                    spec = SearchSpec(typeFilter = SearchTypeFilter.POST),
                    request = PageRequest(
                        anchor = PageAnchor.After(token),
                        limit = PAGE_SIZE,
                        queryFingerprint = "all",
                    ),
                ).getOrThrow()
            }
            assertTrue(error.message.orEmpty().isNotBlank())
        }
    }

    @Test
    fun userAndTagFiltersAreRejectedHonestly() = runBlocking {
        TestDb().use { db ->
            val source = source(db)

            listOf(SearchTypeFilter.USER, SearchTypeFilter.CATEGORY, SearchTypeFilter.TAG)
                .forEach { filter ->
                    val error = assertFailsWith<UnsupportedOperationException> {
                        source.searchPage(
                            query = "k",
                            spec = SearchSpec(typeFilter = filter),
                            request = PageRequest(limit = PAGE_SIZE, queryFingerprint = "all"),
                        ).getOrThrow()
                    }
                    assertTrue(error.message.orEmpty().contains("本地缓存"))
                }
        }
    }

    @Test
    fun localSearchIsDeclaredAndRemoteIsNot() {
        TestDb().use { db ->
            val capabilities = source(db).capabilities

            assertTrue(capabilities.search.local)
            assertFalse(capabilities.search.remote)
            assertTrue(capabilities.supportsSearch)
        }
    }

    // ---- fixtures ----

    private fun source(db: TestDb): NmbSource {
        val api = ktorfitContract().ktorfit.createNmbXdApi()
        return NmbSource(
            nmbXdApi = api,
            db = db.database,
            settingsRepository = SettingsRepositoryImpl(db.database),
            cdnManager = CdnManager(api),
        )
    }

    private suspend fun seedTopic(db: TestDb, id: String, title: String, content: String) {
        db.database.topicQueries.upsertTopic(
            ai.saniou.thread.db.table.forum.Topic(
                id = id,
                sourceId = SOURCE_ID,
                channelId = "4",
                commentCount = 0,
                authorId = "u",
                authorName = "作者",
                title = title,
                content = content,
                summary = content,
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

    private suspend fun seedComment(db: TestDb, id: String, topicId: String, content: String) {
        db.database.commentQueries.upsertComment(
            ai.saniou.thread.db.table.forum.Comment(
                id = id,
                sourceId = SOURCE_ID,
                topicId = topicId,
                page = 1,
                userHash = "u",
                admin = 0,
                title = null,
                createdAt = 1_700_000_000,
                content = content,
                authorName = "回复者",
                floor = 2,
                replyToId = null,
                agreeCount = 0,
                disagreeCount = 0,
                subCommentCount = 0,
                authorLevel = null,
                isPo = false,
            ),
        )
    }

    private companion object {
        const val PAGE_SIZE = 20
        const val SOURCE_ID = "nmbxd"
    }
}
