package ai.saniou.thread.v2.profile

import ai.saniou.thread.domain.model.user.PendingPost
import androidx.compose.runtime.Immutable

/**
 * One queued post of the signed-in user (`GET /posts/{username}/pending.json`).
 *
 * [isNewTopic] comes from the payload itself: the server omits `topic_id` for a queued **new
 * topic** because the topic does not exist yet. Nothing here is inferred from the raw text.
 */
@Immutable
data class PendingPostV2(
    /** Reviewable id; the withdraw route addresses this, not a post id. */
    val id: String,
    val excerpt: String,
    val title: String? = null,
    val topicId: String? = null,
    val timeLabel: String? = null,
) {
    val isNewTopic: Boolean get() = topicId == null

    val kindLabel: String get() = if (isNewTopic) "待审主题" else "待审回复"

    companion object {
        /** Copy stays verbatim from the server; only the row's own summary is trimmed. */
        fun from(post: PendingPost, timeLabel: String?): PendingPostV2 = PendingPostV2(
            id = post.id,
            excerpt = post.raw.replace(Regex("\\s+"), " ").trim().take(EXCERPT_LIMIT),
            title = post.title?.takeIf { it.isNotBlank() },
            topicId = post.topicId,
            timeLabel = timeLabel,
        )

        private const val EXCERPT_LIMIT = 160
    }
}

/** The owner's moderation queue. Unpaged: the server answers the whole queue in one response. */
@Immutable
data class ProfilePendingListV2(
    val items: List<PendingPostV2> = emptyList(),
    val phase: ProfileSectionPhaseV2 = ProfileSectionPhaseV2.Idle,
    val error: String? = null,
    /** Reviewable id currently being withdrawn; the row shows a spinner, not a fake removal. */
    val withdrawingId: String? = null,
)

/**
 * One stat a profile surface can show.
 *
 * [group] separates the two places stats appear: the identity hero (counts from the user
 * payload) and the summary tab (`/u/{u}/summary.json`). A key only ever appears in its own group,
 * so the editor never offers a toggle that would have no effect on the visible card.
 */
enum class ProfileStatKeyV2(val label: String, val group: ProfileStatGroupV2) {
    Topics("主题", ProfileStatGroupV2.Hero),
    Posts("回复", ProfileStatGroupV2.Hero),
    LikesReceived("获赞", ProfileStatGroupV2.Hero),
    Followers("关注者", ProfileStatGroupV2.Hero),
    Following("关注", ProfileStatGroupV2.Hero),
    DaysVisited("访问天数", ProfileStatGroupV2.Summary),
    PostsRead("阅读帖子", ProfileStatGroupV2.Summary),
    TopicsEntered("浏览主题", ProfileStatGroupV2.Summary),
    LikesGiven("发出赞", ProfileStatGroupV2.Summary),
    TimeRead("阅读时长", ProfileStatGroupV2.Summary),
    Bookmarks("书签", ProfileStatGroupV2.Summary),
    ;

    companion object {
        fun of(group: ProfileStatGroupV2): List<ProfileStatKeyV2> =
            entries.filter { it.group == group }
    }
}

enum class ProfileStatGroupV2(val title: String) {
    Hero("主页顶部"),
    Summary("摘要"),
}

/**
 * Which stats the two cards show, in declaration order.
 *
 * This is a **local display preference**, not server state: Discourse has no endpoint that
 * stores a stat layout, and CFluxDo keeps the same thing in local storage
 * (`CFluxDo/lib/providers/profile_stats_provider.dart:8`, key `profile_stats_config`). The editor
 * says so instead of implying a synced setting.
 *
 * An empty list is a real choice ("show no stat chips"); a missing stored value means "the
 * default", so a user who hides everything does not get them back on the next launch.
 */
@Immutable
data class ProfileStatsPrefsV2(
    val hero: List<ProfileStatKeyV2> = ProfileStatKeyV2.of(ProfileStatGroupV2.Hero),
    val summary: List<ProfileStatKeyV2> = ProfileStatKeyV2.of(ProfileStatGroupV2.Summary),
) {
    fun enabled(key: ProfileStatKeyV2): Boolean = when (key.group) {
        ProfileStatGroupV2.Hero -> key in hero
        ProfileStatGroupV2.Summary -> key in summary
    }

    /** Toggles one key inside its own group only. */
    fun toggle(key: ProfileStatKeyV2): ProfileStatsPrefsV2 = when (key.group) {
        ProfileStatGroupV2.Hero -> copy(hero = hero.toggled(key, ProfileStatGroupV2.Hero))
        ProfileStatGroupV2.Summary -> copy(summary = summary.toggled(key, ProfileStatGroupV2.Summary))
    }

    fun reset(): ProfileStatsPrefsV2 = ProfileStatsPrefsV2()

    companion object {
        val Default: ProfileStatsPrefsV2 = ProfileStatsPrefsV2()

        /**
         * Builds prefs from stored key names, keeping declaration order and dropping names this
         * build no longer knows (a renamed key must not resurrect a stat under the wrong label).
         */
        fun fromStored(hero: List<String>?, summary: List<String>?): ProfileStatsPrefsV2 {
            if (hero == null && summary == null) return Default
            return ProfileStatsPrefsV2(
                hero = decode(hero, ProfileStatGroupV2.Hero),
                summary = decode(summary, ProfileStatGroupV2.Summary),
            )
        }

        private fun decode(stored: List<String>?, group: ProfileStatGroupV2): List<ProfileStatKeyV2> {
            if (stored == null) return ProfileStatKeyV2.of(group)
            val known = stored.mapNotNull { name ->
                ProfileStatKeyV2.entries.firstOrNull { it.name == name && it.group == group }
            }.toSet()
            // Keep the UI's declaration order so a toggle never reshuffles the card.
            return ProfileStatKeyV2.of(group).filter { it in known }
        }
    }
}

private fun List<ProfileStatKeyV2>.toggled(
    key: ProfileStatKeyV2,
    group: ProfileStatGroupV2,
): List<ProfileStatKeyV2> {
    val next = if (key in this) filterNot { it == key } else this + key
    // Always re-emit in declaration order; the card must not jump when a chip is re-enabled.
    return ProfileStatKeyV2.of(group).filter { it in next }
}

/**
 * Open stats editor. Its presence *is* the open flag, and [prefs] is the working copy, so a
 * dismissed sheet can never be re-rendered by a stale boolean and an unsaved toggle is discarded.
 */
@Immutable
data class ProfileStatsEditorV2(
    val prefs: ProfileStatsPrefsV2 = ProfileStatsPrefsV2.Default,
    val saving: Boolean = false,
    val error: String? = null,
)
