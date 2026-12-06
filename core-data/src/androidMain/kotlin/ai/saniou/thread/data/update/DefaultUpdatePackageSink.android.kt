package ai.saniou.thread.data.update

import ai.saniou.thread.domain.model.update.UpdatePackageSink

/** No verified install path yet; the sheet hides the download action instead of faking one. */
actual fun defaultUpdatePackageSink(): UpdatePackageSink = NoInstallUpdateSink
