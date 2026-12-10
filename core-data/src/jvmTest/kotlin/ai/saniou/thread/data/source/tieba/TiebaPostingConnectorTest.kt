package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.data.repository.NoopAccountRepository
import ai.saniou.thread.data.repository.unimplementedProxy
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TiebaPostingConnectorTest {
    @Test
    fun aSecondImageIsRejectedBeforeTheForumLookup() = runBlocking {
        val connector = connector()

        val error = assertFailsWith<IllegalArgumentException> {
            connector.createThread(
                channelId = "42",
                draft = PostDraft(
                    content = "正文",
                    attachments = listOf(
                        PostAttachment("a.png", byteArrayOf(1), "image/png"),
                        PostAttachment("b.png", byteArrayOf(2), "image/png"),
                    ),
                ),
            )
        }

        assertTrue(error.message.orEmpty().contains("只能附带 1 个附件"), error.message.orEmpty())
    }

    @Test
    fun tagsAreRejectedBecauseTheComposerHidesTheRow() = runBlocking {
        val connector = connector()

        val error = assertFailsWith<IllegalArgumentException> {
            connector.createThread(
                channelId = "42",
                draft = PostDraft(content = "正文", tags = listOf("Kotlin")),
            )
        }

        assertTrue(error.message.orEmpty().contains("不支持话题标签"), error.message.orEmpty())
    }

    @Test
    fun aReplyWithTwoImagesIsRejectedToo() = runBlocking {
        val connector = connector()

        val error = assertFailsWith<IllegalArgumentException> {
            connector.createReply(
                topicId = "100",
                draft = PostDraft(
                    content = "回复",
                    attachments = listOf(
                        PostAttachment("a.png", byteArrayOf(1), "image/png"),
                        PostAttachment("b.png", byteArrayOf(2), "image/png"),
                    ),
                ),
            )
        }

        assertTrue(error.message.orEmpty().contains("只能附带 1 个附件"), error.message.orEmpty())
    }

    @Test
    fun oneAttachmentPassesTheLimitCheckAndFailsOnlyOnTheMissingLocalForum() = runBlocking {
        val connector = connector()

        // The single-attachment policy passes (legacy field and list both carry one file);
        // the next real step needs a cached forum, which this empty database does not have.
        val error = assertFailsWith<IllegalStateException> {
            connector.createThread(
                channelId = "42",
                draft = PostDraft(
                    content = "正文",
                    attachment = PostAttachment("a.png", byteArrayOf(1), "image/png"),
                    attachments = listOf(PostAttachment("a.png", byteArrayOf(1), "image/png")),
                ),
            )
        }

        assertTrue(error.message.orEmpty().contains("本地未找到贴吧版块"), error.message.orEmpty())
    }

    private fun connector(): TiebaPostingConnector {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        val database = createDatabase(driver)
        return TiebaPostingConnector(
            sourceId = "tieba",
            api = unimplementedProxy(),
            webApi = unimplementedProxy(),
            database = database,
            parameterProvider = TiebaParameterProvider(NoopAccountRepository()),
            imageUploader = TiebaImageUploader(
                client = TiebaPictureUploadClient { error("no image upload in this test") },
            ),
        )
    }
}
