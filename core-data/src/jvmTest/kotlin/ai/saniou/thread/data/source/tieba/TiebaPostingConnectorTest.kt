package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.fixtureTiebaParameterProvider
import ai.saniou.thread.data.contract.formFields
import ai.saniou.thread.data.contract.multipartProto
import ai.saniou.thread.data.contract.tiebaKtorfitContract
import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.data.repository.NoopAccountRepository
import ai.saniou.thread.data.repository.TestDb
import ai.saniou.thread.data.repository.unimplementedProxy
import ai.saniou.thread.data.source.tieba.remote.OfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createOfficialProtobufTiebaApi
import ai.saniou.thread.data.source.tieba.remote.createOfficialTiebaApi
import ai.saniou.thread.db.Database
import ai.saniou.thread.db.table.forum.Channel as EntityChannel
import ai.saniou.thread.db.table.forum.Topic as EntityTopic
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import com.huanchengfly.tieba.post.api.models.protos.addPost.AddPostRequest
import com.huanchengfly.tieba.post.api.models.protos.addPost.AddPostResponse
import com.huanchengfly.tieba.post.api.models.protos.addPost.AddPostResponseData
import com.squareup.wire.Message
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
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

    @Test
    fun aNestedReplyTargetCrossesTheWireAsSubPostId() = runBlocking {
        val db = TestDb()
        try {
            seedReplyTarget(db)
            val response = AddPostResponse(
                data_ = AddPostResponseData(tid = "100", pid = "555"),
            )
            tiebaKtorfitContract(protoExchange("/c/c/post/add", response)).use { contract ->
                val connector = connector(
                    database = db.database,
                    parameterProvider = fixtureTiebaParameterProvider(),
                    protobufApi = contract.ktorfit.createOfficialProtobufTiebaApi(),
                )

                val result = connector.createReply(
                    topicId = "100",
                    draft = PostDraft(
                        content = "回给 4 楼的楼中楼",
                        quotePostId = "700",
                        subPostId = "777",
                    ),
                )

                // The reply lands under the target the server acknowledged.
                assertEquals("555", result.postId)
                assertEquals("100", result.topicId)

                val recorded = contract.harness.requests.single()
                assertEquals("POST", recorded.method)
                assertEquals("/c/c/post/add", recorded.path)
                // `sub_post_id` only exists on the protobuf endpoint, never on the JSON form.
                assertEquals("cmd=309731&format=protobuf", recorded.query)
                val proto = checkNotNull(recorded.multipartProto(AddPostRequest.ADAPTER).data_)
                assertEquals("777", proto.sub_post_id)
                assertEquals("700", proto.quote_id)
                assertEquals("700", proto.repostid)
                assertEquals("100", proto.tid)
                assertEquals("42", proto.fid)
                assertEquals("测试吧", proto.kw)
                assertEquals("回给 4 楼的楼中楼", proto.content)
                // The floor above the target stays the anchor, exactly as the reference sends it.
                assertEquals("0", proto.post_from)
                assertEquals("12.59.1.0", proto.common?._client_version)
                contract.harness.assertExhausted()
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun aQuotedFloorReplyStillUsesTheJsonFormThatHasNoSubPostField() = runBlocking {
        val db = TestDb()
        try {
            seedReplyTarget(db)
            tiebaKtorfitContract(
                FixtureExchange(
                    method = HttpMethod.Post,
                    path = "/c/c/post/add",
                    status = 200,
                    bodyResource = "tieba/add-post-reply-success.json",
                ),
            ).use { contract ->
                val connector = connector(
                    api = contract.ktorfit.createOfficialTiebaApi(),
                    database = db.database,
                    parameterProvider = fixtureTiebaParameterProvider(),
                    protobufApi = contract.ktorfit.createOfficialProtobufTiebaApi(),
                )

                val result = connector.createReply(
                    topicId = "100",
                    draft = PostDraft(content = "楼中楼回复", quotePostId = "101"),
                )

                assertEquals("102", result.postId)
                val recorded = contract.harness.requests.single()
                assertEquals("", recorded.query)
                val fields = recorded.formFields()
                assertEquals("101", fields["quote_id"])
                assertEquals("101", fields["repostid"])
                assertEquals("100", fields["tid"])
                assertTrue("sub_post_id" !in fields, fields.toString())
            }
        } finally {
            db.close()
        }
    }

    /** Seeds the cached topic and forum a reply reads its `tid`/`fid`/`kw` from. */
    private suspend fun seedReplyTarget(db: TestDb) {
        db.database.channelQueries.insertChannel(
            EntityChannel(
                id = "42",
                sourceId = TiebaMapper.SOURCE_ID,
                fGroup = "0",
                sort = 0,
                name = "测试吧",
                displayName = null,
                description = "",
                descriptionText = null,
                interval = null,
                safeMode = null,
                autoDelete = 0,
                topicCount = null,
                postCount = null,
                permissionLevel = null,
                forumFuseId = null,
                status = "active",
                parentId = null,
                color = null,
                textColor = null,
                icon = null,
                emoji = null,
                styleType = null,
                listViewStyle = null,
                logoUrl = null,
                bannerUrl = null,
                slug = null,
                canCreateTopic = 0,
            ),
        )
        db.database.topicQueries.upsertTopic(
            EntityTopic(
                id = "100",
                sourceId = TiebaMapper.SOURCE_ID,
                channelId = "42",
                commentCount = 0,
                authorId = "7",
                authorName = "author",
                title = "标题",
                content = null,
                summary = null,
                agreeCount = null,
                disagreeCount = null,
                isCollected = null,
                createdAt = 0,
                lastReplyAt = 0,
                lastVisitedAt = null,
                lastViewedCommentId = null,
            ),
        )
    }

    private fun protoExchange(path: String, message: Message<*, *>) = FixtureExchange(
        method = HttpMethod.Post,
        path = path,
        status = 200,
        bodyBytes = message.encode(),
        contentType = ContentType.Application.ProtoBuf,
    )

    private fun connector(
        api: OfficialTiebaApi = unimplementedProxy(),
        database: Database = emptyDatabase(),
        parameterProvider: TiebaParameterProvider =
            TiebaParameterProvider(NoopAccountRepository()),
        protobufApi: OfficialProtobufTiebaApi = unimplementedProxy(),
    ): TiebaPostingConnector = TiebaPostingConnector(
        sourceId = "tieba",
        api = api,
        webApi = unimplementedProxy(),
        database = database,
        parameterProvider = parameterProvider,
        imageUploader = TiebaImageUploader(
            client = TiebaPictureUploadClient { error("no image upload in this test") },
        ),
        protobufApi = protobufApi,
    )

    private fun emptyDatabase(): Database {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.synchronous().create(driver)
        return createDatabase(driver)
    }
}
