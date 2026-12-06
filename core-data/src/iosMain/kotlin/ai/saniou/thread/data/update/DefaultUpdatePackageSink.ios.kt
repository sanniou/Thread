package ai.saniou.thread.data.update

import ai.saniou.thread.domain.model.update.UpdatePackageSink

/** iOS cannot install a downloaded bundle; the download action is not offered. */
actual fun defaultUpdatePackageSink(): UpdatePackageSink = NoInstallUpdateSink
