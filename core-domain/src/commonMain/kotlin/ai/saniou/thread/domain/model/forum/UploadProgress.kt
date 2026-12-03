package ai.saniou.thread.domain.model.forum

/**
 * Real byte progress of one attachment upload.
 *
 * [totalBytes] is `0` (or negative) when the transport cannot report a content
 * length; callers must then render an honest indeterminate state instead of
 * inventing a percentage.
 */
data class UploadProgress(
    val uploadedBytes: Long,
    val totalBytes: Long,
) {
    /** 0..1 when the transport reported a length, null when progress is not measurable. */
    val fraction: Float?
        get() = if (totalBytes > 0) {
            (uploadedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            null
        }
}
