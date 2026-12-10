package ai.saniou.thread.feature.media.downloads

import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Queue tests use a fake store/transport: persistence is the full snapshot, a retry
 * re-runs a failed job, and an interrupted RUNNING row is repaired instead of spinning.
 */
class MediaDownloadQueueTest {

    private class FakeStore(initial: List<MediaDownloadJob> = emptyList()) : MediaDownloadStore {
        var saved: List<MediaDownloadJob> = initial
        var writes = 0

        override fun read(): List<MediaDownloadJob> = saved

        override fun write(jobs: List<MediaDownloadJob>) {
            writes++
            saved = jobs
        }
    }

    private class FakeTransport : MediaDownloadTransport {
        val results = ArrayDeque<Result<String>>()
        var progressCalls = 0

        override suspend fun download(
            url: String,
            suggestedFileName: String,
            onProgress: (Long, Long?) -> Unit,
        ): Result<String> {
            onProgress(512, 1024)
            progressCalls++
            return results.removeFirst()
        }
    }

    @Test
    fun `restore repairs an interrupted row and keeps completed rows`() = runTest {
        val store = FakeStore(
            listOf(
                MediaDownloadJob(
                    id = "running",
                    url = "https://example.com/a.jpg",
                    fileName = "a.jpg",
                    state = MediaDownloadState.RUNNING,
                    attempts = 1,
                ),
                MediaDownloadJob(
                    id = "done",
                    url = "https://example.com/b.jpg",
                    fileName = "b.jpg",
                    state = MediaDownloadState.COMPLETED,
                    savedPath = "/tmp/b.jpg",
                ),
            ),
        )
        val queue = MediaDownloadQueue(store, FakeTransport(), this)
        queue.restore()
        val restored = queue.jobs.value
        assertEquals(MediaDownloadState.FAILED, restored.first { it.id == "running" }.state)
        assertEquals(MediaDownloadState.COMPLETED, restored.first { it.id == "done" }.state)
        assertEquals(restored, store.saved)
    }

    @Test
    fun `enqueue records real progress and persists the completed path`() = runTest {
        val store = FakeStore()
        val transport = FakeTransport().apply { results.addLast(Result.success("/media/c.jpg")) }
        val queue = MediaDownloadQueue(store, transport, this) { 100L }
        queue.restore()
        val job = queue.enqueue("https://example.com/c.jpg", "c.jpg").getOrThrow()
        advanceUntilIdle()
        val done = assertNotNull(queue.jobs.value.firstOrNull { it.id == job.id })
        assertEquals(MediaDownloadState.COMPLETED, done.state)
        assertEquals("/media/c.jpg", done.savedPath)
        assertEquals(1024L, done.totalBytes)
        assertEquals(1024L, done.receivedBytes)
        assertEquals(1, transport.progressCalls)
        assertEquals(done, store.saved.first { it.id == job.id })
    }

    @Test
    fun `failed job retries with a new attempt and can finish`() = runTest {
        val store = FakeStore()
        val transport = FakeTransport().apply {
            results.addLast(Result.failure(IllegalStateException("连接被重置")))
            results.addLast(Result.success("/media/d.jpg"))
        }
        val queue = MediaDownloadQueue(store, transport, this) { 200L }
        queue.restore()
        val job = queue.enqueue("https://example.com/d.jpg", "d.jpg").getOrThrow()
        advanceUntilIdle()
        val failed = queue.jobs.value.first { it.id == job.id }
        assertEquals(MediaDownloadState.FAILED, failed.state)
        assertEquals("连接被重置", failed.error)
        assertTrue(failed.canRetry)

        queue.retry(job.id)
        advanceUntilIdle()
        val done = queue.jobs.value.first { it.id == job.id }
        assertEquals(MediaDownloadState.COMPLETED, done.state)
        assertEquals(2, done.attempts)
        assertEquals("/media/d.jpg", done.savedPath)
    }

    @Test
    fun `non http url is refused before a job exists`() = runTest {
        val queue = MediaDownloadQueue(FakeStore(), FakeTransport(), this)
        assertTrue(queue.enqueue("file:///etc/passwd").isFailure)
        assertTrue(queue.jobs.value.isEmpty())
    }
}
