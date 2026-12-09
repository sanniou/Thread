package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class DomainTopicMappingTest {

    @Test
    fun anUnknownReplyCountIsNotPrintedAsZero() {
        // User-activity and search-post payloads carry no reply count. Mapping that absence to
        // the row's `0` used to render 「0 回复」; `replyCountKnown` is what the row checks.
        val unknown = topic(commentCount = 0, commentCountKnown = false).toFeedItem(nowMs = 0)
        assertFalse(unknown.replyCountKnown)

        val known = topic(commentCount = 0, commentCountKnown = true).toFeedItem(nowMs = 0)
        assertTrue(known.replyCountKnown, "a real zero is still a fact the row may print")
    }

    @Test
    fun aLastActivityTimeIsNotRenderedAsTheCreationTime() {
        // Forum-detail payloads only carry `last_time_int`; presenting it as creation made a
        // 2015 thread replied to a minute ago read 「1 分钟前」.
        val item = topic(commentCount = 3, commentCountKnown = false, createdAtKnown = false)
            .toFeedItem(nowMs = 1_700_000_000_000)
        assertEquals("", item.timeLabel)
        assertEquals(0L, item.createdMillis)
    }

    private fun topic(
        commentCount: Long,
        commentCountKnown: Boolean,
        createdAtKnown: Boolean = true,
    ): Topic = Topic(
        id = "1",
        channelId = "4",
        channelName = "",
        title = "标题",
        content = "正文",
        summary = null,
        author = Author(id = "u", name = "u", avatar = null, sourceName = "nmb"),
        createdAt = Instant.fromEpochMilliseconds(0),
        commentCount = commentCount,
        sourceId = "nmb",
        sourceName = "nmb",
        sourceUrl = "https://nmb.ai/thread/1",
        commentCountKnown = commentCountKnown,
        createdAtKnown = createdAtKnown,
    )
}
