package ai.saniou.thread.feature.media

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Recorder tests run against a fake `PcmCapture` and a fake clock, so no audio device is
 * assumed. They prove the two promises the UI depends on: no device means unavailable,
 * and the deadline closes the capture on its own.
 */
class VoiceRecorderTest {

    private class FakeCapture(
        private val onAdvance: () -> Unit,
        override val sampleRate: Int = 44_100,
        override val channels: Int = 1,
    ) : PcmCapture {
        var closed = false
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            buffer.fill(7, offset, offset + 320)
            onAdvance()
            return 320
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun `unavailable device reports false and start fails honestly`() = runTest {
        val recorder = DesktopVoiceRecorder(
            captureFactory = { null },
            availabilityProbe = { false },
            scope = this,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        assertFalse(recorder.isAvailable())
        val started = recorder.start()
        assertTrue(started.isFailure)
        assertContains(started.exceptionOrNull()?.message.orEmpty(), "录音设备")
    }

    @Test
    fun `max duration stops the capture and returns a wav clip`() = runTest {
        var now = 0L
        val capture = FakeCapture(onAdvance = { now += 250 })
        val recorder = DesktopVoiceRecorder(
            captureFactory = { capture },
            nowMs = { now },
            availabilityProbe = { true },
            scope = this,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        assertTrue(recorder.isAvailable())
        assertTrue(recorder.start(maxDurationMs = 1_000).isSuccess)
        val clip = assertNotNull(recorder.stop().getOrNull())
        assertTrue(capture.closed)
        assertTrue(clip.truncated, "deadline should mark the clip truncated")
        assertEquals(1_000L, clip.durationMs)
        // 4 reads * 320 PCM bytes + 44-byte RIFF header.
        assertEquals(44 + 4 * 320, clip.bytes.size)
        assertEquals("RIFF", clip.bytes.copyOfRange(0, 4).toString(Charsets.US_ASCII))
        assertFalse(recorder.isRecording)
    }

    @Test
    fun `cancel discards bytes and closes the line`() = runTest {
        var now = 0L
        val capture = FakeCapture(onAdvance = { now += 10 })
        val recorder = DesktopVoiceRecorder(
            captureFactory = { capture },
            nowMs = { now },
            availabilityProbe = { true },
            scope = this,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )
        assertTrue(recorder.start(maxDurationMs = 60_000).isSuccess)
        recorder.cancel()
        assertTrue(capture.closed)
        assertEquals(null, recorder.stop().getOrNull())
    }
}
