package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.feature.preview.PreviewDiscourseCapabilities
import ai.saniou.thread.feature.preview.PreviewTiebaCapabilities
import ai.saniou.thread.feature.thread.PostKind
import ai.saniou.thread.feature.thread.ThreadRequest
import ai.saniou.thread.feature.thread.ThreadVariant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * G5a: NMB row identity is the post reference (`No.<id>`), the author is the hash, the
 * payload's 无名氏/无标题 sentinels are not content, and the OP has no ordinal floor.
 *
 * Tieba and Discourse keep their floor/`#N` identity and display names unchanged.
 */
class NmbRowIdentityMappingTest {

    private val nmbCapabilities = SourceCapabilities(
        supportsReplies = true,
        supportsPagination = true,
        hasPageJump = true,
        authorIdentityIsId = true,
        supportsAuthorAvatars = false,
        quotesByReference = true,
        usesPlaceholderSentinels = true,
    )

    private fun nmbTopic(title: String = "无标题") = Topic(
        id = "1001",
        channelId = "4",
        channelName = "综合版1",
        title = title,
        content = "主楼正文",
        summary = null,
        author = Author(id = "po-hash", name = "无名氏", sourceName = "nmb"),
        createdAt = Instant.fromEpochMilliseconds(0),
        commentCount = 3,
        sourceId = "nmb",
        sourceName = "A岛",
        sourceUrl = "https://nmb.ai/thread/1001",
    )

    private fun nmbReply(id: String, title: String? = "无标题", floor: Long = 0) = Comment(
        id = id,
        topicId = "1001",
        author = Author(id = "hash-$id", name = "无名氏", sourceName = "nmb"),
        createdAt = Instant.fromEpochMilliseconds(0),
        title = title,
        content = "回复 $id",
        isAdmin = false,
        floor = floor,
        sourceId = "nmb",
        postLabel = "No.$id",
    )

    private fun headerOf(topic: Topic, capabilities: SourceCapabilities) = buildThreadHeader(
        request = ThreadRequest(topicId = topic.id, sourceId = topic.sourceId),
        metadata = null,
        topic = topic,
        comments = emptyList(),
        now = 0,
        variant = ThreadVariant.Discussion,
        capabilities = capabilities,
    )

    @Test
    fun nmbOpCarriesItsPostReferenceInsteadOfInventingFloorOne() {
        val topic = nmbTopic()
        val op = topic.toOriginalPost(
            metadata = null,
            capabilities = nmbCapabilities,
            now = 0,
            currentUserId = null,
        )

        assertEquals(PostKind.Original, op.kind)
        assertEquals(0L, op.floor, "NMB has no ordinal floor, so the OP must not carry #1")
        assertEquals("No.1001", op.postLabel)
        assertEquals("po-hash", op.authorName, "the hash is the real author identity")
        assertEquals("", op.authorAvatarUrl, "NMB sends no portrait URL")

        val state = identityOf(op)
        assertEquals("No.1001", state)
    }

    @Test
    fun nmbReplyUsesTheHashAndKeepsItsOwnReference() {
        val reply = nmbReply("12345").toReplyPost(
            topic = nmbTopic(),
            capabilities = nmbCapabilities,
            now = 0,
            byId = emptyMap(),
            currentUserId = null,
        )

        assertEquals("hash-12345", reply.authorName)
        assertEquals(0L, reply.floor)
        assertEquals("No.12345", reply.postLabel)
    }

    @Test
    fun nmbQuoteAddressesAReferenceNotAPlaceholderName() {
        val target = nmbReply("12345")
        val quoting = nmbReply("12346").copy(replyToId = target.id).toReplyPost(
            topic = nmbTopic(),
            capabilities = nmbCapabilities,
            now = 0,
            byId = mapOf(target.id to target),
            currentUserId = null,
        )

        val quote = assertNotNull(quoting.quote)
        assertEquals("hash-12345", quote.authorName)
        assertEquals("No.12345", quote.refLabel)
        assertNull(quote.floor, "the post id is not an ordinal floor")
    }

    @Test
    fun nmbHeaderUsesTheHashAndHidesTheBlankTitleSentinel() {
        val header = headerOf(nmbTopic(title = "无标题"), nmbCapabilities)

        assertEquals("", header.title, "无标题 is the payload's 'title was left blank' sentinel")
        assertEquals("po-hash", header.authorName)
        assertEquals("", header.authorAvatarUrl)
    }

    @Test
    fun nmbARealTitleRenders() {
        assertEquals("今天的串", headerOf(nmbTopic(title = "今天的串"), nmbCapabilities).title)
    }

    @Test
    fun tiebaKeepsItsFloorIdentityAndDisplayName() {
        val topic = Topic(
            id = "2002",
            channelId = "dev",
            channelName = "开发",
            title = "贴吧标题",
            content = "正文",
            summary = null,
            author = Author(id = "uid-1", name = "吧友甲", sourceName = "tieba"),
            createdAt = Instant.fromEpochMilliseconds(0),
            commentCount = 1,
            sourceId = "tieba",
            sourceName = "贴吧",
            sourceUrl = "https://tieba.baidu.com/p/2002",
        )
        val op = topic.toOriginalPost(
            metadata = null,
            capabilities = PreviewTiebaCapabilities,
            now = 0,
            currentUserId = null,
        )

        assertEquals(1L, op.floor)
        assertNull(op.postLabel)
        assertEquals("吧友甲", op.authorName)
        assertEquals("贴吧标题", headerOf(topic, PreviewTiebaCapabilities).title)

        val reply = Comment(
            id = "r2",
            topicId = "2002",
            author = Author(id = "uid-2", name = "吧友乙", sourceName = "tieba"),
            createdAt = Instant.fromEpochMilliseconds(0),
            title = null,
            content = "回复",
            isAdmin = false,
            floor = 2,
        ).toReplyPost(
            topic = topic,
            capabilities = PreviewTiebaCapabilities,
            now = 0,
            byId = emptyMap(),
            currentUserId = null,
        )
        assertEquals("吧友乙", reply.authorName)
    }

    @Test
    fun discourseKeepsPostNumbersAndDisplayNames() {
        val topic = Topic(
            id = "3003",
            channelId = "dev",
            channelName = "开发调优",
            title = "Discourse 标题",
            content = "正文",
            summary = null,
            author = Author(id = "u1", name = "jichang.yu", sourceName = "discourse"),
            createdAt = Instant.fromEpochMilliseconds(0),
            commentCount = 1,
            sourceId = "discourse",
            sourceName = "Linux.do",
            sourceUrl = "https://linux.do/t/3003",
        )
        val op = topic.toOriginalPost(
            metadata = null,
            capabilities = PreviewDiscourseCapabilities,
            now = 0,
            currentUserId = null,
        )

        assertEquals(1L, op.floor)
        assertNull(op.postLabel)
        assertEquals("jichang.yu", op.authorName)
        assertEquals("Discourse 标题", headerOf(topic, PreviewDiscourseCapabilities).title)
    }


    @Test
    fun nmbFeedRowCarriesTheHashAndNoPortraitOrSentinelTitle() {
        val item = nmbTopic().toFeedItem(nowMs = 0, capabilities = nmbCapabilities)

        assertEquals("", item.title, "无标题 is absent in the model; the row owns the fallback")
        assertEquals("po-hash", item.authorName)
        assertEquals("", item.authorAvatarUrl)
        assertFalse(item.showAuthorAvatar, "NMB sends no portrait, so no initials disc")
    }

    @Test
    fun nmbChannelRowSharesTheFeedProjectionAndLeaksNoSentinel() {
        val row = nmbTopic(title = " 无标题 ").toChannelTopic(nowMs = 0, capabilities = nmbCapabilities)

        assertEquals("1001", row.topicId)
        assertEquals("", row.feed.title)
        assertTrue(row.feed.usesPlaceholderSentinels)
        assertEquals("po-hash", row.feed.authorName)
        assertFalse(row.feed.showAuthorAvatar)
        assertEquals("", row.feed.authorAvatarUrl)
    }

    @Test
    fun tiebaFeedRowKeepsItsTitleNameAndPortrait() {
        val item = Topic(
            id = "2002",
            channelId = "dev",
            channelName = "开发",
            title = "贴吧标题",
            content = "正文",
            summary = null,
            author = Author(id = "uid-1", name = "吧友甲", sourceName = "tieba"),
            createdAt = Instant.fromEpochMilliseconds(0),
            commentCount = 1,
            sourceId = "tieba",
            sourceName = "贴吧",
            sourceUrl = "https://tieba.baidu.com/p/2002",
        ).toFeedItem(nowMs = 0, capabilities = PreviewTiebaCapabilities)

        assertEquals("贴吧标题", item.title)
        assertEquals("吧友甲", item.authorName)
        assertTrue(item.showAuthorAvatar)
    }

    /** The identity a reader actually sees for the OP, via the same state helper the page uses. */
    private fun identityOf(post: ai.saniou.thread.feature.thread.ThreadPost): String? =
        ai.saniou.thread.feature.thread.ThreadState(
            dialect = ai.saniou.thread.feature.dialect.threadDialect(nmbCapabilities),
            posts = listOf(post),
        ).identityLabel(post)
}
