package ai.saniou.thread.feature.media

import ai.saniou.thread.domain.model.forum.PostAttachment
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The compressor must be boringly safe: below threshold or undecodable, the picked bytes
 * are uploaded unchanged; only a smaller real result may replace them.
 */
class ImageCompressorTest {

    private fun jpeg(width: Int, height: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        for (x in 0 until width) {
            graphics.color = Color(x % 256, (x * 3) % 256, (x * 7) % 256)
            graphics.drawLine(x, 0, x, height)
        }
        graphics.dispose()
        return ByteArrayOutputStream().also { ImageIO.write(image, "jpeg", it) }.toByteArray()
    }

    @Test
    fun `below threshold the original is returned without decoding`() = runTest {
        val original = PostAttachment("tiny.png", byteArrayOf(1, 2, 3), "image/png")
        val result = DesktopImageCompressor(thresholdBytes = 64).compress(original)
        assertFalse(result.applied)
        assertEquals(original.bytes.toList(), result.attachment.bytes.toList())
        assertEquals(null, result.note)
    }

    @Test
    fun `undecodable image keeps the original with an honest note`() = runTest {
        val original = PostAttachment("broken.jpg", ByteArray(32) { 0x7F }, "image/jpeg")
        val result = DesktopImageCompressor(thresholdBytes = 1).compress(original)
        assertFalse(result.applied)
        assertEquals(original, result.attachment)
        assertContains(result.note.orEmpty(), "压缩失败")
    }

    @Test
    fun `large jpeg is downscaled and reports real before after sizes`() = runTest {
        val original = PostAttachment("large.jpg", jpeg(600, 400), "image/jpeg")
        val result = DesktopImageCompressor(
            thresholdBytes = 1,
            maxDimensionPx = 100,
            jpegQuality = 0.8f,
        ).compress(original)
        assertTrue(result.applied, "expected applied, note=${result.note}")
        assertEquals("image/jpeg", result.attachment.contentType)
        assertTrue(result.attachment.fileName.endsWith(".jpg"))
        assertTrue(result.finalBytes < result.originalBytes)
        assertContains(result.note.orEmpty(), "→")
        val decoded = ImageIO.read(result.attachment.bytes.inputStream())
        assertTrue(maxOf(decoded.width, decoded.height) <= 100)
    }
}
