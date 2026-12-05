package ai.saniou.thread.v2.settings

import ai.saniou.coreui.platform.UserDataFileService
import ai.saniou.coreui.v2.platform.ThreadStoragePortV2
import ai.saniou.coreui.v2.platform.ThreadStorageSnapshotV2
import ai.saniou.thread.data.storage.getStorageDirectory
import ai.saniou.thread.platform.DesktopUserDataFileService
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Desktop storage probe: the SQLDelight database files plus the image loader's cache
 * directory, both measured on disk and deleted for real.
 *
 * Why these exact locations: `getStorageDirectory()` is the same directory
 * `DriverFactory.desktop` opens the database in, and `SketchImageLoader` is the
 * name Sketch 4.7's `AppDirs` uses for its disk cache (result + download caches),
 * so clearing it is the same bytes the loader wrote.
 */
class DesktopThreadStoragePortV2(
    private val databaseDirectory: File = File(getStorageDirectory()),
    private val databaseFileName: String = DESKTOP_DATABASE_FILE_NAME_V2,
    private val imageCacheDirectory: File = sketchImageCacheDirectoryV2(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ThreadStoragePortV2 {

    override suspend fun snapshot(): ThreadStorageSnapshotV2 = withContext(ioDispatcher) {
        ThreadStorageSnapshotV2(
            databaseBytes = databaseBytes(),
            imageCacheBytes = directoryBytes(imageCacheDirectory),
            databasePath = databaseDirectory.absolutePath,
            imageCachePath = imageCacheDirectory.absolutePath,
        )
    }

    override suspend fun clearImageCache(): Long = withContext(ioDispatcher) {
        val before = directoryBytes(imageCacheDirectory) ?: 0L
        // Keep the cache root: Sketch expects its cache directory to exist. Only the
        // downloaded image files and result entries are removed.
        imageCacheDirectory.listFiles()?.forEach { child -> child.deleteRecursively() }
        val after = directoryBytes(imageCacheDirectory) ?: 0L
        (before - after).coerceAtLeast(0L)
    }

    /**
     * The database and its WAL/SHM sidecars: those bytes are the live database
     * footprint, and the main file alone under-reports an active WAL.
     */
    private fun databaseBytes(): Long {
        val base = File(databaseDirectory, databaseFileName)
        return listOf(base, File("${base.path}-wal"), File("${base.path}-shm"))
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    private fun directoryBytes(directory: File): Long? {
        if (!directory.exists()) return 0L
        if (!directory.isDirectory) return null
        return directory.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }
}

/** Mirrors `DATABADE_FILE_NAME` in core-data's DriverFactory (see the drift test). */
internal const val DESKTOP_DATABASE_FILE_NAME_V2 = "nmb.db"

/**
 * Sketch's disk-cache root for the "SketchImageLoader" app name, resolved with the
 * same rules as `com.github.panpf.sketch.util.AppDirs` (XDG_CACHE_HOME on Linux,
 * ~/Library/Caches on macOS, %LOCALAPPDATA% on Windows).
 */
internal fun sketchImageCacheDirectoryV2(
    homeDirectory: File = File(System.getProperty("user.home")),
    osName: String = System.getProperty("os.name").orEmpty(),
    environment: Map<String, String> = System.getenv(),
): File {
    val os = osName.lowercase()
    val cacheRoot = when {
        os.contains("mac") || os.contains("darwin") ->
            File(homeDirectory, "Library/Caches")

        os.contains("win") ->
            environment["LOCALAPPDATA"]?.takeIf(String::isNotBlank)?.let(::File)
                ?: File(homeDirectory, "AppData/Local")

        else -> environment["XDG_CACHE_HOME"]?.takeIf(String::isNotBlank)?.let(::File)
            ?: File(homeDirectory, ".cache")
    }
    return File(cacheRoot, SKETCH_CACHE_APP_NAME)
}

internal const val SKETCH_CACHE_APP_NAME = "SketchImageLoader"

actual fun platformThreadStoragePortV2(): ThreadStoragePortV2? = DesktopThreadStoragePortV2()

actual fun platformSettingsFileServiceV2(): UserDataFileService? = DesktopUserDataFileService()
