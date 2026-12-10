package ai.saniou.thread.feature.media.downloads

import ai.saniou.thread.data.storage.getStorageDirectory
import ai.saniou.thread.feature.desktop.writeTextAtomically
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One persisted queue document; the version makes a future migration explicit. */
@Serializable
internal data class MediaDownloadDocument(
    val version: Int = 1,
    val jobs: List<MediaDownloadJob> = emptyList(),
)

/**
 * JSON slot next to the SQLight database, like the window/nav documents.
 *
 * Reads are total: a missing, truncated or hand-edited file yields an empty queue rather
 * than preventing startup. Writes use the shared atomic write-then-rename helper, so a
 * crash cannot leave a half document the next launch would reject.
 */
class DesktopMediaDownloadStore(
    private val directory: File = File(getStorageDirectory()),
    private val fileName: String = "media-downloads-v1.json",
) : MediaDownloadStore {
    private val file: File get() = File(directory, fileName)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override fun read(): List<MediaDownloadJob> = runCatching {
        if (!file.isFile) return emptyList()
        json.decodeFromString<MediaDownloadDocument>(file.readText()).jobs
    }.getOrDefault(emptyList())

    override fun write(jobs: List<MediaDownloadJob>) {
        writeTextAtomically(file, json.encodeToString(MediaDownloadDocument(jobs = jobs)))
    }
}

/** The directory completed downloads live in; the library entry opens files from here. */
fun desktopMediaLibraryDirectory(
    root: File = File(getStorageDirectory()),
): File = File(root, "media")
