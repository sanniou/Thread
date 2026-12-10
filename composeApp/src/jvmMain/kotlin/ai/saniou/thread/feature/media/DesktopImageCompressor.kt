package ai.saniou.thread.feature.media

import ai.saniou.thread.domain.model.forum.PostAttachment
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Desktop compression with ImageIO, behind the common [ImageCompressor] port.
 *
 * Strategy:
 * - Files at or below [thresholdBytes] (and every non-JPEG/PNG) are returned untouched
 *   without decoding; re-encoding a small file can make it larger.
 * - Larger images are downscaled to [maxDimensionPx] (long edge) and JPEG is re-encoded
 *   at [jpegQuality]. PNG keeps lossless output after the downscale.
 * - If the result is not smaller, the original attachment wins. Any decode/encode/write
 *   failure also returns the original with a real failure note — the composer never
 *   loses a file to a compressor problem.
 *
 * The output name/content type follows the chosen format, so a `.jpeg` upload is sent
 * with the bytes the server actually receives.
 */
class DesktopImageCompressor(
    override val thresholdBytes: Long = ImageCompressionPolicy.DEFAULT_THRESHOLD_BYTES,
    override val maxDimensionPx: Int = 2048,
    override val jpegQuality: Float = 0.82f,
) : ImageCompressor {

    override suspend fun compress(attachment: PostAttachment): CompressedAttachment =
        withContext(Dispatchers.Default) {
            if (!shouldCompress(attachment)) return@withContext identityCompression(attachment)
            val original = attachment.bytes.size
            runCatching { reencode(attachment) }.fold(
                onSuccess = { compressed ->
                    if (compressed.bytes.size >= original) {
                        CompressedAttachment(
                            attachment = attachment,
                            originalBytes = original,
                            finalBytes = original,
                            applied = false,
                            note = "压缩后没有变小，已保留原图",
                        )
                    } else {
                        CompressedAttachment(
                            attachment = compressed,
                            originalBytes = original,
                            finalBytes = compressed.bytes.size,
                            applied = true,
                            note = ImageCompressionPolicy.note(original, compressed.bytes.size),
                        )
                    }
                },
                onFailure = { error ->
                    CompressedAttachment(
                        attachment = attachment,
                        originalBytes = original,
                        finalBytes = original,
                        applied = false,
                        note = "压缩失败，已保留原图：${error.message ?: "无法解码图片"}",
                    )
                },
            )
        }

    private fun reencode(attachment: PostAttachment): PostAttachment {
        val source = ImageIO.read(ByteArrayInputStream(attachment.bytes))
            ?: error("ImageIO 无法解码这张图片")
        val jpeg = attachment.contentType.substringBefore(';').trim().equals("image/jpeg", true)
        val scaled = scaleDown(source, maxDimensionPx)
        val target = if (jpeg) flattenOnWhite(scaled) else scaled
        val bytes = if (jpeg) writeJpeg(target, jpegQuality) else writePng(target)
        val name = if (jpeg) attachment.fileName.toJpegName() else attachment.fileName.toPngName()
        return PostAttachment(
            fileName = name,
            bytes = bytes,
            contentType = if (jpeg) "image/jpeg" else "image/png",
        )
    }

    private fun scaleDown(source: BufferedImage, maxEdge: Int): BufferedImage {
        val longEdge = maxOf(source.width, source.height)
        if (longEdge <= maxEdge) return source
        val ratio = maxEdge.toDouble() / longEdge
        val width = (source.width * ratio).toInt().coerceAtLeast(1)
        val height = (source.height * ratio).toInt().coerceAtLeast(1)
        val scaled = BufferedImage(
            width,
            height,
            if (source.colorModel.hasAlpha()) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB,
        )
        scaled.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            drawImage(source, 0, 0, width, height, null)
            dispose()
        }
        return scaled
    }

    /** JPEG has no alpha channel; transparent pixels become the page's white, not black. */
    private fun flattenOnWhite(source: BufferedImage): BufferedImage {
        if (!source.colorModel.hasAlpha()) return source
        val rgb = BufferedImage(source.width, source.height, BufferedImage.TYPE_INT_RGB)
        rgb.createGraphics().apply {
            color = Color.WHITE
            fillRect(0, 0, source.width, source.height)
            drawImage(source, 0, 0, null)
            dispose()
        }
        return rgb
    }

    private fun writeJpeg(image: BufferedImage, quality: Float): ByteArray {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val output = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(output).use { stream ->
            writer.output = stream
            val param = writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = quality.coerceIn(0.1f, 1f)
            }
            writer.write(null, IIOImage(image, null, null), param)
        }
        writer.dispose()
        return output.toByteArray()
    }

    private fun writePng(image: BufferedImage): ByteArray {
        val output = ByteArrayOutputStream()
        check(ImageIO.write(image, "png", output)) { "当前 JVM 没有 PNG 编码器" }
        return output.toByteArray()
    }

    private fun String.toJpegName(): String {
        val base = File(this).name.substringBeforeLast('.', this)
        return "$base.jpg"
    }

    private fun String.toPngName(): String {
        val base = File(this).name.substringBeforeLast('.', this)
        return "$base.png"
    }
}
