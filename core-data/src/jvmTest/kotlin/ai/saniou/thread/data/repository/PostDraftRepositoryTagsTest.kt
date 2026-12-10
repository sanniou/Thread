package ai.saniou.thread.data.repository

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.repository.saveValue
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Topic tags in the draft store: the version 3 document keeps the author's order, restores
 * CJK labels unchanged, and an older document without the field still decodes as tagless.
 */
class PostDraftRepositoryTagsTest {
    private val key = PostDraftKey("discourse", PostDraftTargetKind.CHANNEL, "5")

    @Test
    fun tagsRoundTripInOrderAndSurviveDiscardOnlyUntilDiscarded() = runBlocking {
        val repository = repository()

        repository.save(
            SavedPostDraft(
                key = key,
                draft = PostDraft(
                    content = "正文",
                    title = "标题",
                    tags = listOf("Kotlin", "中文标签", "android"),
                ),
                updatedAtEpochMillis = 21,
            ),
        )

        val restored = repository.get(key)!!
        assertEquals(SavedPostDraft.CURRENT_VERSION, restored.version)
        assertEquals(listOf("Kotlin", "中文标签", "android"), restored.draft.tags)

        repository.discard(key)
        assertNull(repository.get(key), "discarded drafts must not keep their tags")
    }

    @Test
    fun aVersionTwoDocumentWithoutTagsRestoresAnEmptyList() = runBlocking {
        val settings = openSettings()
        settings.saveValue(
            "post_draft_v1:discourse:channel:5",
            """
            {"version":2,"sourceId":"discourse","targetKind":"CHANNEL","targetId":"5",
            "content":"旧草稿","title":"旧标题","attachments":[],
            "updatedAtEpochMillis":9}
            """.trimIndent(),
        )
        val repository = PostDraftRepositoryImpl(settings)

        val restored = repository.get(key)!!

        assertEquals("旧草稿", restored.draft.content)
        assertEquals(emptyList(), restored.draft.tags)
    }

    private fun repository() = PostDraftRepositoryImpl(openSettings())

    private fun openSettings() = SettingsRepositoryImpl(
        createDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also {
                Database.Schema.synchronous().create(it)
            },
        ),
    )
}