package ai.saniou.coreui.v2.media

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
class MediaTypesV2Test {

    @Test
    fun urlExtensionsDecideKindCaseInsensitivelyAndIgnoreQueryAndFragment() {
        assertEquals(MediaKindV2.Image, MediaTypeDetectorV2.detect("https://h.test/a/B.JPEG"))
        assertEquals(MediaKindV2.Image, MediaTypeDetectorV2.detect("https://h.test/a.png?w=800#x"))
        assertEquals(MediaKindV2.Video, MediaTypeDetectorV2.detect("https://h.test/clip.mp4"))
        assertEquals(MediaKindV2.Video, MediaTypeDetectorV2.detect("https://h.test/clip.WEBM?t=3"))
        assertEquals(MediaKindV2.Audio, MediaTypeDetectorV2.detect("https://h.test/voice.m4a"))
        assertEquals(MediaKindV2.Audio, MediaTypeDetectorV2.detect("https://h.test/v.opus"))
    }

    @Test
    fun mimeTypeWinsOverTheExtension() {
        // A Discourse upload can keep a .png name while the server type is video.
        assertEquals(
            MediaKindV2.Video,
            MediaTypeDetectorV2.detect("https://h.test/file.png", mimeType = "video/mp4"),
        )
        assertEquals(
            MediaKindV2.Audio,
            MediaTypeDetectorV2.detect("https://h.test/file", mimeType = "audio/mpeg; charset=binary"),
        )
        assertEquals(
            MediaKindV2.Image,
            MediaTypeDetectorV2.detect("https://h.test/file", mimeType = "IMAGE/PNG"),
        )
    }

    @Test
    fun extensionHintIsUsedWhenTheUrlHasNone() {
        assertEquals(
            MediaKindV2.Video,
            MediaTypeDetectorV2.detect("https://h.test/uploads/short-url/abc", extensionHint = ".mp4"),
        )
        assertEquals(
            MediaKindV2.Audio,
            MediaTypeDetectorV2.detect("https://h.test/uploads/abc", extensionHint = "mp3"),
        )
    }

    @Test
    fun anUnknownTargetIsOtherNeverASilentImage() {
        assertEquals(MediaKindV2.Other, MediaTypeDetectorV2.detect("https://h.test/t/123"))
        assertEquals(MediaKindV2.Other, MediaTypeDetectorV2.detect("https://h.test/page.html"))
        assertEquals(MediaKindV2.Other, MediaTypeDetectorV2.detect(""))
        assertEquals(MediaKindV2.Other, MediaTypeDetectorV2.detect(null))
        assertEquals(MediaKindV2.Other, MediaTypeDetectorV2.detect("https://h.test/a", mimeType = "application/pdf"))
    }

    @Test
    fun extensionParsingRefusesNonMediaSegments() {
        assertNull(MediaTypeDetectorV2.extensionOf("https://h.test/t/123"))
        assertNull(MediaTypeDetectorV2.extensionOf(null))
        assertNull(MediaTypeDetectorV2.extensionOf("https://h.test/trailing."))
        assertNull(MediaTypeDetectorV2.extensionOf("https://h.test/a.toolongext"))
        assertEquals("webp", MediaTypeDetectorV2.extensionOf("https://h.test/a.b.c.webp"))
        assertEquals("mp4", MediaTypeDetectorV2.extensionOf("https://h.test/a.mp4;stream"))
    }

    @Test
    fun streamingManifestsAreFlaggedSeparately() {
        assertTrue(MediaTypeDetectorV2.isStreamingManifest("https://h.test/live.m3u8"))
        assertTrue(MediaTypeDetectorV2.isStreamingManifest("https://h.test/live.mpd"))
        assertFalse(MediaTypeDetectorV2.isStreamingManifest("https://h.test/clip.mp4"))
        assertFalse(MediaTypeDetectorV2.isStreamingManifest(null))
        // Still a video kind: the slot decides it needs an external player.
        assertEquals(MediaKindV2.Video, MediaTypeDetectorV2.detect("https://h.test/live.m3u8"))
    }

    @Test
    fun defaultExtensionsCoverEveryKind() {
        assertEquals("jpg", MediaTypeDetectorV2.defaultExtension(MediaKindV2.Image))
        assertEquals("mp4", MediaTypeDetectorV2.defaultExtension(MediaKindV2.Video))
        assertEquals("mp3", MediaTypeDetectorV2.defaultExtension(MediaKindV2.Audio))
        assertEquals("bin", MediaTypeDetectorV2.defaultExtension(MediaKindV2.Other))
    }
}