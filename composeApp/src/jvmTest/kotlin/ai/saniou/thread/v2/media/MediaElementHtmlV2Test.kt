package ai.saniou.thread.v2.media

import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.coreui.v2.media.MediaPlaybackRequestV2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The HTML contract of the desktop element. Playback itself needs a real CEF
 * process (screenshot/manual only), but the document it loads is pure and pinned
 * here: controls on, autoplay off, failures observable, URLs escaped.
 */
class MediaElementHtmlV2Test {

    private fun video(
        url: String = "https://h.test/clip.mp4",
        poster: String? = "https://h.test/p.jpg",
    ) = MediaPlaybackRequestV2(
        url = url,
        kind = MediaKindV2.Video,
        posterUrl = poster,
        title = "演示 <视频>",
    )

    @Test
    fun videoDocumentUsesNativeControlsAndNeverAutoplays() {
        val html = MediaElementHtmlV2.build(video())
        assertTrue(html.contains("<video src=\"https://h.test/clip.mp4\""), html)
        assertTrue(html.contains("controls"), html)
        assertFalse(html.contains("autoplay"), "sound must never start by itself")
        assertTrue(html.contains("poster=\"https://h.test/p.jpg\""), html)
        // The slot relies on this flag; without it a failure would look like a stall.
        assertTrue(html.contains("__threadMediaError"), html)
        assertTrue(html.contains("preload=\"metadata\""), html)
    }

    @Test
    fun audioDocumentIsAnAudioElementWithoutAPoster() {
        val html = MediaElementHtmlV2.build(
            MediaPlaybackRequestV2(
                url = "https://h.test/voice.mp3",
                kind = MediaKindV2.Audio,
                posterUrl = "https://h.test/ignored.jpg",
                title = null,
            ),
        )
        assertTrue(html.contains("<audio src=\"https://h.test/voice.mp3\""), html)
        assertFalse(html.contains("<video"), html)
        assertFalse(html.contains("poster="), "an audio element has no poster attribute")
    }

    @Test
    fun urlsAndTitlesAreEscaped() {
        val html = MediaElementHtmlV2.build(
            video(url = "https://h.test/a.mp4?x=1&y=\"2\"", poster = null),
        )
        assertTrue(html.contains("https://h.test/a.mp4?x=1&amp;y=&quot;2&quot;"), html)
        assertTrue(html.contains("演示 &lt;视频&gt;"), html)
        assertFalse(html.contains("poster="), html)
    }

    @Test
    fun aMissingPosterAndTitleFallBackToAPlainDocument() {
        val html = MediaElementHtmlV2.build(
            MediaPlaybackRequestV2(url = "https://h.test/a.webm", kind = MediaKindV2.Video),
        )
        assertTrue(html.contains("<title>Thread media</title>"), html)
        assertTrue(html.contains("<video src=\"https://h.test/a.webm\" controls"), html)
    }

    @Test
    fun mediaErrorCodesAreTranslatedToReadableText() {
        val html = MediaElementHtmlV2.build(video())
        assertTrue(html.contains("不支持这个编码"), html)
        assertTrue(html.contains("解码失败"), html)
        assertTrue(html.contains("网络错误"), html)
    }

    @Test
    fun theProbeResultIsUnwrappedFromItsJsonQuotes() {
        assertEquals("", decodeJsString(null))
        assertEquals("", decodeJsString(""))
        assertEquals("", decodeJsString("\"\""))
        assertEquals("", decodeJsString("null"))
        assertEquals("codec failed", decodeJsString("\"codec failed\""))
        assertEquals("a \"quoted\" word", decodeJsString("\"a \\\"quoted\\\" word\""))
    }
}