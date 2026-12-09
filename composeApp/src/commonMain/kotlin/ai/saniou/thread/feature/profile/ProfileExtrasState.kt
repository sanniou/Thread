package ai.saniou.thread.feature.profile

import ai.saniou.thread.domain.model.user.PendingPost as DomainPendingPost
import androidx.compose.runtime.Immutable

/**
 * One queued post of the signed-in user (`GET /posts/{username}/pending.json`).
 *
 * [isNewTopic] comes from the payload itself: the server omits `topic_id` for a queued **new
 * topic** because the topic does not exist yet. Nothing here is inferred from the raw text.
 */
@Immutable
data class PendingPost(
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
        fun from(post: DomainPendingPost, timeLabel: String?): PendingPost = PendingPost(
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
data class ProfilePendingList(
    val items: List<PendingPost> = emptyList(),
    val phase: ProfileSectionPhase = ProfileSectionPhase.Idle,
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
enum class ProfileStatKey(val label: String, val group: ProfileStatGroup) {
    Topics("主题", ProfileStatGroup.Hero),
    Posts("回复", ProfileStatGroup.Hero),
    LikesReceived("获赞", ProfileStatGroup.Hero),
    Followers("关注者", ProfileStatGroup.Hero),
    Following("关注", ProfileStatGroup.Hero),
    DaysVisited("访问天数", ProfileStatGroup.Summary),
    PostsRead("阅读帖子", ProfileStatGroup.Summary),
    TopicsEntered("浏览主题", ProfileStatGroup.Summary),
    LikesGiven("发出赞", ProfileStatGroup.Summary),
    TimeRead("阅读时长", ProfileStatGroup.Summary),
    Bookmarks("书签", ProfileStatGroup.Summary),
    ;

    companion object {
        fun of(group: ProfileStatGroup): List<ProfileStatKey> =
            entries.filter { it.group == group }
    }
}

enum class ProfileStatGroup(val title: String) {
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
data class ProfileStatsPrefs(
    val hero: List<ProfileStatKey> = ProfileStatKey.of(ProfileStatGroup.Hero),
    val summary: List<ProfileStatKey> = ProfileStatKey.of(ProfileStatGroup.Summary),
) {
    fun enabled(key: ProfileStatKey): Boolean = when (key.group) {
        ProfileStatGroup.Hero -> key in hero
        ProfileStatGroup.Summary -> key in summary
    }

    /** Toggles one key inside its own group only. */
    fun toggle(key: ProfileStatKey): ProfileStatsPrefs = when (key.group) {
        ProfileStatGroup.Hero -> copy(hero = hero.toggled(key, ProfileStatGroup.Hero))
        ProfileStatGroup.Summary -> copy(summary = summary.toggled(key, ProfileStatGroup.Summary))
    }

    fun reset(): ProfileStatsPrefs = ProfileStatsPrefs()

    companion object {
        val Default: ProfileStatsPrefs = ProfileStatsPrefs()

        /**
         * Builds prefs from stored key names, keeping declaration order and dropping names this
         * build no longer knows (a renamed key must not resurrect a stat under the wrong label).
         */
        fun fromStored(hero: List<String>?, summary: List<String>?): ProfileStatsPrefs {
            if (hero == null && summary == null) return Default
            return ProfileStatsPrefs(
                hero = decode(hero, ProfileStatGroup.Hero),
                summary = decode(summary, ProfileStatGroup.Summary),
            )
        }

        private fun decode(stored: List<String>?, group: ProfileStatGroup): List<ProfileStatKey> {
            if (stored == null) return ProfileStatKey.of(group)
            val known = stored.mapNotNull { name ->
                ProfileStatKey.entries.firstOrNull { it.name == name && it.group == group }
            }.toSet()
            // Keep the UI's declaration order so a toggle never reshuffles the card.
            return ProfileStatKey.of(group).filter { it in known }
        }
    }
}

private fun List<ProfileStatKey>.toggled(
    key: ProfileStatKey,
    group: ProfileStatGroup,
): List<ProfileStatKey> {
    val next = if (key in this) filterNot { it == key } else this + key
    // Always re-emit in declaration order; the card must not jump when a chip is re-enabled.
    return ProfileStatKey.of(group).filter { it in next }
}

/**
 * Open stats editor. Its presence *is* the open flag, and [prefs] is the working copy, so a
 * dismissed sheet can never be re-rendered by a stale boolean and an unsaved toggle is discarded.
 */
@Immutable
data class ProfileStatsEditor(
    val prefs: ProfileStatsPrefs = ProfileStatsPrefs.Default,
    val saving: Boolean = false,
    val error: String? = null,
)
