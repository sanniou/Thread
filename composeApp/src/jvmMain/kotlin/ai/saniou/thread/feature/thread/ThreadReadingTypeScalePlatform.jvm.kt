package ai.saniou.thread.feature.thread

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Desktop reading-size file: `~/.thread/reading-type-scale.txt`.
 *
 * Same shape as the composer phrase file: a plain value in its own file, written through a
 * temp file + atomic move so a crash mid-write cannot truncate the previous value. The store
 * above swallows IO errors and falls back to 100%, so a missing home directory only means
 * "this session's size is not remembered".
 */
internal actual fun platformThreadReadingTypeScaleFile(): ThreadReadingTypeScaleFile? {
    val home = System.getProperty("user.home") ?: return null
    return DesktopThreadReadingTypeScaleFile(File(File(home, ".thread"), "reading-type-scale.txt"))
}

internal class DesktopThreadReadingTypeScaleFile(
    private val file: File,
) : ThreadReadingTypeScaleFile {
    override fun read(): String? = if (file.isFile) file.readText() else null

    override fun write(text: String) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(text)
        Files.move(
            temp.toPath(),
            file.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    }
}
