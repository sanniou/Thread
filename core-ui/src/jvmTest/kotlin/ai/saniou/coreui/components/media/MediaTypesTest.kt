package ai.saniou.coreui.components.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Media classification is the only place that decides "is this a player or a
 * link"; every mapping and every slot trusts it, so its precedence and its
 * refusals are pinned here.
 */
class MediaTypesTest {

    @Test
    fun urlExtensionsDecideKindCaseInsensitivelyAndIgnoreQueryAndFragment() {
        assertEquals(MediaKind.Image, MediaTypeDetector.detect("https://h.test/a/B.JPEG"))
        assertEquals(MediaKind.Image, MediaTypeDetector.detect("https://h.test/a.png?w=800#x"))
        assertEquals(MediaKind.Video, MediaTypeDetector.detect("https://h.test/clip.mp4"))
        assertEquals(MediaKind.Video, MediaTypeDetector.detect("https://h.test/clip.WEBM?t=3"))
        assertEquals(MediaKind.Audio, MediaTypeDetector.detect("https://h.test/voice.m4a"))
        assertEquals(MediaKind.Audio, MediaTypeDetector.detect("https://h.test/v.opus"))
    }

    @Test
    fun mimeTypeWinsOverTheExtension() {
        // A Discourse upload can keep a .png name while the server type is video.
        assertEquals(
            MediaKind.Video,
            MediaTypeDetector.detect("https://h.test/file.png", mimeType = "video/mp4"),
        )
        assertEquals(
            MediaKind.Audio,
            MediaTypeDetector.detect("https://h.test/file", mimeType = "audio/mpeg; charset=binary"),
        )
        assertEquals(
            MediaKind.Image,
            MediaTypeDetector.detect("https://h.test/file", mimeType = "IMAGE/PNG"),
        )
    }

    @Test
    fun extensionHintIsUsedWhenTheUrlHasNone() {
        assertEquals(
            MediaKind.Video,
            MediaTypeDetector.detect("https://h.test/uploads/short-url/abc", extensionHint = ".mp4"),
        )
        assertEquals(
            MediaKind.Audio,
            MediaTypeDetector.detect("https://h.test/uploads/abc", extensionHint = "mp3"),
        )
    }

    @Test
    fun anUnknownTargetIsOtherNeverASilentImage() {
        assertEquals(MediaKind.Other, MediaTypeDetector.detect("https://h.test/t/123"))
        assertEquals(MediaKind.Other, MediaTypeDetector.detect("https://h.test/page.html"))
        assertEquals(MediaKind.Other, MediaTypeDetector.detect(""))
        assertEquals(MediaKind.Other, MediaTypeDetector.detect(null))
        assertEquals(MediaKind.Other, MediaTypeDetector.detect("https://h.test/a", mimeType = "application/pdf"))
    }

    @Test
    fun extensionParsingRefusesNonMediaSegments() {
        assertNull(MediaTypeDetector.extensionOf("https://h.test/t/123"))
        assertNull(MediaTypeDetector.extensionOf(null))
        assertNull(MediaTypeDetector.extensionOf("https://h.test/trailing."))
        assertNull(MediaTypeDetector.extensionOf("https://h.test/a.toolongext"))
        assertEquals("webp", MediaTypeDetector.extensionOf("https://h.test/a.b.c.webp"))
        assertEquals("mp4", MediaTypeDetector.extensionOf("https://h.test/a.mp4;stream"))
    }

    @Test
    fun streamingManifestsAreFlaggedSeparately() {
        assertTrue(MediaTypeDetector.isStreamingManifest("https://h.test/live.m3u8"))
        assertTrue(MediaTypeDetector.isStreamingManifest("https://h.test/live.mpd"))
        assertFalse(MediaTypeDetector.isStreamingManifest("https://h.test/clip.mp4"))
        assertFalse(MediaTypeDetector.isStreamingManifest(null))
        // Still a video kind: the slot decides it needs an external player.
        assertEquals(MediaKind.Video, MediaTypeDetector.detect("https://h.test/live.m3u8"))
    }

    @Test
    fun defaultExtensionsCoverEveryKind() {
        assertEquals("jpg", MediaTypeDetector.defaultExtension(MediaKind.Image))
        assertEquals("mp4", MediaTypeDetector.defaultExtension(MediaKind.Video))
        assertEquals("mp3", MediaTypeDetector.defaultExtension(MediaKind.Audio))
        assertEquals("bin", MediaTypeDetector.defaultExtension(MediaKind.Other))
    }
}