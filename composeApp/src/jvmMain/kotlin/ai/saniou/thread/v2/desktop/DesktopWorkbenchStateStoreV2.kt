package ai.saniou.thread.v2.desktop

import ai.saniou.thread.data.storage.getStorageDirectory
import ai.saniou.thread.v2.shell.WorkbenchNavTextStoreV2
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
class DesktopWindowStateStoreV2(
    private val directory: File = desktopThreadStateDirectoryV2(),
) {
    fun read(): DesktopWindowPlacementV2? = runCatching {
        readTextV2(File(directory, WindowFileName))
    }.getOrNull()?.let(DesktopWindowGeometryV2::decode)

    fun write(placement: DesktopWindowPlacementV2) {
        writeTextAtomicallyV2(
            File(directory, WindowFileName),
            DesktopWindowGeometryV2.encode(placement),
        )
    }

    companion object {
        const val WindowFileName: String = "desktop-window-v2.json"
    }
}

/** File slot for the encoded workbench nav state (see `WorkbenchNavCodecV2`). */
class DesktopNavTextStoreV2(
    private val directory: File = desktopThreadStateDirectoryV2(),
) : WorkbenchNavTextStoreV2 {
    private val file: File get() = File(directory, NavFileName)

    override fun read(): String? = runCatching { readTextV2(file) }.getOrNull()

    override fun write(encoded: String) = writeTextAtomicallyV2(file, encoded)

    companion object {
        const val NavFileName: String = "desktop-nav-v2.json"
    }
}

internal fun desktopThreadStateDirectoryV2(): File = File(getStorageDirectory())

private fun readTextV2(file: File): String? =
    if (file.isFile) file.readText(StandardCharsets.UTF_8) else null

/**
 * Write-then-rename so a crash mid-save cannot leave a half-written document
 * that the next launch would have to reject.
 */
internal fun writeTextAtomicallyV2(file: File, text: String) {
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
