package ai.saniou.thread.feature.media

import java.io.ByteArrayOutputStream

/**
 * Canonical 16-bit mono PCM WAV encoder for the desktop recorder.
 *
 * Lives in `jvmMain` because the header is written with `ByteArrayOutputStream`;
 * `commonMain` must stay free of `java.*`. Java Sound delivers signed little-endian PCM,
 * so the header mirrors that. Kept internal and free of audio hardware so the container
 * is testable without a line.
 */
internal object WavEncoder {
    fun pcm16(pcm: ByteArray, sampleRate: Int, channels: Int): ByteArray {
        require(sampleRate > 0) { "sampleRate must be positive" }
        require(channels in 1..8) { "unsupported channel count: $channels" }
        val byteRate = sampleRate * channels * 2
        val blockAlign = channels * 2
        val out = ByteArrayOutputStream(44 + pcm.size)
        fun ascii(value: String) = out.write(value.toByteArray(Charsets.US_ASCII))
        fun le16(value: Int) {
            out.write(value and 0xFF)
            out.write((value ushr 8) and 0xFF)
        }
        fun le32(value: Int) {
            out.write(value and 0xFF)
            out.write((value ushr 8) and 0xFF)
            out.write((value ushr 16) and 0xFF)
            out.write((value ushr 24) and 0xFF)
        }
        ascii("RIFF")
        le32(36 + pcm.size)
        ascii("WAVE")
        ascii("fmt ")
        le32(16)
        le16(1) // PCM
        le16(channels)
        le32(sampleRate)
        le32(byteRate)
        le16(blockAlign)
        le16(16) // bits per sample
        ascii("data")
        le32(pcm.size)
        out.write(pcm)
        return out.toByteArray()
    }
}
