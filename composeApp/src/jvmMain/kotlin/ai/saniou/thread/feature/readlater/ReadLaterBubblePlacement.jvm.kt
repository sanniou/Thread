package ai.saniou.thread.feature.readlater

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
class FileReadLaterBubblePlacementStore(
    private val file: File = File(getStorageDirectory(), READ_LATER_BUBBLE_FILE_NAME),
) : ReadLaterBubblePlacementStore {

    override fun read(): ReadLaterBubblePlacement = runCatching {
        val parts = file.readText().trim().split(',')
        ReadLaterBubblePlacement(
            xTravel = parts[0].toFloat(),
            yTravel = parts[1].toFloat(),
        )
    }.getOrDefault(ReadLaterBubblePlacement.Default)

    override fun write(placement: ReadLaterBubblePlacement) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText("${placement.xTravel},${placement.yTravel}")
        }
    }
}

internal const val READ_LATER_BUBBLE_FILE_NAME = "read-later-bubble-v2.txt"

actual fun defaultReadLaterBubblePlacementStore(): ReadLaterBubblePlacementStore =
    FileReadLaterBubblePlacementStore()
