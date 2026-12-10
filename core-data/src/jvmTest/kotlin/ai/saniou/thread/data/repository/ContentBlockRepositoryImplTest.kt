package ai.saniou.thread.data.repository

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.domain.model.block.ContentBlockScope
import ai.saniou.thread.domain.model.block.ContentBlockType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ContentBlockRepositoryImplTest {
    @Test
    fun keywordRuleTrimsFiltersAndDeduplicatesBeforePersisting() = runBlocking {
        TestDb().use { db ->
            val repository = ContentBlockRepositoryImpl(db.database)

            val block = repository.addKeywordRule(listOf(" 广告 ", "", "广告", "spam"))

            assertEquals(ContentBlockType.KEYWORD, block.type)
            assertEquals(listOf("广告", "spam"), block.keywords)
            val blocks = repository.getBlocks()
            assertEquals(listOf(block), blocks)
        }
    }

    @Test
    fun keywordRuleRejectsBlankInputWithoutWritingARow() = runBlocking {
        TestDb().use { db ->
            val repository = ContentBlockRepositoryImpl(db.database)

            assertFailsWith<IllegalArgumentException> {
                repository.addKeywordRule(listOf(" ", ""))
            }
            assertTrue(repository.getBlocks().isEmpty())
        }
    }

    @Test
    fun userRuleRequiresIdOrNameAndTrimsOptionalFields() = runBlocking {
        TestDb().use { db ->
            val repository = ContentBlockRepositoryImpl(db.database)

            assertFailsWith<IllegalArgumentException> {
                repository.addUserRule(userId = "  ", userName = null)
            }

            val byId = repository.addUserRule(userId = " u-1 ", userName = null)
            assertEquals(ContentBlockType.USER, byId.type)
            assertEquals("u-1", byId.userId)
            assertEquals(null, byId.userName)
            assertEquals(emptyList(), byId.keywords)

            val byName = repository.addUserRule(userId = null, userName = " 某人 ")
            assertEquals("某人", byName.userName)
            assertEquals(null, byName.userId)
        }
    }

    @Test
    fun removeAndClearOnlyAffectRequestedRows() = runBlocking {
        TestDb().use { db ->
            val repository = ContentBlockRepositoryImpl(db.database)
            val first = repository.addKeywordRule(listOf("one"))
            val second = repository.addUserRule(userId = "two", userName = null)

            repository.removeBlock(first.id)

            assertEquals(listOf(second.id), repository.observeBlocks().first().map { it.id })
            assertEquals(listOf(second.id), repository.getBlocks().map { it.id })

            repository.clearBlocks()
            assertTrue(repository.getBlocks().isEmpty())
            assertTrue(repository.observeBlocks().first().isEmpty())
        }
    }

    @Test
    fun postRuleStoresTheExactFloorScope() = runBlocking {
        TestDb().use { db ->
            val repository = ContentBlockRepositoryImpl(db.database)

            val block = repository.addPostRule(
                postId = " 9001 ",
                scope = ContentBlockScope.post("tieba", "9001"),
            )

            assertEquals(ContentBlockType.POST, block.type)
            assertEquals(ContentBlockScope.post("tieba", "9001"), block.scope)
            assertEquals(block, repository.getBlocks().single())
        }
    }

    @Test
    fun postRuleRefusesANonPostScope() = runBlocking {
        TestDb().use { db ->
            val repository = ContentBlockRepositoryImpl(db.database)
            assertFailsWith<IllegalArgumentException> {
                repository.addPostRule("9001", ContentBlockScope.topic("tieba", "42"))
            }
            assertTrue(repository.getBlocks().isEmpty())
        }
    }

    @Test
    fun malformedPersistedRowsFallBackToKeywordTypeAndEmptyKeywords() = runBlocking {
        TestDb().use { db ->
            val repository = ContentBlockRepositoryImpl(db.database)
            db.database.contentBlockQueries.insertBlock(
                type = "UNKNOWN",
                keywords = "not-json",
                userId = null,
                userName = null,
                createdAt = 1,
                // Scope columns are part of the in-progress schema change this fixture
                // predates; a global rule is what the test's intent (malformed row) needs.
                scopeKind = "GLOBAL",
                scopeSourceId = null,
                scopeTargetId = null,
            )

            val block = repository.getBlocks().single()

            assertEquals(ContentBlockType.KEYWORD, block.type)
            assertEquals(emptyList(), block.keywords)
        }
    }
}
