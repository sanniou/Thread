package ai.saniou.thread.v2.thread

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.paging.JumpCapability
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.v2.dialect.ThreadDialectV2
import ai.saniou.thread.v2.dialect.threadDialectV2
import androidx.compose.runtime.Immutable

/**
 * 相关话题 (Discourse `suggested_topics`).
 *
 * Reduced to what the footer renders: the id the route needs, the title, and the two facts
 * that make a suggestion worth tapping (reply count, source-side channel).
 */
@Immutable
data class ThreadSuggestedTopicV2(
    val topicId: String,
    val title: String,
    val replyCount: Long = 0,
    val channelName: String = "",
)

/** One loaded thread window in presentation form. */
@Immutable
data class ThreadPageDataV2(
    val header: ThreadHeaderV2,
    val capabilities: SourceCapabilities,
    val posts: List<ThreadPostV2>,
    val nextToken: PageToken? = null,
    val previousToken: PageToken? = null,
    val totalItems: Long? = null,
    val totalPages: Int? = null,
    val pageIndex: Int? = null,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    /** Declared jump target/accuracy; null when the surface hides jumping. */
    val jumpCapability: JumpCapability? = null,
    val firstUnreadPostId: String? = null,
    val cached: Boolean = false,
    /** Full server id stream when [serverWindows]; empty for page-sliced sources. */
    val stream: List<String> = emptyList(),
    /** Highest post number reported by the window (0 when unknown). */
    val highestPostNumber: Long = 0,
    /** Reaction palette the site advertises (`valid_reactions`). */
    val availableReactions: List<String> = emptyList(),
    /** True when this page was read through `TopicStreamConnector` windows. */
    val serverWindows: Boolean = false,
    /** Post id the server resolved for a requested floor (floor jumps). */
    val focusPostId: String? = null,
    /**
     * 相关话题 the window carried.
     *
     * Only a topic-window read can carry them (`include_suggested`); the page-slice path
     * leaves the list empty, and an empty list renders no footer section at all. Each entry
     * is a real topic id, so tapping one opens it through the normal thread route.
     */
    val suggestedTopics: List<ThreadSuggestedTopicV2> = emptyList(),
    /** `is_post_voting` from a topic-level window; posts windows cannot report it. */
    val isQa: Boolean = false,
    /**
     * Replies this page carried that the reader's own block rules hid.
     *
     * A floor gap the reader created must be explainable: the page renders the count and
     * offers to reveal them, instead of showing a numbering jump with no reason.
     */
    val blockedCount: Int = 0,
) {
    /**
     * Reading grammar for this page.
     *
     * A source that reads through post windows has no page order to flip: the window is always
     * in post-number order, so the 倒序 toggle is not advertised for it (it would have to
     * re-fetch the tail window to mean anything).
     */
    val dialect: ThreadDialectV2
        get() = threadDialectV2(capabilities).let { dialect ->
            if (serverWindows) dialect.copy(supportsReverse = false) else dialect
        }
}

@Immutable
data class ThreadReductionV2(
    val state: ThreadStateV2,
    val effects: List<ThreadEffectV2> = emptyList(),
)
