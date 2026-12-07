package ai.saniou.thread.v2.compose

import ai.saniou.thread.domain.model.forum.PollChartType
import ai.saniou.thread.domain.model.forum.PostPollDraft

/**
 * Poll builder reducers: add/remove, option editing, capability gating and validation.
 * Split from [ComposeReducerV2] so the composer form reducer stays focused on source,
 * channel, draft and submit; the poll rules stay testable in one place.
 */
internal object ComposePollReducerV2 {

    fun toggle(state: ComposeStateV2): ComposeReductionV2 {
        if (state.submitting) return state.reduction()
        if (state.poll == null && !state.supportsPollCreation) return state.reduction()
        val next = state.copy(
            poll = if (state.poll == null) ComposePollV2() else null,
            validation = state.validation.copy(poll = null),
            error = null,
            draftError = null,
        )
        return next.copy(draftStatus = next.draftStatusAfterEdit())
            .reduction(next.persistEffects())
    }

    fun questionChanged(state: ComposeStateV2, question: String): ComposeReductionV2 =
        edit(state) { poll -> poll.copy(question = question) }

    fun optionChanged(
        state: ComposeStateV2,
        event: ComposeEventV2.PollOptionChanged,
    ): ComposeReductionV2 = edit(state) { poll ->
        if (event.index !in poll.options.indices) return@edit poll
        poll.copy(
            options = poll.options.toMutableList().apply { set(event.index, event.text) },
        )
    }

    fun optionAdded(state: ComposeStateV2): ComposeReductionV2 = edit(state) { poll ->
        if (!poll.canAddOption) poll else poll.copy(options = poll.options + "")
    }

    fun optionRemoved(state: ComposeStateV2, index: Int): ComposeReductionV2 = edit(state) { poll ->
        if (!poll.canRemoveOption || index !in poll.options.indices) {
            poll
        } else {
            poll.copy(options = poll.options.toMutableList().apply { removeAt(index) })
        }
    }

    /**
     * Switching to single-choice clears `min`/`max`: the server ignores them there, and
     * keeping stale values would re-apply them when the reader switches back.
     */
    fun multipleChoiceChanged(state: ComposeStateV2, multiple: Boolean): ComposeReductionV2 =
        edit(state) { poll ->
            if (multiple) {
                poll.copy(multiple = true)
            } else {
                poll.copy(multiple = false, minSelections = null, maxSelections = null)
            }
        }

    fun minChanged(state: ComposeStateV2, min: Int?): ComposeReductionV2 = edit(state) { poll ->
        if (!poll.multiple) poll else poll.copy(minSelections = min)
    }

    fun maxChanged(state: ComposeStateV2, max: Int?): ComposeReductionV2 = edit(state) { poll ->
        if (!poll.multiple) poll else poll.copy(maxSelections = max)
    }

    fun chartChanged(state: ComposeStateV2, chart: PollChartType): ComposeReductionV2 =
        edit(state) { poll -> poll.copy(chartType = chart) }

    fun durationChanged(state: ComposeStateV2, days: Int?): ComposeReductionV2 =
        edit(state) { poll -> poll.copy(durationDays = days) }

    /** First structural error, or null when the poll can be submitted. */
    fun validate(poll: ComposePollV2?, supportsPollCreation: Boolean): String? {
        if (poll == null) return null
        if (!supportsPollCreation) return "该来源不支持创建投票"
        val draft = poll.toDraft()
        return when {
            draft.question.isBlank() -> "请输入投票问题"
            draft.options.size < PostPollDraft.MIN_OPTIONS ->
                "至少需要 ${PostPollDraft.MIN_OPTIONS} 个选项"

            draft.options.size > PostPollDraft.MAX_OPTIONS ->
                "最多 ${PostPollDraft.MAX_OPTIONS} 个选项"

            draft.options.any(String::isBlank) -> "选项不能为空"
            draft.options.distinct().size != draft.options.size -> "选项不能重复"
            draft.durationDays != null &&
                draft.durationDays !in PostPollDraft.MIN_DURATION_DAYS..PostPollDraft.MAX_DURATION_DAYS ->
                "投票天数需在 ${PostPollDraft.MIN_DURATION_DAYS}–${PostPollDraft.MAX_DURATION_DAYS} 天之间"

            !draft.validSelectionRange -> "最少/最多选择数不合法"

            else -> null
        }
    }

    private fun edit(
        state: ComposeStateV2,
        transform: (ComposePollV2) -> ComposePollV2,
    ): ComposeReductionV2 {
        val poll = state.poll ?: return state.reduction()
        val next = state.copy(
            poll = transform(poll),
            error = null,
            draftError = null,
            validation = state.validation.copy(poll = null),
        )
        return next.copy(draftStatus = next.draftStatusAfterEdit())
            .reduction(next.persistEffects())
    }
}
