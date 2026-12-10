package ai.saniou.thread.feature.media.downloads

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The persisted queue document, exercised through the real store and a real temp file.
 *
 * This is the test the fake-store queue tests cannot give: it proves the `@Serializable`
 * document actually has a serializer (the composeApp serialization plugin is applied),
 * that `write` produces a file `read` can decode, and that a RUNNING row left by a crash
 * comes back as FAILED through the real round trip instead of spinning forever.
 */
class DesktopMediaDownloadStoreTest {

    private val directory: File = Files.createTempDirectory("thread-downloads-").toFile()

    @AfterTest
    fun cleanUp() {
        directory.deleteRecursively()
    }

    private val running = MediaDownloadJob(
        id = "1-running",
        url = "https://example.com/a.jpg",
        fileName = "a.jpg",
        state = MediaDownloadState.RUNNING,
        receivedBytes = 512,
        totalBytes = 1024,
        attempts = 1,
        createdAtMs = 1_700_000_000_000,
    )

    private val completed = MediaDownloadJob(
        id = "2-done",
        url = "https://example.com/b.jpg",
        fileName = "b.jpg",
        state = MediaDownloadState.COMPLETED,
        receivedBytes = 2048,
        totalBytes = 2048,
        savedPath = "/media/b.jpg",
        createdAtMs = 1_700_000_001_000,
    )

    @Test
    fun `write then read round-trips every persisted field`() {
        val store = DesktopMediaDownloadStore(directory)
        store.write(listOf(running, completed))

        val document = File(directory, "media-downloads-v1.json")
        assertTrue(document.isFile, "the store must really write its document")
        assertTrue(document.readText().contains("\"1-running\""), document.readText())

        val restored = DesktopMediaDownloadStore(directory).read()
        assertEquals(listOf(running, completed), restored)
    }

    @Test
    fun `restore turns an interrupted RUNNING row into a retryable FAILED row`() = runTest {
        DesktopMediaDownloadStore(directory).write(listOf(running, completed))

        // A second process reads the same file, as the next launch would.
        val store = DesktopMediaDownloadStore(directory)
        val queue = MediaDownloadQueue(store, NoTransport, this)
        queue.restore()

        val repaired = queue.jobs.value.first { it.id == running.id }
        assertEquals(MediaDownloadState.FAILED, repaired.state)
        assertTrue(repaired.error.orEmpty().isNotBlank())
        assertTrue(repaired.canRetry, "a repaired row must stay retryable")
        assertEquals(MediaDownloadState.COMPLETED, queue.jobs.value.first { it.id == completed.id }.state)

        // The repair is written back through the same real file, not just held in memory.
        assertEquals(repaired, DesktopMediaDownloadStore(directory).read().first { it.id == running.id })
    }

    @Test
    fun `a corrupt document reads as an empty queue instead of failing startup`() {
        File(directory, "media-downloads-v1.json").apply {
            parentFile?.mkdirs()
            writeText("{ not json")
        }
        assertEquals(emptyList(), DesktopMediaDownloadStore(directory).read())
    }

    /** `restore` never downloads, so the transport must not be reached in these tests. */
    private object NoTransport : MediaDownloadTransport {
        override suspend fun download(
            url: String,
            suggestedFileName: String,
            onProgress: (Long, Long?) -> Unit,
        ): Result<String> = Result.failure(IllegalStateException("restore must not download"))
    }
}
