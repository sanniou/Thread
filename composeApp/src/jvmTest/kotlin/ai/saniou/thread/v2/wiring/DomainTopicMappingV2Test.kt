package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class DomainTopicMappingV2Test {

    @Test
    fun anUnknownReplyCountIsNotPrintedAsZero() {
        // User-activity and search-post payloads carry no reply count. Mapping that absence to
        // the row's `0` used to render 「0 回复」; `replyCountKnown` is what the row checks.
        val unknown = topic(commentCount = 0, commentCountKnown = false).toFeedItem(nowMs = 0)
        assertFalse(unknown.replyCountKnown)

        val known = topic(commentCount = 0, commentCountKnown = true).toFeedItem(nowMs = 0)
        assertTrue(known.replyCountKnown, "a real zero is still a fact the row may print")
    }

    private fun topic(commentCount: Long, commentCountKnown: Boolean): Topic = Topic(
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
    )
}
