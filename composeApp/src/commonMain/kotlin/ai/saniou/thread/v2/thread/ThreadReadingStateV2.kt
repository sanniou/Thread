package ai.saniou.thread.v2.thread

import ai.saniou.coreui.v2.content.BodyOutlineV2
import androidx.compose.runtime.Immutable

/** One heading the TOC panel can jump to. */
@Immutable
data class ThreadHeadingV2(
    val level: Int,
    val text: String,
)

/**
 * A TOC jump request.
 *
 * [nonce] makes a repeated tap on the same heading observable to the page's `LaunchedEffect`;
 * without it, tapping the same row twice would scroll only once.
 */
@Immutable
data class ThreadHeadingFocusV2(
    val heading: ThreadHeadingV2,
    val nonce: Int,
)

/** AI summary sheet state. */
@Immutable
data class ThreadSummaryStateV2(
    val open: Boolean = false,
    val loading: Boolean = false,
    val summary: ThreadSummaryV2? = null,
    val error: String? = null,
)

/** Edit-history sheet state; [postId] is the page post id the sheet was opened for. */
@Immutable
data class ThreadRevisionsStateV2(
    val postId: String? = null,
    /** The source's own post id the next revision request addresses. */
    val serverPostId: String? = null,
    val revision: ThreadRevisionV2? = null,
    val loading: Boolean = false,
    val error: String? = null,
) {
    val open: Boolean get() = postId != null
}

/**
 * The in-place 楼中楼 sheet of one floor.
 *
 * [targetReplyId] is the nested reply the draft answers (null = the parent floor itself); the
 * composer lives here because a nested answer is not a new floor and must not go through the
 * dock's "reply to topic" path.
 */
@Immutable
data class ThreadNestedSheetV2(
    val postId: String,
    val targetReplyId: String? = null,
    val targetAuthor: String? = null,
    val draft: String = "",
    val sending: Boolean = false,
    val error: String? = null,
)

/** Live channel state: typing roster, unread replies, and a non-yanking refresh notice. */
@Immutable
data class ThreadLiveStateV2(
    val supported: Boolean = false,
    val typing: List<ThreadTypingUserV2> = emptyList(),
    /** New replies observed on the topic channel above the newest loaded floor. */
    val newReplies: Int = 0,
    /** Highest floor the channel reported; 0 when nothing arrived. */
    val newestFloor: Long = 0,
    /** `reload_topic` / `revised` arrived; the reader decides when to reload. */
    val notice: String? = null,
)

/** Everything the reading tools own, kept apart from the paging state. */
@Immutable
data class ThreadReadingStateV2(
    val immersive: Boolean = false,
    val toc: List<ThreadHeadingV2> = emptyList(),
    val tocFocus: ThreadHeadingFocusV2? = null,
    val summary: ThreadSummaryStateV2 = ThreadSummaryStateV2(),
    val revisions: ThreadRevisionsStateV2 = ThreadRevisionsStateV2(),
    val nestedSheet: ThreadNestedSheetV2? = null,
    val live: ThreadLiveStateV2 = ThreadLiveStateV2(),
) {
    /** The TOC is only worth a panel when the OP really has a heading outline. */
    val hasToc: Boolean get() = toc.size >= BodyOutlineV2.MIN_HEADINGS

    val typingLabel: String?
        get() {
            val names = live.typing.map { it.name ?: it.username }.filter { it.isNotBlank() }
            return when {
                names.isEmpty() -> null
                names.size == 1 -> "${names.first()} 正在输入…"
                names.size == 2 -> "${names[0]}、${names[1]} 正在输入…"
                else -> "${names.take(2).joinToString("、")} 等 ${names.size} 人正在输入…"
            }
        }
}
