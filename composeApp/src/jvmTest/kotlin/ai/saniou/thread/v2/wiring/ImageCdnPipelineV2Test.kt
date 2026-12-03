package ai.saniou.thread.v2.wiring

import ai.saniou.thread.v2.settings.NetworkSettingsV2
import kotlin.test.Test
import kotlin.test.assertEquals


/**
 * Settings -> image loader wiring. The transformer is the only thing `ThreadImageV2`
 * applies, so these assertions are the whole "CDN on/off" contract of the pipeline.
 */
class ImageCdnPipelineV2Test {

    private val cdnOn = NetworkSettingsV2(
        imageCdnEnabled = true,
        imageCdnBase = "https://cdn.example.test",
    )

    @Test
    fun offIsAlwaysIdentity() {
        val transformer = NetworkSettingsV2(
            imageCdnEnabled = false,
            imageCdnBase = "https://cdn.example.test",
        ).imageUrlTransformer()

        assertEquals("https://i.imgur.com/a.jpg", transformer("https://i.imgur.com/a.jpg"))
    }

    @Test
    fun onWithoutABaseIsIdentity() {
        val transformer = NetworkSettingsV2(imageCdnEnabled = true).imageUrlTransformer()

        assertEquals("https://i.imgur.com/a.jpg", transformer("https://i.imgur.com/a.jpg"))
    }

    @Test
    fun anInvalidBaseIsIdentity() {
        val transformer = NetworkSettingsV2(
            imageCdnEnabled = true,
            imageCdnBase = "http://cdn.example.test",
        ).imageUrlTransformer()

        assertEquals("https://i.imgur.com/a.jpg", transformer("https://i.imgur.com/a.jpg"))
    }

    @Test
    fun onRewritesEveryHttpImageThroughTheCdn() {
        val transformer = cdnOn.imageUrlTransformer()

        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/format=auto/a.jpg",
            transformer("https://i.imgur.com/a.jpg"),
        )
        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/format=auto/uploads/b.png?v=3",
            transformer("https://cdn.example.test/uploads/b.png?v=3"),
        )
    }

    @Test
    fun alreadyTransformedUrlsAreNotRewrittenTwice() {
        val original = "https://cdn.example.test/cdn-cgi/image/format=auto/a.jpg"

        assertEquals(original, cdnOn.imageUrlTransformer()(original))
    }

    @Test
    fun relativeAndNonHttpSourcesAreUntouched() {
        val transformer = cdnOn.imageUrlTransformer()

        assertEquals("/uploads/a.jpg", transformer("/uploads/a.jpg"))
        assertEquals("data:image/png;base64,AAAA", transformer("data:image/png;base64,AAAA"))
        assertEquals("", transformer(""))
    }

    @Test
    fun aBasePathIsPreserved() {
        val transformer = NetworkSettingsV2(
            imageCdnEnabled = true,
            imageCdnBase = "https://cdn.example.test/zone",
        ).imageUrlTransformer()

        assertEquals(
            "https://cdn.example.test/zone/cdn-cgi/image/format=auto/a.jpg",
            transformer("https://i.imgur.com/a.jpg"),
        )
    }

    @Test
    fun rewriteThroughCdnKeepsTheOriginalOnBuilderRejection() {
        assertEquals(
            "https://i.imgur.com/a.jpg",
            rewriteThroughCdnV2(baseUrl = "not-a-url", sourceUrl = "https://i.imgur.com/a.jpg"),
        )
    }
}
