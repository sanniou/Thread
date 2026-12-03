package ai.saniou.thread.network.cdn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImageCdnUrlTest {

    @Test
    fun buildsCanonicalOptionOrderForRootBase() {
        val url = cloudflareImageUrl(
            baseUrl = "https://cdn.example.test",
            sourceUrl = "/uploads/a.png",
            options = CloudflareImageOptions(
                width = 300,
                height = 200,
                quality = 80,
                format = CloudflareImageFormat.Auto,
                fit = CloudflareImageFit.Cover,
            ),
        )

        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/" +
                "width=300,height=200,quality=80,format=auto,fit=cover/uploads/a.png",
            url,
        )
    }

    @Test
    fun emitsOnlyProvidedOptionsAndKeepsPartialDimensions() {
        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/height=120/uploads/a.png",
            cloudflareImageUrl(
                "https://cdn.example.test",
                "/uploads/a.png",
                CloudflareImageOptions(height = 120),
            ),
        )
        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/format=avif/uploads/a.png",
            cloudflareImageUrl(
                "https://cdn.example.test/",
                "/uploads/a.png",
                CloudflareImageOptions(format = CloudflareImageFormat.Avif),
            ),
        )
        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/fit=scale-down/uploads/a.png",
            cloudflareImageUrl(
                "https://cdn.example.test",
                "/uploads/a.png",
                CloudflareImageOptions(fit = CloudflareImageFit.ScaleDown),
            ),
        )
    }

    @Test
    fun encodesSpacesAndNonAsciiPathSegments() {
        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/width=640/uploads/my%20photo.png",
            cloudflareImageUrl(
                "https://cdn.example.test",
                "/uploads/my photo.png",
                CloudflareImageOptions(width = 640),
            ),
        )
        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/width=640/uploads/" +
                "%E5%9B%BE%E7%89%87%20%E4%B8%80.png",
            cloudflareImageUrl(
                "https://cdn.example.test",
                "/uploads/图片 一.png",
                CloudflareImageOptions(width = 640),
            ),
        )
    }

    @Test
    fun preservesAlreadyEncodedEscapes() {
        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/width=64/uploads/a%20b%2Fc.png",
            cloudflareImageUrl(
                "https://cdn.example.test",
                "/uploads/a%20b%2Fc.png",
                CloudflareImageOptions(width = 64),
            ),
        )
        // A bare percent sign is not an escape and must be encoded, not dropped.
        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/width=64/uploads/100%25.png",
            cloudflareImageUrl(
                "https://cdn.example.test",
                "/uploads/100%.png",
                CloudflareImageOptions(width = 64),
            ),
        )
    }

    @Test
    fun preservesSourceQueryString() {
        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/width=64/uploads/a.png?v=2&size=full",
            cloudflareImageUrl(
                "https://cdn.example.test",
                "/uploads/a.png?v=2&size=full",
                CloudflareImageOptions(width = 64),
            ),
        )
    }

    @Test
    fun absoluteSourceKeepsOnlyPathAndQuery() {
        assertEquals(
            "https://cdn.example.test/cdn-cgi/image/width=64/uploads/a.png?v=2",
            cloudflareImageUrl(
                "https://cdn.example.test",
                "https://origin.example.test/uploads/a.png?v=2#fragment",
                CloudflareImageOptions(width = 64),
            ),
        )
    }

    @Test
    fun keepsBasePathAndNonDefaultPort() {
        assertEquals(
            "https://cdn.example.test/assets/cdn-cgi/image/width=64/uploads/a.png",
            cloudflareImageUrl(
                "https://cdn.example.test/assets",
                "/uploads/a.png",
                CloudflareImageOptions(width = 64),
            ),
        )
        assertEquals(
            "http://127.0.0.1:8080/cdn-cgi/image/width=64/uploads/a.png",
            cloudflareImageUrl(
                "http://127.0.0.1:8080",
                "/uploads/a.png",
                CloudflareImageOptions(width = 64),
            ),
        )
    }

    @Test
    fun acceptsRelativeSourceWithLeadingSlashOnly() {
        assertFailsWith<IllegalArgumentException> {
            cloudflareImageUrl(
                "https://cdn.example.test",
                "uploads/a.png",
                CloudflareImageOptions(width = 64),
            )
        }
    }

    @Test
    fun rejectsInvalidDimensionsAndQuality() {
        assertFailsWith<IllegalArgumentException> { CloudflareImageOptions(width = 0) }
        assertFailsWith<IllegalArgumentException> { CloudflareImageOptions(width = -1) }
        assertFailsWith<IllegalArgumentException> {
            CloudflareImageOptions(width = CloudflareImageOptions.MAX_DIMENSION + 1)
        }
        assertFailsWith<IllegalArgumentException> { CloudflareImageOptions(height = 0) }
        assertFailsWith<IllegalArgumentException> {
            CloudflareImageOptions(height = CloudflareImageOptions.MAX_DIMENSION + 1)
        }
        assertFailsWith<IllegalArgumentException> { CloudflareImageOptions(quality = 0) }
        assertFailsWith<IllegalArgumentException> { CloudflareImageOptions(quality = 101) }

        // Boundary values are legal.
        CloudflareImageOptions(width = 1, height = CloudflareImageOptions.MAX_DIMENSION, quality = 100)
    }

    @Test
    fun rejectsCropWithoutBothDimensions() {
        assertFailsWith<IllegalArgumentException> {
            CloudflareImageOptions(width = 100, fit = CloudflareImageFit.Crop)
        }
        assertFailsWith<IllegalArgumentException> {
            CloudflareImageOptions(height = 100, fit = CloudflareImageFit.Crop)
        }
        CloudflareImageOptions(
            width = 100,
            height = 100,
            fit = CloudflareImageFit.Crop,
        )
    }

    @Test
    fun rejectsEmptyOptions() {
        assertFailsWith<IllegalArgumentException> {
            cloudflareImageUrl(
                "https://cdn.example.test",
                "/uploads/a.png",
                CloudflareImageOptions(),
            )
        }
    }

    @Test
    fun rejectsBadBaseAndSourceUrls() {
        val options = CloudflareImageOptions(width = 64)
        listOf(
            "cdn.example.test",
            "ftp://cdn.example.test",
            "https://",
            "",
        ).forEach { base ->
            assertFailsWith<IllegalArgumentException>("base=$base") {
                cloudflareImageUrl(base, "/uploads/a.png", options)
            }
        }
        listOf(
            "",
            "   ",
            "ftp://cdn.example.test/a.png",
            "//cdn.example.test/a.png",
            "https://cdn.example.test",
            "/",
        ).forEach { source ->
            assertFailsWith<IllegalArgumentException>("source=$source") {
                cloudflareImageUrl("https://cdn.example.test", source, options)
            }
        }
    }

    @Test
    fun rejectsAlreadyTransformedSource() {
        assertFailsWith<IllegalArgumentException> {
            cloudflareImageUrl(
                "https://cdn.example.test",
                "https://cdn.example.test/cdn-cgi/image/width=64/uploads/a.png",
                CloudflareImageOptions(width = 128),
            )
        }
    }

    @Test
    fun detectsCloudflareImageUrls() {
        assertTrue(isCloudflareImageUrl("https://cdn.example.test/cdn-cgi/image/width=64/a.png"))
        assertTrue(isCloudflareImageUrl("/cdn-cgi/image/format=auto/a.png?v=1"))
        assertTrue(isCloudflareImageUrl("https://cdn.example.test/cdn-cgi/image/width=64/a.png?v=1#x"))
        assertFalse(isCloudflareImageUrl("https://cdn.example.test/uploads/a.png"))
        assertFalse(isCloudflareImageUrl("https://cdn.example.test/cdn-cgi/trace"))
        assertFalse(isCloudflareImageUrl("https://cdn.example.test/cdn-cgi/image/"))
        assertFalse(isCloudflareImageUrl("https://cdn.example.test/uploads/cdn-cgi/image/not-a-transform"))
    }

    @Test
    fun roundTripsThroughDetection() {
        val url = cloudflareImageUrl(
            "https://cdn.example.test",
            "/uploads/a.png",
            CloudflareImageOptions(width = 64),
        )

        assertTrue(isCloudflareImageUrl(url))
    }
}
