package ai.saniou.thread.data.update

import ai.saniou.thread.domain.model.update.UpdatePackageSink
import ai.saniou.thread.domain.model.update.UpdatePackageWriter
import java.io.File
import java.io.FileOutputStream

/**
 * Desktop package sink: downloads land in the app cache directory.
 *
 * The directory is created on first use rather than at construction, because the graph is
 * built before the app storage directory is guaranteed to exist and a missing directory must
 * not break app startup.
 */
class DesktopUpdatePackageSink(
    private val directoryProvider: () -> String = {
        ai.saniou.thread.data.storage.getStorageDirectory() + "/updates"
    },
) : UpdatePackageSink {

    override fun directory(): String = directoryProvider().also { path ->
        File(path).mkdirs()
    }

    override fun open(path: String): UpdatePackageWriter {
        File(path).parentFile?.mkdirs()
        val stream = FileOutputStream(path, false)
        return object : UpdatePackageWriter {
            override fun write(bytes: ByteArray, length: Int) = stream.write(bytes, 0, length)

            override fun close() = stream.close()
        }
    }

    override fun commit(temporaryPath: String, finalPath: String) {
        val temporary = File(temporaryPath)
        val target = File(finalPath)
        if (target.exists()) target.delete()
        if (!temporary.renameTo(target)) {
            // A cross-device rename fails; copying is the honest fallback.
            temporary.copyTo(target, overwrite = true)
            temporary.delete()
        }
    }

    override fun delete(path: String) {
        runCatching { File(path).delete() }
    }

    override fun clear() {
        val directory = File(directoryProvider())
        directory.listFiles()
            ?.filter { it.isFile && (it.name.startsWith("thread-") || it.name.endsWith(".part")) }
            ?.forEach { runCatching { it.delete() } }
    }
}
