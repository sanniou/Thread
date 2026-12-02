package ai.saniou.reader.workflow.reader

import org.jetbrains.compose.resources.getString
import thread.feature_reader.generated.resources.Res
import thread.feature_reader.generated.resources.export_failed
import thread.feature_reader.generated.resources.import_failed

/**
 * Production copy for [ReaderTransferMessages].
 *
 * Kept outside the holders so they stay free of Compose resources and can be tested with a
 * plain fake.
 */
internal fun readerTransferMessages(): ReaderTransferMessages = ReaderTransferMessages(
    exportFailed = { getString(Res.string.export_failed) },
    importFailed = { getString(Res.string.import_failed) },
)
