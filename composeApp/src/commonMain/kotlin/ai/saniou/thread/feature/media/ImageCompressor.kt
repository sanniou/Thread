package ai.saniou.thread.feature.media

import ai.saniou.thread.domain.model.forum.PostAttachment
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * What a compression attempt produced.
 *
 * [attachment] is always a usable attachment: on a failed or non-beneficial attempt it
 * is the original bytes, never a half-written image. [note] is the real sentence the
 * composer shows ("3.1 MB → 780 KB"); null means "nothing to say" (below threshold or
 * unsupported type). [applied] is true only when [attachment] differs from the input.
 */
data class CompressedAttachment(
    val attachment: PostAttachment,
    val originalBytes: Int,
    val finalBytes: Int,
    val applied: Boolean,
    val note: String? = null,
)

/**
 * Pure compression policy, shared by the port and tests.
 *
 * The threshold is a byte count, not a ratio: below it the original is kept untouched
 * rather than re-encoded (a re-encode can grow a small JPEG). Only image content types
 * are considered; the picker also accepts audio/video and those must pass through.
 */
object ImageCompressionPolicy {
    const val DEFAULT_THRESHOLD_BYTES: Long = 2L * 1024L * 1024L

    fun shouldCompress(
        contentType: String,
        bytes: Int,
        thresholdBytes: Long = DEFAULT_THRESHOLD_BYTES,
    ): Boolean = bytes > thresholdBytes && supports(contentType)

    fun supports(contentType: String): Boolean {
        val type = contentType.substringBefore(';').trim().lowercase()
        return type == "image/jpeg" || type == "image/png"
    }

    /** Human-readable sizes with one decimal below 10 MB, the chip's own vocabulary. */
    fun sizeLabel(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> {
            val tenths = bytes * 10 / (1024 * 1024)
            "${tenths / 10}.${tenths % 10} MB"
        }
    }

    fun note(originalBytes: Int, finalBytes: Int): String =
        "${sizeLabel(originalBytes.toLong())} → ${sizeLabel(finalBytes.toLong())}"
}

/**
 * Narrow platform port for pre-upload image compression.
 *
 * Implementations must never throw to the composer: a decode/write failure returns the
 * original attachment with a truthful [CompressedAttachment.note] (and [applied] false).
 * The composer may then upload exactly what the picker produced.
 */
interface ImageCompressor {
    val thresholdBytes: Long
    val maxDimensionPx: Int
    val jpegQuality: Float

    fun supports(contentType: String): Boolean = ImageCompressionPolicy.supports(contentType)

    fun shouldCompress(attachment: PostAttachment): Boolean =
        ImageCompressionPolicy.shouldCompress(attachment.contentType, attachment.bytes.size, thresholdBytes)

    suspend fun compress(attachment: PostAttachment): CompressedAttachment
}

/** Null when the host has no compressor; the composer then uploads originals. */
val LocalImageCompressor = staticCompositionLocalOf<ImageCompressor?> { null }

/** Identity result used by defaults/fakes: no work, no claim. */
fun identityCompression(attachment: PostAttachment): CompressedAttachment =
    CompressedAttachment(
        attachment = attachment,
        originalBytes = attachment.bytes.size,
        finalBytes = attachment.bytes.size,
        applied = false,
    )
