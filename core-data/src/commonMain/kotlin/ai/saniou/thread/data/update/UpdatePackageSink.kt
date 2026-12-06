package ai.saniou.thread.data.update

import ai.saniou.thread.domain.model.update.UpdatePackageSink

/**
 * The platform's package sink.
 *
 * Desktop writes into the app storage directory and hands the file to the OS installer.
 * Platforms that cannot install a downloaded package return a sink whose `directory()` is
 * `null`, so the update sheet hides the download action instead of transferring a file it
 * cannot use.
 */
expect fun defaultUpdatePackageSink(): UpdatePackageSink

/** Sink for platforms where an in-app download cannot lead to an install. */
internal object NoInstallUpdateSink : UpdatePackageSink {
    override fun directory(): String? = null
    override fun open(path: String): ai.saniou.thread.domain.model.update.UpdatePackageWriter =
        error("no install path on this platform")
    override fun commit(temporaryPath: String, finalPath: String) = Unit
    override fun delete(path: String) = Unit
    override fun clear() = Unit
}
