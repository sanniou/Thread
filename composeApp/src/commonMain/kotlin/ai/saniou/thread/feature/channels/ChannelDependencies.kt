package ai.saniou.thread.feature.channels

import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.forum.PostDraftKey
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.source.ChannelNotifyLevel
import ai.saniou.thread.domain.source.ChannelRoster
import ai.saniou.thread.domain.source.ChannelSignBatchResult
import ai.saniou.thread.domain.source.ChannelSignProgress
import ai.saniou.thread.domain.source.ChannelSignResult
import ai.saniou.thread.domain.source.ChannelTopicSort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The narrow port the Channels page needs. Wiring adapts `SourceRepository`/`Source`
 * to this interface; tests and previews supply fakes. Nothing here mentions Paging,
 * a connector type or a database.
 */
interface ChannelDependencies {
    suspend fun sources(): List<ChannelSource>

    fun observeChannels(sourceId: String): Flow<List<ChannelItem>>

    suspend fun refreshChannels(sourceId: String): Result<Unit>

    /**
     * One token-paged channel topic page.
     *
     * [sort]/[classifyId] are only meaningful for a source that declared
     * `supportsChannelSort`; a source without the connector ignores them and serves its own
     * default order, so the page never sends a filter the endpoint does not accept.
     */
    suspend fun loadTopics(
        sourceId: String,
        channelId: String,
        token: PageToken?,
        sort: ChannelTopicSort? = null,
        classifyId: String? = null,
    ): Result<ChannelTopicPage>

    /**
     * One token-paged **in-forum** search page.
     *
     * Default fails so a source without a real in-forum search endpoint hides the entry
     * ([ChannelSource.supportsInChannelSearch]) instead of opening an empty result pane.
     * The query is scoped to [channelId] by the connector, never faked client-side.
     */
    suspend fun searchChannel(
        sourceId: String,
        channelId: String,
        channelName: String,
        query: String,
        token: PageToken?,
    ): Result<ChannelTopicPage> = Result.failure(
        UnsupportedOperationException("来源 $sourceId 不支持吧内搜索"),
    )

    fun openThread(topic: ChannelTopic) = Unit

    /**
     * Reads the public forum profile. Whether the action is offered at all is
     * carried by [ChannelSource.supportsForumDetail] (real connector presence),
     * never re-derived here. A successful `null` means the connector exists but
     * knows no detail for [channelId]; the page reports that honestly instead of
     * fabricating a profile.
     */
    suspend fun forumDetail(sourceId: String, channelId: String): Result<ChannelDetail?> =
        Result.success(null)

    /**
     * Real forum follow/unfollow. Mirrors `ChannelFollowConnector`; sources without
     * the connector never see the button because [ChannelSource.supportsChannelFollow]
     * is false.
     */
    suspend fun setChannelFollow(
        sourceId: String,
        channelId: String,
        channelName: String,
        follow: Boolean,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("Source '$sourceId' does not support channel follow"),
    )

    /** Real topic aggregation hubs declared by the source's topic tab. */
    suspend fun topicHubs(sourceId: String): Result<List<ChannelTopicHub>> =
        Result.success(emptyList())

    /** Persisted local pin/sort preferences; empty when the app has no settings store. */
    suspend fun channelPreferences(sourceId: String): ChannelPreferences =
        ChannelPreferences()

    /**
     * Persists one forum's ordering.
     *
     * A `Result` because the pin/sort chip is an optimistic local edit: a host without a
     * settings store, or a throwing write, must reach the reader as a real failure and let
     * the page re-read what is actually stored. The default fails so a fake that never
     * overrides this cannot claim a save it did not make.
     */
    suspend fun saveChannelSort(
        sourceId: String,
        channelId: String,
        sort: ChannelTopicSort,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("来源 $sourceId 未接入本地设置存储"),
    )

    /** Persists one forum's pin; see [saveChannelSort] for the failure contract. */
    suspend fun saveChannelPin(
        sourceId: String,
        channelId: String,
        pinned: Boolean,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("来源 $sourceId 未接入本地设置存储"),
    )

    /** Adds/removes one **local** favorite (NMB's 我的关注); a real store or an honest failure. */
    suspend fun saveChannelFavorite(
        sourceId: String,
        channelId: String,
        favorite: Boolean,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("来源 $sourceId 未接入本地关注存储"),
    )

    /** Moves one favorite one step in the reader's own order. */
    suspend fun moveChannelFavorite(
        sourceId: String,
        channelId: String,
        up: Boolean,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("来源 $sourceId 未接入本地关注存储"),
    )

    /**
     * Persists the daily auto-sign choice. [sourceId] is the catalog source whose
     * `ChannelSignConnector` the background worker will use; failures are reported, never
     * swallowed, because the toggle is an optimistic local edit.
     */
    suspend fun saveChannelAutoSign(sourceId: String, enabled: Boolean): Result<Unit> =
        Result.failure(UnsupportedOperationException("来源 $sourceId 未接入本地设置存储"))

    /**
     * 最近访问 boards from the source's own history endpoint.
     *
     * Default is an empty success: a source without such an endpoint (or one whose
     * catalogue is already complete) simply has no section, and the directory hides it.
     * A real failure stays a failure so the page can tell "no history" from "read failed".
     */
    suspend fun recentChannels(sourceId: String): Result<List<ChannelItem>> =
        Result.success(emptyList())

    /** Read-only 版规; sources without a rules connector never reach this port. */
    suspend fun forumRules(sourceId: String, channelId: String): Result<ForumRuleDetail> =
        Result.failure(UnsupportedOperationException("来源 $sourceId 不支持吧规"))

    /** One forum's check-in, read back from the server's ack. */
    suspend fun signChannel(
        sourceId: String,
        channelId: String,
        channelName: String,
    ): Result<ChannelSignResult> = Result.failure(
        UnsupportedOperationException("来源 $sourceId 不支持签到"),
    )

    /** One-key sign of every followed forum, with per-forum progress. */
    suspend fun signAllChannels(
        sourceId: String,
        slowMode: Boolean,
        onProgress: (ChannelSignProgress) -> Unit = {},
    ): Result<ChannelSignBatchResult> = Result.failure(
        UnsupportedOperationException("来源 $sourceId 不支持一键签到"),
    )

    /** Current per-forum subscription level plus the source's own level list. */
    suspend fun channelNotifyLevel(
        sourceId: String,
        channelId: String,
    ): Result<ChannelNotifyLevel> = Result.failure(
        UnsupportedOperationException("来源 $sourceId 不支持订阅级别"),
    )

    suspend fun saveChannelNotifyLevel(
        sourceId: String,
        channelId: String,
        levelId: Int,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("来源 $sourceId 不支持订阅级别"),
    )

    /** Real staff roster (吧务), grouped by the server's own role names. */
    suspend fun channelRoster(
        sourceId: String,
        channelId: String,
    ): Result<ChannelRoster> = Result.failure(
        UnsupportedOperationException("来源 $sourceId 不支持吧务名单"),
    )

    fun openTopicHub(hub: ChannelTopicHub) = Unit

    /**
     * Hands a board's canonical URL to the platform share surface.
     *
     * A `Result` because the page only claims 「已分享」 after the platform accepted the
     * link, and a host without a share service (or a platform that refuses) has to reach
     * the reader as a message. The default fails so a fake cannot claim a share it did not
     * make; the entry itself is only rendered when [channelShareUrl] answers for the
     * board, so a source that cannot address a board never reaches this port.
     */
    fun share(title: String, link: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入分享"))

    // ---- composing a new topic in the selected channel ----

    /**
     * Whether this host can compose a topic at all.
     *
     * A false value keeps 发帖 off the channel header for every source. The page still
     * re-checks the source's own declaration (`supportsTopicCreation`) and the channel's
     * `canCreateTopic`, so this is the host-level switch, not a per-board promise.
     */
    val supportsComposing: Boolean get() = false

    /**
     * Publishes a new topic into [channelId] and returns its real address: the server's own
     * topic id, or its first post id when that is the only id a connector reports.
     *
     * The default fails because a host that never wired a posting connector must not let the
     * composer paint a success it did not earn. A real implementation must fail when the
     * server returned neither a post id nor a topic id, even if it also returned a message.
     *
     * The full [PublishedTopic] is what the workspace toast needs: 「发布成功」 has to carry
     * the server's own id so 「查看帖子 →」 can open the topic that was actually created.
     */
    suspend fun publishTopicResult(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
    ): Result<PublishedTopic> = publishTopic(sourceId, channelId, draft).map { id ->
        PublishedTopic(sourceId = sourceId, channelId = channelId, topicId = id)
    }

    suspend fun publishTopic(
        sourceId: String,
        channelId: String,
        draft: PostDraft,
    ): Result<String> = Result.failure(
        UnsupportedOperationException("来源 $sourceId 不支持发帖"),
    )

    /**
     * Persists the in-progress composer form under [SavedPostDraft.key].
     *
     * A `Result` because the composer's footer reports the failure instead of claiming a
     * save; a host without a draft store keeps the default and the footer says so.
     */
    suspend fun saveComposeDraft(draft: SavedPostDraft): Result<Unit> = Result.failure(
        UnsupportedOperationException("当前宿主没有接入草稿存储"),
    )

    /** Deletes the stored composer draft; see [saveComposeDraft] for the failure contract. */
    suspend fun discardComposeDraft(key: PostDraftKey): Result<Unit> = Result.failure(
        UnsupportedOperationException("当前宿主没有接入草稿存储"),
    )

    /**
     * Reads the stored composer draft for [key], or null when nothing is stored.
     *
     * The default answers null: a host without a draft store opens a blank composer instead
     * of a restore prompt for a copy it cannot read. A real store may throw; the caller then
     * reports the read failure and leaves the stored copy untouched rather than replacing it
     * with an empty form.
     */
    suspend fun loadComposeDraft(key: PostDraftKey): SavedPostDraft? = null

    /**
     * Platform file picker for the composer, or null when this host/source cannot attach.
     *
     * Returning null hides the add tile: a source that declares no attachments, or a
     * platform without a picker, never shows a control that could only fail. The lambda
     * itself returns null when the user cancels.
     */
    fun composeAttachmentPicker(sourceId: String): (suspend () -> PostAttachment?)? = null

    /** Honest empty port for previews/tests that do not exercise Channels. */
    object Empty : ChannelDependencies {
        override suspend fun sources(): List<ChannelSource> = emptyList()

        override fun observeChannels(sourceId: String): Flow<List<ChannelItem>> = emptyFlow()

        override suspend fun refreshChannels(sourceId: String): Result<Unit> = Result.success(Unit)

        override suspend fun loadTopics(
            sourceId: String,
            channelId: String,
            token: PageToken?,
            sort: ChannelTopicSort?,
            classifyId: String?,
        ): Result<ChannelTopicPage> = Result.success(ChannelTopicPage(emptyList()))
    }
}

/**
 * A topic the server accepted, in the shape the workspace toast needs.
 *
 * [topicId] is never blank: it is the id a `publishTopic` success was required to name, and
 * it is exactly what 「查看帖子 →」 routes. [postId] is filled only when the source reports a
 * distinct first-post id (`PostResult.postId`); it is not a substitute for the topic id.
 */
data class PublishedTopic(
    val sourceId: String,
    val channelId: String,
    val topicId: String,
    val postId: String? = null,
)
