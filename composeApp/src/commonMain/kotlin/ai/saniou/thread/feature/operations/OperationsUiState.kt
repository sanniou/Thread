package ai.saniou.thread.feature.operations

import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.operations.SourceHealth

/**
 * The single immutable UI state of the Operations screen.
 *
 * [visibleSources] is a display-only projection, so the screen does not own filter logic.
 */
data class OperationsUiState(
    val snapshot: OperationsSnapshot = OperationsSnapshot(),
    val filter: OperationsContract.Filter = OperationsContract.Filter.ALL,
    val workingSourceIds: Set<String> = emptySet(),
    val message: String? = null,
    val diagnosticPayload: String? = null,
    val isExportingDiagnostic: Boolean = false,
) {
    val visibleSources: List<SourceHealth> get() = snapshot.sources.filter { filter.accepts(it) }
}
