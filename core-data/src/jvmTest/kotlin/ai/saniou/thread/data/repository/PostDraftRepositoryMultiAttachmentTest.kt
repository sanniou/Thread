package ai.saniou.thread.data.repository

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.PostDraftTargetKind
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.repository.saveValue
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Multi-attachment draft storage: the versioned document keeps an ordered list, still
 * decodes a version 1 single-attachment draft, and enforces per-file and total caps.
 */
class PostDraftRepositoryMultiAttachmentTest {
    private val key = PostDraftKey("discourse", PostDraftTargetKind.CHANNEL, "5")

    @Test
    fun anOrderedAttachmentListRoundTripsAndMirrorsTheFirstFile() = runBlocking {
        val repository = repository()
        val first = PostAttachment("a.png", byteArrayOf(1, 2), "image/png")
        val second = PostAttachment("b.pdf", byteArrayOf(3, 4, 5), "application/pdf")

        repository.save(
            SavedPostDraft(
                key = key,
                draft = PostDraft(
                    content = "两个附件",
                    title = "标题",
                    attachments = listOf(first, second),
                ),
                updatedAtEpochMillis = 11,
            ),
        )

        val restored = repository.get(key)!!
        assertEquals(SavedPostDraft.CURRENT_VERSION, restored.version)
        assertEquals(listOf("a.png", "b.pdf"), restored.draft.resolvedAttachments.map { it.fileName })
        assertContentEquals(second.bytes, restored.draft.resolvedAttachments[1].bytes)
        // The legacy single field keeps pointing at the first file, never a second copy.
        assertEquals("a.png", restored.draft.attachment?.fileName)
        assertEquals(2, restored.draft.resolvedAttachments.size)
    }

    @Test
    fun aVersionOneSingleAttachmentDocumentStillDecodes() = runBlocking {
        val settings = openSettings()
        settings.saveValue(
            "post_draft_v1:nmb:topic:topic-alpha",
            """
            {"version":1,"sourceId":"nmb","targetKind":"TOPIC","targetId":"topic-alpha",
            "content":"旧草稿","title":"旧标题","water":true,
            "attachment":{"fileName":"old.png","bytes":[1,3,5],"contentType":"image/png"},
            "updatedAtEpochMillis":7}
            """.trimIndent(),
        )
        val repository = PostDraftRepositoryImpl(settings)
        val oldKey = PostDraftKey("nmb", PostDraftTargetKind.TOPIC, "topic-alpha")

        val restored = repository.get(oldKey)!!

        assertEquals("旧草稿", restored.draft.content)
        assertEquals("旧标题", restored.draft.title)
        assertEquals(true, restored.draft.water)
        assertEquals(listOf("old.png"), restored.draft.resolvedAttachments.map { it.fileName })
        assertContentEquals(byteArrayOf(1, 3, 5), restored.draft.resolvedAttachments.single().bytes)
    }

    @Test
    fun aDuplicateFileInBothFieldsIsStoredAndReadOnce() = runBlocking {
        val repository = repository()
        val file = PostAttachment("same.png", byteArrayOf(9, 9), "image/png")

        repository.save(
            SavedPostDraft(
                key = key,
                draft = PostDraft(
                    content = "同一张图",
                    attachment = file,
                    attachments = listOf(file),
                ),
                updatedAtEpochMillis = 1,
            ),
        )

        assertEquals(1, repository.get(key)!!.draft.resolvedAttachments.size)
    }

    @Test
    fun moreThanTenFilesIsRejected() = runBlocking {
        val repository = repository()
        val files = (1..11).map { PostAttachment("$it.png", byteArrayOf(it.toByte()), "image/png") }

        val error = assertFailsWith<IllegalArgumentException> {
            repository.save(draft(files))
        }

        assertTrue(error.message.orEmpty().contains("最多保存 10 个附件"), error.message.orEmpty())
    }

    @Test
    fun anOversizedFileIsRejectedByName() = runBlocking {
        val repository = repository()
        val big = PostAttachment("huge.bin", ByteArray(10 * 1024 * 1024 + 1))

        val error = assertFailsWith<IllegalArgumentException> {
            repository.save(draft(listOf(big)))
        }

        assertTrue(error.message.orEmpty().contains("huge.bin"), error.message.orEmpty())
    }

    @Test
    fun aTotalOverThirtyMebibytesIsRejected() = runBlocking {
        val repository = repository()
        val files = (1..4).map {
            PostAttachment("part$it.bin", ByteArray(8 * 1024 * 1024))
        }

        val error = assertFailsWith<IllegalArgumentException> {
            repository.save(draft(files))
        }

        assertTrue(error.message.orEmpty().contains("总大小"), error.message.orEmpty())
    }

    private fun draft(files: List<PostAttachment>) = SavedPostDraft(
        key = key,
        draft = PostDraft(content = "正文", attachments = files),
        updatedAtEpochMillis = 2,
    )

    private fun repository() = PostDraftRepositoryImpl(openSettings())

    private fun openSettings(): SettingsRepositoryImpl {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        return SettingsRepositoryImpl(createDatabase(driver))
    }
}
