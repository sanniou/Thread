package ai.saniou.thread.feature.desktop

import ai.saniou.thread.data.storage.getStorageDirectory
import ai.saniou.thread.feature.shell.WorkbenchNavTextStore
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * File slot for the desktop window placement.
 *
 * Lives next to the SQLite database in the app storage directory (`~/.thread` on
 * desktop), so it shares the existing platform file API instead of adding a
 * settings-table dependency: the window must be sized before the DI graph and
 * the database exist. The document is dp, not device pixels, so a density change
 * does not inflate the restored window.
 *
 * Reads are total: a missing, truncated or hand-edited file yields null and the
 * caller keeps the default 1280x820 centered window.
 */
class DesktopWindowStateStore(
    private val directory: File = desktopThreadStateDirectory(),
) {
    fun read(): DesktopWindowPlacement? = runCatching {
        readText(File(directory, WindowFileName))
    }.getOrNull()?.let(DesktopWindowGeometry::decode)

    fun write(placement: DesktopWindowPlacement) {
        writeTextAtomically(
            File(directory, WindowFileName),
            DesktopWindowGeometry.encode(placement),
        )
    }

    companion object {
        const val WindowFileName: String = "desktop-window-v2.json"
    }
}

/** File slot for the encoded workbench nav state (see `WorkbenchNavCodec`). */
class DesktopNavTextStore(
    private val directory: File = desktopThreadStateDirectory(),
) : WorkbenchNavTextStore {
    private val file: File get() = File(directory, NavFileName)

    override fun read(): String? = runCatching { readText(file) }.getOrNull()

    override fun write(encoded: String) = writeTextAtomically(file, encoded)

    companion object {
        const val NavFileName: String = "desktop-nav-v2.json"
    }
}

internal fun desktopThreadStateDirectory(): File = File(getStorageDirectory())

private fun readText(file: File): String? =
    if (file.isFile) file.readText(StandardCharsets.UTF_8) else null

/**
 * Write-then-rename so a crash mid-save cannot leave a half-written document
 * that the next launch would have to reject.
 */
internal fun writeTextAtomically(file: File, text: String) {
    file.parentFile?.mkdirs()
    val temp = File(file.parentFile, file.name + ".tmp")
    temp.writeText(text, StandardCharsets.UTF_8)
    try {
        Files.move(
            temp.toPath(),
            file.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    } catch (notAtomic: AtomicMoveNotSupportedException) {
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
