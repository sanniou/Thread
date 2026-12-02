package ai.saniou.thread.domain.usecase.post

import ai.saniou.thread.domain.repository.ReportRepository
import ai.saniou.thread.domain.source.ReportHandle
import ai.saniou.thread.domain.source.ReportTarget

/** Non-admin report entry point; sources without report support fail with UnsupportedOperation. */
class PrepareReportUseCase(
    private val repository: ReportRepository,
) {
    suspend operator fun invoke(sourceId: String, target: ReportTarget): Result<ReportHandle> =
        repository.prepareReport(sourceId, target)
}
