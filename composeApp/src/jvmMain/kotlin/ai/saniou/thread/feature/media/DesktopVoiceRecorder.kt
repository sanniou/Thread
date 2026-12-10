package ai.saniou.thread.feature.media

import java.io.ByteArrayOutputStream
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.TargetDataLine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The narrow capture surface the recorder needs; a real [TargetDataLine] adapter is
 * [JavaSoundPcmCapture], and tests supply a fake to prove deadline/cancel behaviour
 * without any audio hardware.
 */
internal interface PcmCapture {
    val sampleRate: Int
    val channels: Int

    /** Blocking read; <= 0 means the line was closed. */
    fun read(buffer: ByteArray, offset: Int, length: Int): Int

    fun close()
}

private class JavaSoundPcmCapture(
    private val line: TargetDataLine,
    private val format: AudioFormat,
) : PcmCapture {
    override val sampleRate: Int get() = format.sampleRate.toInt()
    override val channels: Int get() = format.channels

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        line.read(buffer, offset, length)

    override fun close() {
        runCatching { line.stop() }
        runCatching { line.close() }
    }
}

/**
 * Desktop recorder over Java Sound's `TargetDataLine`.
 *
 * The capture loop runs off the UI thread, appends the PCM the line really produced,
 * and closes at [maxDurationMs] — the deadline check uses the injected [nowMs], so a
 * test can advance time without sleeping. No waveform is fabricated: the UI only knows
 * "recording" and the real elapsed time.
 *
 * [isAvailable] probes `AudioSystem.isLineSupported`; a headless/container session
 * returns false and the composer hides the mic instead of failing on click.
 */
class DesktopVoiceRecorder internal constructor(
    private val captureFactory: () -> PcmCapture? = { openDefaultCapture() },
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val availabilityProbe: () -> Boolean = {
        runCatching {
            val format = preferredFormat()
            AudioSystem.isLineSupported(DataLine.Info(TargetDataLine::class.java, format))
        }.getOrDefault(false)
    },
) : VoiceRecorder {

    private class Session(
        val capture: PcmCapture,
        val startedAtMs: Long,
        val maxDurationMs: Long,
    ) {
        val pcm = ByteArrayOutputStream()
        @Volatile var stopRequested: Boolean = false
        @Volatile var finished: Boolean = false
        @Volatile var truncated: Boolean = false
        lateinit var job: Job
    }

    private val lock = Any()
    private var session: Session? = null

    override fun isAvailable(): Boolean = runCatching { availabilityProbe() }.getOrDefault(false)

    override val isRecording: Boolean
        get() = synchronized(lock) { session?.job?.isActive == true }

    override suspend fun start(maxDurationMs: Long): Result<Unit> {
        if (maxDurationMs <= 0) return Result.failure(IllegalArgumentException("录音时长必须大于 0"))
        synchronized(lock) {
            if (session != null) return Result.failure(IllegalStateException("已经在录音"))
        }
        val capture = runCatching { captureFactory() }.getOrElse { error ->
            return Result.failure(IllegalStateException("无法打开录音设备：${error.message ?: "未知错误"}"))
        } ?: return Result.failure(IllegalStateException("没有可用的录音设备"))

        val next = Session(capture = capture, startedAtMs = nowMs(), maxDurationMs = maxDurationMs)
        next.job = scope.launch(ioDispatcher) {
            val buffer = ByteArray(BUFFER_BYTES)
            try {
                while (!next.stopRequested) {
                    val read = capture.read(buffer, 0, buffer.size)
                    if (read <= 0) break
                    next.pcm.write(buffer, 0, read)
                    if (nowMs() - next.startedAtMs >= next.maxDurationMs) {
                        next.truncated = true
                        break
                    }
                }
            } finally {
                capture.close()
                next.finished = true
            }
        }
        synchronized(lock) {
            if (session != null) {
                // A concurrent second start won the race; refuse this one and free its line.
                next.stopRequested = true
                next.job.cancel()
                capture.close()
                return Result.failure(IllegalStateException("已经在录音"))
            }
            session = next
        }
        return Result.success(Unit)
    }

    override suspend fun stop(): Result<VoiceClip?> = withContext(ioDispatcher) {
        val ended = synchronized(lock) {
            val active = session ?: return@withContext Result.success(null)
            session = null
            active.stopRequested = true
            active
        }
        ended.capture.close() // unblocks a blocking TargetDataLine.read
        ended.job.join()
        val pcm = ended.pcm.toByteArray()
        if (pcm.isEmpty()) return@withContext Result.success(null)
        val duration = (nowMs() - ended.startedAtMs).coerceIn(0L, ended.maxDurationMs)
        val wav = WavEncoder.pcm16(pcm, ended.capture.sampleRate, ended.capture.channels)
        // The clip is handed over in memory; the composer's attachment path owns any
        // file it writes, so there is no scratch copy to create and delete here.
        Result.success(
            VoiceClip(
                fileName = "voice-${ended.startedAtMs}.wav",
                bytes = wav,
                durationMs = duration,
                truncated = ended.truncated,
            ),
        )
    }

    override fun cancel() {
        val active = synchronized(lock) {
            val current = session ?: return
            session = null
            current.stopRequested = true
            current
        }
        active.capture.close()
        active.job.cancel()
    }

    private companion object {
        const val BUFFER_BYTES = 4096

        fun preferredFormat(): AudioFormat = AudioFormat(44_100f, 16, 1, true, false)

        /**
         * Opens the default capture line. `isLineSupported` is checked first so a
         * headless environment fails here instead of throwing from `getLine`; sample
         * rates are tried because some Linux mixers only expose 48 kHz mono.
         */
        fun openDefaultCapture(): PcmCapture? {
            for (rate in listOf(44_100f, 48_000f, 16_000f)) {
                val format = AudioFormat(rate, 16, 1, true, false)
                val info = DataLine.Info(TargetDataLine::class.java, format)
                if (!AudioSystem.isLineSupported(info)) continue
                val line = runCatching { AudioSystem.getLine(info) as TargetDataLine }.getOrNull()
                    ?: continue
                val opened = runCatching {
                    line.open(format)
                    line.start()
                }.isSuccess
                if (opened) return JavaSoundPcmCapture(line, format)
                runCatching { line.close() }
            }
            return null
        }
    }
}
