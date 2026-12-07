package ai.saniou.thread.v2.readlater

import ai.saniou.thread.data.storage.getStorageDirectory
import java.io.File

/**
 * Desktop store: one tiny text file inside the app's own storage directory
 * (`~/.thread/` on every OS), so the placement survives an app restart.
 *
 * A missing or unreadable file is "no placement yet", never an error: a fresh install
 * must open with the default bubble, not a warning. The write is best-effort for the
 * same reason — losing a bubble offset is not worth surfacing to the reader.
 */
class FileReadLaterBubblePlacementStoreV2(
    private val file: File = File(getStorageDirectory(), READ_LATER_BUBBLE_FILE_NAME_V2),
) : ReadLaterBubblePlacementStoreV2 {

    override fun read(): ReadLaterBubblePlacementV2 = runCatching {
        val parts = file.readText().trim().split(',')
        ReadLaterBubblePlacementV2(
            xTravel = parts[0].toFloat(),
            yTravel = parts[1].toFloat(),
        )
    }.getOrDefault(ReadLaterBubblePlacementV2.Default)

    override fun write(placement: ReadLaterBubblePlacementV2) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText("${placement.xTravel},${placement.yTravel}")
        }
    }
}

internal const val READ_LATER_BUBBLE_FILE_NAME_V2 = "read-later-bubble-v2.txt"

actual fun defaultReadLaterBubblePlacementStoreV2(): ReadLaterBubblePlacementStoreV2 =
    FileReadLaterBubblePlacementStoreV2()
