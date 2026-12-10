package ai.saniou.thread.domain.source

import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageRequest

/**
 * Forum-family connectors (rules, browse axes, check-in, notification level, staff roster).
 *
 * They live apart from [ConnectorRegistry] so the registry interface stays a lookup table and
 * each family's payload types stay next to the capability they describe.
 */

/**
 * Read-only forum rules / 版规.
 *
 * Only sources with a real rules payload implement this (Tieba `forumRuleDetail`, cmd=309690);
 * a source without one never registers a connector, so the reader has no entry that can only fail.
 */
interface ForumRuleConnector : SourceConnector {
    suspend fun getForumRules(channelId: String): Result<ForumRuleDetail>
}

/**
 * One ordering the source's own forum list accepts.
 *
 * [wireValue] is the server's `sort_type`; values come from Tieba's `ForumSortType`
 * (`TiebaLite-4.0-dev/.../Enums.kt:13`: REPLY_TIME=0, SEND_TIME=1, ONLY_FOLLOWED=2). The two
 * topic-list values are declared here because ONLY_FOLLOWED orders the followed-forum list, not
 * a forum's threads.
 */
enum class ChannelTopicSort(val wireValue: Int, val label: String) {
    ReplyTime(0, "回复时间"),
    SendTime(1, "发贴时间"),
}

/** One essence/classify bucket the source's forum page reports (`good_classify`). */
data class ChannelClassify(val id: String, val name: String)

/**
 * First-page side payload of a channel browse.
 *
 * [signedIn]/[signStreakDays] are the forum payload's own sign state, so the sign control can
 * render 已签 N 天 before any sign request; `null` means the source did not report it.
 */
data class ChannelBrowseMeta(
    val classifies: List<ChannelClassify> = emptyList(),
    val signedIn: Boolean? = null,
    val signStreakDays: Int? = null,
)

data class ChannelBrowsePage(
    val page: Page<Topic>,
    /** Non-null only on the first page; append pages carry no side payload. */
    val meta: ChannelBrowseMeta? = null,
)

/**
 * A forum's topic list with the source's own ordering/filter axes.
 *
 * Split from [Source.getChannelTopicsPage] because the extra axes (Tieba `sort_type`, classify
 * `cid` + `is_good`) are not part of the cross-source page contract: only a source that declares
 * [SourceCapabilities.supportsChannelSort] registers this connector, and the plain read stays the
 * fallback for every other source.
 */
interface ChannelTopicsConnector : SourceConnector {
    suspend fun browse(
        channelId: String,
        channelName: String,
        sort: ChannelTopicSort,
        classifyId: String?,
        request: PageRequest,
    ): Result<ChannelBrowsePage>
}

/** One successful per-forum check-in, exactly as the server answered it. */
data class ChannelSignResult(
    val streakDays: Int? = null,
    val bonusPoints: Int? = null,
    val rank: Int? = null,
)

/** One step of a batch sign job; [done] counts finished forums, [total] the job's own list. */
data class ChannelSignProgress(
    val done: Int,
    val total: Int,
    val channelName: String,
    val succeeded: Boolean,
)

data class ChannelSignBatchResult(
    val signed: Int,
    val failed: Int,
    val total: Int,
)

/**
 * Per-forum daily check-in.
 *
 * [signAll] signs the reader's followed forums through the source's real endpoints (Tieba
 * `msign` then per-forum `forum/sign`), reporting every finished forum to [onProgress].
 * `slowMode` inserts a delay between requests so a batch does not trip the server's rate limit;
 * it is the job's own pacing, not a fabricated progress bar.
 */
interface ChannelSignConnector : SourceConnector {
    suspend fun sign(channelId: String, channelName: String): Result<ChannelSignResult>

    suspend fun signAll(
        slowMode: Boolean = true,
        onProgress: (ChannelSignProgress) -> Unit = {},
    ): Result<ChannelSignBatchResult>
}

/** One subscription level, with the source's own name and explanation. */
data class ChannelNotifyLevelOption(
    val id: Int,
    val label: String,
    val description: String = "",
)

/** Current per-forum level plus every level the source offers. */
data class ChannelNotifyLevel(
    val currentId: Int? = null,
    val options: List<ChannelNotifyLevelOption> = emptyList(),
)

/**
 * Per-forum subscription level (Discourse category notification level).
 *
 * This is not a follow graph: [ChannelFollowConnector] keeps the forum in the reader's list,
 * while this level decides which posts notify. [read] must come from the server so the sheet
 * never guesses the current level.
 */
interface ChannelNotifyLevelConnector : SourceConnector {
    suspend fun read(channelId: String): Result<ChannelNotifyLevel>
    suspend fun set(channelId: String, levelId: Int): Result<Unit>
}

/** One staff/moderation member of a forum, with the role the server assigned. */
data class ChannelRosterMember(
    val userId: String,
    val name: String,
    val roleName: String,
    val avatarUrl: String? = null,
    val level: Int? = null,
    val levelName: String? = null,
)

/** The forum's real staff roster (`getBawuInfo`), grouped by role. */
data class ChannelRoster(
    val members: List<ChannelRosterMember> = emptyList(),
    val totalStaff: Int? = null,
)

interface ChannelRosterConnector : SourceConnector {
    suspend fun getRoster(channelId: String): Result<ChannelRoster>
}

/**
 * Recently visited boards (`c/f/forum/gethistoryforum`, cmd=309601).
 *
 * A read used by the 版块目录's 「最近访问」 section. Returning the source's own
 * `history_forum`/`this_week_forums` rows means the client never has to invent a visit
 * history from its local topic cache.
 */
interface ChannelHistoryConnector : SourceConnector {
    suspend fun getRecentChannels(): Result<List<Channel>>
}

/** Group id/name every history connector's rows carry into the 版块目录. */
const val RECENT_FORUM_GROUP_ID: String = "recent-forums"
const val RECENT_FORUM_GROUP_NAME: String = "最近访问"

