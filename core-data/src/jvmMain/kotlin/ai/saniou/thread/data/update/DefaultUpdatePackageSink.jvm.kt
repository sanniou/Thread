package ai.saniou.thread.data.update

import ai.saniou.thread.domain.model.update.UpdatePackageSink

actual fun defaultUpdatePackageSink(): UpdatePackageSink = DesktopUpdatePackageSink()
