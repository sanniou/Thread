package ai.saniou.thread.domain.model.update

/**
 * Writes a downloaded package somewhere the platform can install it from.
 *
 * A seam, not a helper: the domain and data layers are multiplatform, and "a file on disk" is
 * a platform fact. The JVM implementation writes to the app cache directory; a platform with
 * no package installer (iOS) simply is not given one, so the download action is not offered
 * instead of failing after a 100 MB transfer.
 */
interface UpdatePackageSink {
    /** Directory the download is written to, or `null` when this platform cannot install. */
    fun directory(): String?

    /** Opens [path] for writing, replacing anything already there. */
    fun open(path: String): UpdatePackageWriter

    /** Moves a finished temporary file onto its final name. */
    fun commit(temporaryPath: String, finalPath: String)

    /** Removes a partial or stale package; must not throw when the file is already gone. */
    fun delete(path: String)

    /** Removes packages left by earlier downloads. */
    fun clear()
}

/**
 * Streaming writer for one package.
 *
 * Streaming, not a single `ByteArray`, because a release package is tens of megabytes: holding
 * it in memory to write it once is how a download becomes an out-of-memory crash.
 */
interface UpdatePackageWriter {
    fun write(bytes: ByteArray, length: Int)

    fun close()
}
