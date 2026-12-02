package ai.saniou.thread.data.repository

import ai.saniou.thread.db.table.Tag as TagEntity
import ai.saniou.thread.domain.model.Tag
import ai.saniou.thread.domain.model.TagType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TagRepositoryImplTest {
    @Test
    fun getAllTagsMapsPersistedRowsInStorageOrder() = runBlocking {
        TestDb().use { testDb ->
            val repository = TagRepositoryImpl(testDb.database)
            assertTrue(repository.getAllTags().first().isEmpty())

            testDb.database.tagQueries.insert(
                TagEntity("z", "Zeta", "#fff", null, null, TagType.SYSTEM),
            )
            testDb.database.tagQueries.insert(
                TagEntity("a", "Alpha", "#000", "icon", "https://tag.test", TagType.USER),
            )
            testDb.database.tagQueries.insert(
                TagEntity("a", "Duplicate", null, null, null, TagType.META),
            )

            val tags = repository.getAllTags().first()

            assertEquals(listOf("z", "a"), tags.map(Tag::id))
            assertEquals("Alpha", tags.single { it.id == "a" }.name)
            assertEquals(TagType.USER, tags.single { it.id == "a" }.type)
            assertEquals("https://tag.test", tags.single { it.id == "a" }.url)
        }
    }
}
