package ai.saniou.coreui.v2.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Body media extraction: the reading surface must find real player targets in
 * cooked HTML and Markdown without turning ordinary links into players.
 */
class MediaUrlExtractorV2Test {

    @Test
    fun videoTagCarriesSrcAndPoster() {
        val clips = MediaUrlExtractorV2.extract(
            """<p>watch</p><video poster="https://h.test/p.jpg" controls><source src="https://h.test/clip.mp4"></video>""",
        )
        assertEquals(1, clips.size)
        assertEquals("https://h.test/clip.mp4", clips[0].url)
        assertEquals(MediaKindV2.Video, clips[0].kind)
        assertEquals("https://h.test/p.jpg", clips[0].posterUrl)
    }

    @Test
    fun aVideoTagWithItsOwnSrcIsFound() {
        val clips = MediaUrlExtractorV2.extract("""<video src='https://h.test/a.webm' title="演示"></video>""")
        assertEquals(1, clips.size)
        assertEquals("https://h.test/a.webm", clips[0].url)
        assertEquals("演示", clips[0].label)
    }

    @Test
    fun audioTagBecomesAnAudioClip() {
        // Discourse voice messages render as an <audio> element inside a wrap.
        val clips = MediaUrlExtractorV2.extract(
            """<div class="voice"><audio src="https://h.test/voice.mp3"></audio></div>""",
        )
        assertEquals(1, clips.size)
        assertEquals(MediaKindV2.Audio, clips[0].kind)
    }

    @Test
    fun anAudioElementWithNoFileExtensionIsStillAudio() {
        // Tieba voice messages are md5-addressed: no extension, no MIME, the element
        // itself is the only kind hint. Dropping it left the reader with nothing.
        val clips = MediaUrlExtractorV2.extract(
            """<audio src="https://tiebac.baidu.com/c/p/voice?voice_md5=abc&amp;play_from=pb_voice_play" title="语音 3″"></audio>""",
        )
        assertEquals(1, clips.size)
        assertEquals(MediaKindV2.Audio, clips[0].kind)
        assertEquals(
            "https://tiebac.baidu.com/c/p/voice?voice_md5=abc&play_from=pb_voice_play",
            clips[0].url,
        )
        assertEquals("语音 3″", clips[0].label)
    }

    @Test
    fun anAudioElementWrappingASourceWithoutAnExtensionIsFound() {
        val clips = MediaUrlExtractorV2.extract(
            """<audio title="语音"><source src="https://h.test/c/p/voice?voice_md5=xyz"></audio>""",
        )
        assertEquals(MediaKindV2.Audio, clips.single().kind)
        assertEquals("语音", clips.single().label)
    }

    @Test
    fun aPlainLinkToAnExtensionlessVoiceUrlIsNotGuessed() {
        // The same URL as bare text or a Markdown link has no kind hint: it stays a
        // link, because guessing there would put a player on an ordinary URL.
        val bare = MediaUrlExtractorV2.extract(
            "https://tiebac.baidu.com/c/p/voice?voice_md5=abc",
        )
        assertTrue(bare.isEmpty(), bare.toString())
        val markdown = MediaUrlExtractorV2.extract(
            "[语音](https://tiebac.baidu.com/c/p/voice?voice_md5=abc)",
        )
        assertTrue(markdown.isEmpty(), markdown.toString())
    }

    @Test
    fun markdownUploadFormsAreDetected() {
        val clips = MediaUrlExtractorV2.extract(
            "![clip|video](https://h.test/uploads/clip.mp4)\n" +
                "[语音](https://h.test/uploads/voice.m4a?download=1)",
        )
        assertEquals(listOf("https://h.test/uploads/clip.mp4", "https://h.test/uploads/voice.m4a?download=1"), clips.map { it.url })
        assertEquals("clip|video", clips[0].label)
        assertEquals(MediaKindV2.Audio, clips[1].kind)
    }

    @Test
    fun bareUrlsAreFoundAndSentencePunctuationIsTrimmed() {
        val clips = MediaUrlExtractorV2.extract(
            "看看这个 https://h.test/clip.mp4. 还有 (https://h.test/song.ogg)",
        )
        assertEquals(listOf("https://h.test/clip.mp4", "https://h.test/song.ogg"), clips.map { it.url })
    }

    @Test
    fun imagesAreNotReturnedByTheDefaultFilter() {
        val clips = MediaUrlExtractorV2.extract(
            """<p><img src="https://h.test/a.png"><a href="https://h.test/b.jpg">b</a></p>""",
        )
        assertTrue(clips.isEmpty())
    }

    @Test
    fun theSameUrlFromTagAndTextAppearsOnce() {
        val clips = MediaUrlExtractorV2.extract(
            """<video src="https://h.test/clip.mp4"></video> and again https://h.test/clip.mp4""",
        )
        assertEquals(1, clips.size)
    }

    @Test
    fun ordinaryLinksAndMalformedSourcesAreIgnored() {
        val clips = MediaUrlExtractorV2.extract(
            """<p>https://h.test/t/123 https://h.test/page.html</p><video src="clip.mp4"></video>""",
        )
        assertTrue(clips.isEmpty())
    }

    @Test
    fun kindsFilterSelectsOnlyVideo() {
        val markup = """<video src="https://h.test/a.mp4"></video><audio src="https://h.test/b.mp3"></audio>"""
        assertEquals(listOf(MediaKindV2.Video), MediaUrlExtractorV2.extract(markup, setOf(MediaKindV2.Video)).map { it.kind })
        assertEquals(2, MediaUrlExtractorV2.extract(markup).size)
    }

    @Test
    fun escapedAmpersandsAreDecoded() {
        val clips = MediaUrlExtractorV2.extract("""<video src="https://h.test/a.mp4?x=1&amp;y=2"></video>""")
        assertEquals("https://h.test/a.mp4?x=1&y=2", clips.single().url)
    }

    @Test
    fun anEmptyBodyYieldsNothing() {
        assertTrue(MediaUrlExtractorV2.extract("").isEmpty())
        assertTrue(MediaUrlExtractorV2.extract("plain text without links").isEmpty())
    }
}