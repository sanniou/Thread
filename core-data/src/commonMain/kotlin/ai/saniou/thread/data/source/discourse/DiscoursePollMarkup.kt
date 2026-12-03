package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.domain.model.forum.PostPollDraft
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * Renders a [PostPollDraft] as the Discourse poll Markdown block.
 *
 * Discourse stores polls as a Markdown extension inside the post `raw`:
 *
 * ```
 * [poll type=regular results=always public=true chartType=bar close=2026-01-01T00:00:00Z]
 * # Question
 * * Option A
 * * Option B
 * [/poll]
 * ```
 *
 * `type=multiple` is the only structural switch; `close` is omitted for a poll that
 * never expires. [now] is injected so the rendered close date is deterministic in
 * tests instead of depending on the wall clock.
 */
internal object DiscoursePollMarkup {

    fun render(poll: PostPollDraft, now: Instant): String {
        require(poll.isValid) { "投票内容不完整：需要问题与 2–20 个不重复的选项" }
        val options = poll.normalizedOptions
        val attributes = buildList {
            add("type=${if (poll.multiple) "multiple" else "regular"}")
            add("results=always")
            add("public=true")
            add("chartType=bar")
            poll.durationDays?.let { days -> add("close=${(now + days.days)}") }
        }
        return buildString {
            append("[poll ")
            append(attributes.joinToString(" "))
            append("]\n")
            append("# ")
            append(poll.question.singleLine())
            append('\n')
            options.forEach { option ->
                append("* ")
                append(option.singleLine())
                append('\n')
            }
            append("[/poll]")
        }
    }

    /** Poll attributes and options are line-based; an embedded newline would break the block. */
    private fun String.singleLine(): String = trim().replace(Regex("\\s*\\n\\s*"), " ")
}
