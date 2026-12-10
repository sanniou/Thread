package ai.saniou.thread.feature.feed

import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.model.forum.TopicNotificationLevel
import androidx.compose.runtime.Immutable

/** One failed source in a partial feed read, in presentation form. */
@Immutable
data class FeedSourceFailure(
    val sourceId: String,
    val sourceName: String,
    val message: String,
)

/**
 * What a bulk “mark all read” really did.
 *
 * [saved] and [failed] are the row ids, not counts: the page rolls back exactly the rows that
 * failed, and the toast quotes both numbers so a partial result is never reported as success.
 */
@Immutable
data class FeedMarkAllReadOutcome(
    val saved: List<String>,
    val failed: List<String>,
    /** First real failure message, shown when at least one row failed. */
    val firstError: String? = null,
) {
    val requested: Int get() = saved.size + failed.size

    val isComplete: Boolean get() = failed.isEmpty()
}

/** One loaded feed page in presentation form. */
@Immutable
data class FeedPageData(
    val items: List<FeedItem>,
    val loadedSourceIds: Set<String> = emptySet(),
    /** Opaque continuation token per source; absent means that source is exhausted. */
    val tokens: Map<String, PageToken> = emptyMap(),
    val hasMore: Boolean = false,
    val totalItems: Long? = null,
    val totalPages: Long? = null,
    val hiddenByFilter: Int = 0,
    /** True when the rows come from the local cache because the network read failed. */
    val cached: Boolean = false,
    val staleLabel: String? = null,
    /** Sources that failed while at least one other source produced rows. */
    val failures: List<FeedSourceFailure> = emptyList(),
)

/**
 * The narrow port the feed page needs. Wiring adapts repositories/use cases to
 * this interface; previews and tests supply fakes. Nothing here mentions Paging,
 * a connector, or a source type.
 */
interface FeedDependencies {
    suspend fun sources(): List<FeedSource>

    suspend fun load(query: FeedQuery): Result<FeedPageData>

    /**
     * [append] tells the implementation whether this read continues the current
     * session (keep per-source buffers/tokens) or starts a new one (drop them).
     * It cannot be inferred from an empty token map: an exhausted source can still
     * hold buffered rows that the next append must drain.
     */
    suspend fun load(query: FeedQuery, append: Boolean): Result<FeedPageData> =
        load(query)

    /** Local-first save; failure rolls the optimistic state back. */
    suspend fun setSaved(itemId: String, saved: Boolean): Result<Unit> = Result.success(Unit)

    /**
     * Item-carrying save. The default keeps fakes written against the id-only
     * overload compiling; production needs the whole row because a local bookmark
     * stores its title as the preview text.
     */
    suspend fun setSaved(item: FeedItem, saved: Boolean): Result<Unit> = setSaved(item.id, saved)

    /** Visited/unread bookkeeping; failure is silent because it is not destructive. */
    suspend fun setRead(itemId: String, read: Boolean): Result<Unit> = Result.success(Unit)

    suspend fun setRead(item: FeedItem, read: Boolean): Result<Unit> = setRead(item.id, read)

    /**
     * Marks every row in [items] read, reporting what really landed.
     *
     * The result is an outcome rather than `Unit` because the toast has to say “saved N of M”
     * when only some rows landed, and the page has to roll back exactly the rows that did not.
     * The default fails: a port that never implemented this must not report a success the
     * reader would see as “all read” while nothing was written.
     */
    suspend fun markAllRead(items: List<FeedItem>): Result<FeedMarkAllReadOutcome> =
        Result.failure(UnsupportedOperationException("该来源未接入批量标记已读"))

    suspend fun hideNotInterested(item: FeedItem): Result<Unit> = Result.success(Unit)

    /**
     * Clipboard write for a row link. A `Result` because the page cannot know whether the
     * platform clipboard accepted the text; the default fails so a fake cannot claim a copy.
     */
    fun copyToClipboard(text: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))

    /**
     * Hand a row to the platform share surface. Failure is reported; success only means
     * the share surface was opened (the platform does not report completion).
     */
    fun share(title: String, link: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("当前宿主没有接入分享"))

    fun openItem(item: FeedItem) = Unit

    /**
     * True when the host can turn a row's channel identity into a real route.
     *
     * The row renders the 版面 chip only when this is true: a host without the shell's
     * route grammar (previews, tests, a standalone page) keeps the channel name as plain
     * meta text instead of a chip that cannot go anywhere.
     */
    val supportsChannelNavigation: Boolean get() = false

    /**
     * Opens one board by identity; the host owns the route (`WorkbenchRoutes.channel`).
     *
     * Only called while [supportsChannelNavigation] is true, and only for a row that carries
     * a real [FeedItem.channelId].
     */
    fun openChannel(sourceId: String, channelId: String) = Unit

    /**
     * View preferences (row grammar, column width, pinned category tabs).
     *
     * A port without a store returns the defaults and ignores writes, so previews and tests
     * stay session-only instead of pretending to persist.
     */
    suspend fun preferences(): FeedPreferences = FeedPreferences.Default

    /**
     * Persists the view preferences.
     *
     * A `Result` because the layout on screen is optimistic: a host without a store, or a
     * throwing write, must reach the reader as a real failure and let the page put back the
     * preference it actually has on disk. The default fails so a fake cannot claim a save.
     */
    suspend fun savePreferences(preferences: FeedPreferences): Result<Unit> = Result.failure(
        UnsupportedOperationException("当前宿主没有视图设置存储"),
    )

    /**
     * 标签页的一页话题：真实 `GET /tag/{tag}/l/latest.json?page=n` 的投影。
     *
     * 标签页不是新的 feed 语法：它就是带 `tags` 的普通分页，复用 [FeedItem] 行，
     * 所以分页、去重和行样式与信息流一致。默认失败，不伪造空列表。
     */
    suspend fun loadTagPage(
        sourceId: String,
        tag: String,
        page: Int,
    ): Result<FeedPageData> = Result.failure(
        UnsupportedOperationException("该来源没有可用的标签页"),
    )

    /** 当前读者对标签的通知级别（Discourse `TagUser.notification_level`）。 */
    suspend fun tagNotificationLevel(
        sourceId: String,
        tag: String,
    ): Result<TopicNotificationLevel> = Result.failure(
        UnsupportedOperationException("该来源未接入标签通知设置"),
    )

    /** 写入标签通知级别；失败时必须报错，不能假装已保存。 */
    suspend fun setTagNotificationLevel(
        sourceId: String,
        tag: String,
        level: TopicNotificationLevel,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("该来源未接入标签通知设置"),
    )

    /** The reader's own block rules, as the “已隐藏 N 条” manager lists them. */
    suspend fun blockRules(): List<FeedBlockRule> = emptyList()

    /** Returns the rules after the write; failure keeps the sheet open with a message. */
    suspend fun addBlockKeyword(keyword: String): Result<List<FeedBlockRule>> =
        Result.failure(UnsupportedOperationException("该来源未接入屏蔽规则"))

    suspend fun removeBlockRule(id: Long): Result<List<FeedBlockRule>> =
        Result.failure(UnsupportedOperationException("该来源未接入屏蔽规则"))

    /**
     * Bulk dismiss of the source's new/unread tracking set.
     *
     * The set is selected server-side, so an empty topic list is the “everything” request
     * (Discourse `filter=unread`); a source without the connector fails instead of pretending.
     */
    suspend fun dismiss(
        sourceId: String,
        unreadOnly: Boolean,
        categoryId: String? = null,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("该来源未接入清除未读"))
}
