package ai.saniou.thread.v2.settings

import java.io.File
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The desktop storage probe against real files in a temp directory.
 *
 * What is asserted here is the part the section depends on: the database number
 * includes the WAL sidecar, the cache number is the sum of real files, clearing
 * removes the files (not the cache root) and reports the measured delta — and a
 * second measurement afterwards really reads the smaller number.
 */
class DesktopThreadStoragePortV2Test {

    @Test
    fun snapshotSumsTheDatabaseSidecarsAndCacheFiles() = runTest {
        val root = kotlin.io.path.createTempDirectory("thread-storage").toFile()
        try {
            val db = File(root, "db").apply { mkdirs() }
            File(db, "nmb.db").writeBytes(ByteArray(100))
            File(db, "nmb.db-wal").writeBytes(ByteArray(40))
            File(db, "nmb.db-shm").writeBytes(ByteArray(10))
            val cache = File(root, "cache").apply { mkdirs() }
            File(cache, "a.0").writeBytes(ByteArray(300))
            File(cache, "nested").mkdirs()
            File(File(cache, "nested"), "b.0").writeBytes(ByteArray(200))

            val port = DesktopThreadStoragePortV2(
                databaseDirectory = db,
                imageCacheDirectory = cache,
            )
            val snapshot = port.snapshot()

            assertEquals(150L, snapshot.databaseBytes)
            assertEquals(500L, snapshot.imageCacheBytes)
            assertEquals(db.absolutePath, snapshot.databasePath)
            assertEquals(cache.absolutePath, snapshot.imageCachePath)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun clearDeletesTheCacheContentsAndReportsTheFreedBytes() = runTest {
        val root = kotlin.io.path.createTempDirectory("thread-cache").toFile()
        try {
            val cache = File(root, "SketchImageLoader").apply { mkdirs() }
            File(cache, "one").writeBytes(ByteArray(256))
            File(cache, "two").writeBytes(ByteArray(128))

            val port = DesktopThreadStoragePortV2(
                databaseDirectory = File(root, "db"),
                imageCacheDirectory = cache,
            )
            assertEquals(384L, port.snapshot().imageCacheBytes)

            assertEquals(384L, port.clearImageCache())
            assertEquals(0L, port.snapshot().imageCacheBytes)
            // The root survives so the loader keeps a directory to write into.
            assertTrue(cache.isDirectory)
            assertEquals(0, cache.listFiles()?.size ?: 0)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun missingDirectoriesMeasureZero() = runTest {
        val root = kotlin.io.path.createTempDirectory("thread-empty").toFile()
        try {
            val port = DesktopThreadStoragePortV2(
                databaseDirectory = File(root, "db"),
                imageCacheDirectory = File(root, "absent-cache"),
            )
            val snapshot = port.snapshot()
            // A database that does not exist yet is 0 bytes on disk, not "unknown".
            assertEquals(0L, snapshot.databaseBytes)
            assertEquals(0L, snapshot.imageCacheBytes)
            assertEquals(0L, port.clearImageCache())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun cacheRootFollowsThePlatformCacheConventions() {
        val home = File("/home/reader")
        assertEquals(
            File("/home/reader/.cache/SketchImageLoader"),
            sketchImageCacheDirectoryV2(
                homeDirectory = home,
                osName = "Linux",
                environment = emptyMap(),
            ),
        )
        assertEquals(
            File("/var/cache/reader/SketchImageLoader"),
            sketchImageCacheDirectoryV2(
                homeDirectory = home,
                osName = "Linux",
                environment = mapOf("XDG_CACHE_HOME" to "/var/cache/reader"),
            ),
        )
        assertEquals(
            File("/home/reader/Library/Caches/SketchImageLoader"),
            sketchImageCacheDirectoryV2(
                homeDirectory = home,
                osName = "Mac OS X",
                environment = emptyMap(),
            ),
        )
        assertEquals(
            File("/tmp/local/SketchImageLoader"),
            sketchImageCacheDirectoryV2(
                homeDirectory = home,
                osName = "Windows 11",
                environment = mapOf("LOCALAPPDATA" to "/tmp/local"),
            ),
        )
    }
}
