package ai.saniou.thread.v2.thread

import androidx.compose.runtime.Immutable

/**
 * The server-side topic view a reader can switch to (`TopicView` filters).
 *
 * These are Discourse's own `TopicView` parameters, not a local sort:
 * - [Hot] → `filter=summary` (the 热门回复 view),
 * - [TopLevel] → `filter_top_level_replies=true`,
 * - [User] → `username_filters=<name>` (只看某人; the OP is kept by the server).
 *
 * [All] is the unfiltered read. Tieba has no equivalent, so its capability keeps the whole
 * control hidden; a local filter over a 20-post window would be a different (and dishonest)
 * product.
 */
enum class ThreadTopicViewV2 { All, Hot, TopLevel, User }

@Immutable
data class ThreadViewFilterV2(
    val mode: ThreadTopicViewV2 = ThreadTopicViewV2.All,
    val username: String? = null,
) {
    /** The `filter` query parameter, when this mode has one. */
    val filter: String?
        get() = when (mode) {
            ThreadTopicViewV2.Hot -> "summary"
            else -> null
        }

    /** The `username_filters` query parameter (only for [ThreadTopicViewV2.User]). */
    val usernameFilter: String?
        get() = username?.takeIf { it.isNotBlank() && mode == ThreadTopicViewV2.User }

    val topLevelOnly: Boolean get() = mode == ThreadTopicViewV2.TopLevel

    val isActive: Boolean get() = mode != ThreadTopicViewV2.All

    /** Chip label; [ThreadTopicViewV2.User] names the reader's target. */
    val label: String
        get() = when (mode) {
            ThreadTopicViewV2.All -> "全部回复"
            ThreadTopicViewV2.Hot -> "热门回复"
            ThreadTopicViewV2.TopLevel -> "只看顶层"
            ThreadTopicViewV2.User -> "只看 @${username.orEmpty()}"
        }

    companion object {
        val All = ThreadViewFilterV2()

        fun user(username: String): ThreadViewFilterV2 =
            ThreadViewFilterV2(ThreadTopicViewV2.User, username.trim().removePrefix("@"))
    }
}

/**
 * Switch the server-side view filter.
 *
 * The reducer drops the loaded window and re-reads: the filter changes which posts exist, so
 * appending a filtered window to unfiltered rows (or the other way round) would produce a
 * thread that never existed.
 */
data class SetThreadViewFilter(val filter: ThreadViewFilterV2) : ThreadEventV2
