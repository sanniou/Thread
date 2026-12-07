package ai.saniou.thread.data.mapper

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Topic
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class TopicEntityMappingTest {

    @Test
    fun anUnknownActivityTimeFallsBackToCreationInsteadOfTheEpoch() {
        // The DB column is NOT NULL DEFAULT 0 and every ORDER BY lastReplyAt DESC treats 0 as
        // 1970, so an unknown activity time sank the row below everything else.
        val created = Instant.fromEpochMilliseconds(1_700_000_000_000)
        val entity = topic(lastReplyAt = null, createdAt = created).toEntityNoLastKey()
        assertEquals(1_700_000_000_000, entity.lastReplyAt)

        val known = topic(lastReplyAt = 1_700_000_500_000, createdAt = created).toEntityNoLastKey()
        assertEquals(1_700_000_500_000, known.lastReplyAt)
    }

    private fun topic(lastReplyAt: Long?, createdAt: Instant): Topic = Topic(
        id = "1",
        channelId = "4",
        channelName = "",
        title = "标题",
        content = "正文",
        summary = null,
        author = Author(id = "u", name = "u", avatar = null, sourceName = "nmb"),
        createdAt = createdAt,
        commentCount = 0,
        sourceId = "nmb",
        sourceName = "nmb",
        sourceUrl = "https://nmb.ai/thread/1",
        lastReplyAt = lastReplyAt,
    )
}
