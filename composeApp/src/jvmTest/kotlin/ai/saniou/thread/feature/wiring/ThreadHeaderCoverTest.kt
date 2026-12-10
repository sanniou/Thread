package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.feature.thread.ThreadRequest
import ai.saniou.thread.feature.thread.ThreadVariant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * The reader's cover band is data, not decoration: [ThreadHeader.coverUrl] is exactly the
 * topic's own first image, and an image-less topic keeps it blank so no band is painted.
 */
class ThreadHeaderCoverTest {

    private fun topic(images: List<Image>) = Topic(
        id = "t1",
        channelId = "dev",
        channelName = "开发调优",
        title = "阅读列多宽",
        content = "正文",
        summary = null,
        author = Author(id = "u1", name = "alice"),
        createdAt = Instant.fromEpochMilliseconds(0),
        commentCount = 2,
        images = images,
        sourceId = "discourse",
        sourceName = "Linux.do",
        sourceUrl = "https://example.test/t/1",
    )

    private fun headerOf(topic: Topic?) = buildThreadHeader(
        request = ThreadRequest(topicId = "t1", sourceId = "discourse"),
        metadata = null,
        topic = topic,
        comments = emptyList(),
        now = 0,
        variant = ThreadVariant.Discussion,
    )

    @Test
    fun theHeaderCarriesTheTopicsFirstImageAsItsCover() {
        val first = Image("https://example.test/a.png", "https://example.test/a-thumb.png")
        val second = Image("https://example.test/b.png", "https://example.test/b-thumb.png")
        assertEquals("https://example.test/a.png", headerOf(topic(listOf(first, second))).coverUrl)
    }

    @Test
    fun aTopicWithoutImagesKeepsTheCoverBlank() {
        assertEquals("", headerOf(topic(emptyList())).coverUrl)
        assertEquals("", headerOf(null).coverUrl)
    }
}
