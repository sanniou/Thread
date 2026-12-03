package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.thread.domain.model.forum.Image
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Connector payloads are inconsistent: real media can arrive in the `images`
 * list (Discourse renames video/audio uploads) or only in the body markup. This
 * pins the split so the UI never renders a player for an image and never hides a
 * video behind an `<img>` slot.
 */
class PostMediaMappingV2Test {

    private fun image(
        url: String,
        thumb: String = url,
        extension: String? = null,
        name: String? = null,
    ) = Image(
        originalUrl = url,
        thumbnailUrl = thumb,
        name = name,
        extension = extension,
    )

    @Test
    fun imagesStayInTheGridAndMediaBecomesClips() {
        val split = postMediaSplitV2(
            images = listOf(
                image("https://h.test/a.png", "https://h.test/a-thumb.png"),
                image("https://h.test/clip.mp4", "https://h.test/clip-thumb.jpg"),
            ),
            body = "",
            idPrefix = "p1",
        )

        assertEquals(listOf("https://h.test/a.png"), split.images.map { it.url })
        assertEquals(MediaKindV2.Image, split.images.single().kind)
        assertEquals("https://h.test/a-thumb.png", split.images.single().thumbnailUrl)

        assertEquals(listOf("https://h.test/clip.mp4"), split.clips.map { it.url })
        assertEquals(MediaKindV2.Video, split.clips.single().kind)
        assertEquals("https://h.test/clip-thumb.jpg", split.clips.single().posterUrl)
    }

    @Test
    fun anAttachmentWithoutAnExtensionUsesTheDomainExtensionHint() {
        val split = postMediaSplitV2(
            images = listOf(
                image(
                    url = "https://h.test/uploads/short-url/abc123",
                    thumb = "https://h.test/uploads/short-url/abc123.jpg",
                    extension = "mp3",
                    name = "语音.mp3",
                ),
            ),
            body = "",
            idPrefix = "p1",
        )
        assertTrue(split.images.isEmpty())
        assertEquals(MediaKindV2.Audio, split.clips.single().kind)
        assertEquals("语音.mp3", split.clips.single().label)
    }

    @Test
    fun bodyMediaIsAppendedInDocumentOrder() {
        val split = postMediaSplitV2(
            images = emptyList(),
            body = """<p>hi</p><video src="https://h.test/v.mp4"></video><audio src="https://h.test/a.mp3"></audio>""",
            idPrefix = "p1",
        )
        assertEquals(
            listOf("https://h.test/v.mp4", "https://h.test/a.mp3"),
            split.clips.map { it.url },
        )
        assertEquals(listOf(MediaKindV2.Video, MediaKindV2.Audio), split.clips.map { it.kind })
    }

    @Test
    fun aUrlDeliveredByBothTheAttachmentAndTheBodyAppearsOnce() {
        val split = postMediaSplitV2(
            images = listOf(image("https://h.test/clip.mp4")),
            body = """<video src="https://h.test/clip.mp4"></video>""",
            idPrefix = "p1",
        )
        assertEquals(1, split.clips.size)
    }

    @Test
    fun imagesInsideTheBodyAreNotDuplicatedIntoClips() {
        val split = postMediaSplitV2(
            images = emptyList(),
            body = """<p><img src="https://h.test/a.png"></p>""",
            idPrefix = "p1",
        )
        assertTrue(split.clips.isEmpty())
        assertTrue(split.images.isEmpty())
    }

    @Test
    fun articleBodyMediaIsExtractedWithoutAnAttachmentList() {
        val clips = articleMediaV2("""<video src="https://h.test/a.mp4"></video>""")
        assertEquals(listOf("https://h.test/a.mp4"), clips.map { it.url })
        assertTrue(articleMediaV2("plain text").isEmpty())
    }

    @Test
    fun aPosterIsDroppedWhenItEqualsTheUrl() {
        val split = postMediaSplitV2(
            images = listOf(image("https://h.test/a.png")),
            body = "",
            idPrefix = "p1",
        )
        assertEquals(null, split.images.single().thumbnailUrl)
    }
}