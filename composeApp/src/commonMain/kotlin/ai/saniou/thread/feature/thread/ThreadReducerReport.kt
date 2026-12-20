package ai.saniou.thread.feature.thread

/**
 * 举报 flow: open the reason picker, load the server's own flag reasons, submit the chosen one.
 *
 * The reducer owns the whole flow so a failed submit keeps the reader's reason and message in
 * the sheet instead of closing it and leaving only a toast. A source with no server reason list
 * (Tieba opens the official report page) still submits: [ThreadReportState.reasons] is empty,
 * [ThreadReportState.requiresReason] is false, and the connector picks the path itself.
 */
internal object ThreadReducerReport {

    fun reduce(state: ThreadState, event: ThreadEvent): ThreadReduction = when (event) {
        is ThreadEvent.ReportPost -> onOpen(state, event.postId)
        is ThreadEvent.ReportReasonsLoaded -> onReasonsLoaded(state, event)
        is ThreadEvent.SubmitReport -> onSubmit(state, event)
        is ThreadEvent.ReportSettled -> onSettled(state)
        is ThreadEvent.ReportFailed -> onFailed(state, event.message)
        ThreadEvent.DismissReport -> onDismiss(state)
        else -> state.reduction()
    }

    private fun onOpen(state: ThreadState, postId: String): ThreadReduction {
        if (!state.dialect.supportsReport) return state.reduction()
        val post = state.post(postId)
        val nested = if (post == null) state.nestedReply(postId) else null
        if (post == null && nested == null) return state.reduction()
        if (post != null && !post.canReport) return state.reduction()
        val authorLine = if (post != null) {
            "${post.authorName} · ${state.identityLabel(post) ?: "楼主"}"
        } else {
            "${nested?.authorName.orEmpty()} · 楼中楼"
        }
        return state.copy(
            menuPostId = null,
            report = ThreadReportState(
                postId = postId,
                authorLine = authorLine,
                loading = true,
            ),
        ).reduction(ThreadEffect.LoadReportReasons(postId))
    }

    private fun onReasonsLoaded(
        state: ThreadState,
        event: ThreadEvent.ReportReasonsLoaded,
    ): ThreadReduction {
        val report = state.report
        // A late answer must not repopulate a picker the reader already closed.
        if (report.postId != event.postId) return state.reduction()
        return state.copy(
            report = report.copy(
                reasons = event.reasons,
                loading = false,
                error = event.failure,
            ),
        ).reduction()
    }

    private fun onSubmit(
        state: ThreadState,
        event: ThreadEvent.SubmitReport,
    ): ThreadReduction {
        val report = state.report
        if (!report.open || report.postId != event.postId) return state.reduction()
        if (report.submitting || report.loading) return state.reduction()
        if (report.requiresReason && event.reasonId == null) {
            return state.copy(
                report = report.copy(error = "请选择举报理由"),
            ).reduction()
        }
        val selected = report.reasons.firstOrNull { it.id == event.reasonId }
        val message = event.message.trim()
        if (selected?.requiresMessage == true && message.isEmpty()) {
            return state.copy(
                report = report.copy(error = "该理由需要补充说明"),
            ).reduction()
        }
        return state.copy(
            report = report.copy(submitting = true, error = null),
        ).reduction(
            ThreadEffect.SubmitReportPost(
                postId = event.postId,
                reasonId = event.reasonId,
                message = message.takeIf { it.isNotEmpty() },
            ),
        )
    }

    private fun onSettled(state: ThreadState): ThreadReduction =
        state.copy(report = ThreadReportState()).reduction()

    private fun onFailed(state: ThreadState, message: String?): ThreadReduction {
        val report = state.report
        if (!report.open) return state.reduction()
        return state.copy(
            report = report.copy(
                submitting = false,
                error = message ?: "举报失败",
            ),
        ).reduction()
    }

    private fun onDismiss(state: ThreadState): ThreadReduction {
        if (state.report.submitting) return state.reduction()
        return state.copy(report = ThreadReportState()).reduction()
    }
}
