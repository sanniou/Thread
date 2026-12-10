package ai.saniou.thread.feature.media

import androidx.compose.runtime.staticCompositionLocalOf

/** One finished recording, ready for the composer's existing attachment path. */
data class VoiceClip(
    val fileName: String,
    val bytes: ByteArray,
    val durationMs: Long,
    /** True when [MAX_DURATION_MS] stopped the capture instead of the user. */
    val truncated: Boolean = false,
)

/**
 * Narrow voice-recording port.
 *
 * A desktop host implements it with Java Sound; a host without an audio device returns
 * `isAvailable() == false` and the composer hides the control. [start] fails honestly
 * when the line cannot be opened. The implementation enforces [MAX_DURATION_MS] by
 * closing the capture at the deadline, so a forgotten recording cannot grow without
 * bound; [VoiceClip.truncated] says that happened.
 *
 * [stop] is idempotent-ish: it returns the clip captured so far, or null when nothing
 * was recorded. [cancel] discards the bytes and never leaves the microphone open.
 */
interface VoiceRecorder {
    fun isAvailable(): Boolean

    suspend fun start(maxDurationMs: Long = MAX_DURATION_MS): Result<Unit>

    suspend fun stop(): Result<VoiceClip?>

    fun cancel()

    val isRecording: Boolean

    companion object {
        const val MAX_DURATION_MS: Long = 120_000L
    }
}

/** Null means the platform cannot record; the composer then omits the microphone tile. */
val LocalVoiceRecorder = staticCompositionLocalOf<VoiceRecorder?> { null }
