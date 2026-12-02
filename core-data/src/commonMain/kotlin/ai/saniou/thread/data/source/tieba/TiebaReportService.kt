package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.domain.source.ReportTarget
import ai.saniou.thread.data.source.tieba.model.CheckReportBean
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.domain.source.ReportConnector
import ai.saniou.thread.domain.source.ReportHandle

/**
 * Non-admin reporting through `c/f/ueg/checkjubao`.
 *
 * The endpoint does not accept a reason: it validates the post and returns the
 * official report page URL (`data.url`), where the reason is chosen and submitted.
 * Thread therefore asks for a reason locally (to set expectations) and hands the
 * user to that page; [ReportTarget.reasonId] is intentionally not sent.
 */
class TiebaReportService(
    private val officialApi: OfficialTiebaApi,
    private val parameterProvider: TiebaParameterProvider,
) : ReportConnector {
    override val sourceId: String = TiebaMapper.SOURCE_ID

    override suspend fun prepareReport(target: ReportTarget): Result<ReportHandle> = runCatching {
        val request = buildTiebaReportRequest(target)
        val response = officialApi.checkReport(
            category = request.category,
            reportParam = request.params,
            stoken = parameterProvider.getSToken().takeIf(String::isNotBlank),
        )
        response.ensureOk()
        val url = response.data.url.takeIf(String::isNotBlank)
            ?: throw IllegalStateException("贴吧未返回举报页面地址")
        ReportHandle(url = url)
    }
}

/** One checkjubao request: category plus the post-id field map. */
internal data class TiebaReportRequest(
    val category: String,
    val params: Map<String, String>,
)

/** checkjubao category for a post/floor (TiebaLite always uses 1). */
internal const val TIEBA_REPORT_CATEGORY_POST = "1"

internal fun buildTiebaReportRequest(target: ReportTarget): TiebaReportRequest {
    val postId = target.postId.takeIf(String::isNotBlank)
        ?: target.topicId.takeIf(String::isNotBlank)
        ?: throw IllegalArgumentException("举报需要帖子或回复 ID")
    return TiebaReportRequest(
        category = TIEBA_REPORT_CATEGORY_POST,
        params = mapOf("pid" to postId),
    )
}

internal fun CheckReportBean.ensureOk() {
    val code = errorCode ?: 0
    if (code != 0) {
        throw IllegalStateException(
            errorMsg?.takeIf { it.isNotBlank() } ?: "贴吧举报失败 ($code)",
        )
    }
}
