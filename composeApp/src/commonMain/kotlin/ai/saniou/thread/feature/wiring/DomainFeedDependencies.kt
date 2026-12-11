package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.block.ContentBlockMatcher
import ai.saniou.thread.domain.model.block.ContentBlockTarget
import ai.saniou.thread.domain.model.forum.FeedRequest
import ai.saniou.thread.domain.model.forum.TopicNotificationLevel
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.TopicRepository
import ai.saniou.thread.domain.source.ConnectorRegistry
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.feed.FeedBlockRule
import ai.saniou.thread.feature.feed.FeedDependencies
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.feed.FeedMergeCoordinator
import ai.saniou.thread.feature.feed.FeedMultiSourceReader
import ai.saniou.thread.feature.feed.FeedPageData
import ai.saniou.thread.feature.feed.FeedMarkAllReadOutcome
import ai.saniou.thread.feature.feed.FeedPinsCodec
import ai.saniou.thread.feature.feed.FeedPreferences
import ai.saniou.thread.feature.feed.FeedQuery
import ai.saniou.thread.feature.feed.FeedSessionCache
import ai.saniou.thread.feature.feed.FeedSource
import ai.saniou.thread.feature.feed.FeedViewMode
import ai.saniou.thread.feature.feed.categoriesOf
import ai.saniou.thread.feature.feed.feedTrendTab
import ai.saniou.thread.feature.feed.fingerprint
import ai.saniou.thread.feature.feed.loadFeedSourcePage
import ai.saniou.thread.feature.feed.loadSearchSourcePage
import ai.saniou.thread.feature.feed.readTrendPage
import ai.saniou.thread.feature.feed.targetIdentity
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production adapter from the domain feed/search connectors to the feed port.
 *
 * Every source keeps its own opaque [PageToken]; [FeedMultiSourceReader] owns the per-source
 * buffers and emits one bounded UI page. A filter/sort change clears the token map, so the next
 * read starts each source at `PageAnchor.Start` instead of reusing a page belonging to another
 * query.
 *
 * Routing:
 * - A **trend** scope (推荐/关注/热议) reads the source's own `TrendSource`, with the cursor
 *   that source hands back; the feed never parses it.
 * - A **keyword** query uses the source's token search page (`Source.getSearchPage`); a source
 *   without it fails honestly instead of returning an unfiltered feed or staying on page one.
 * - A **feed** query calls `Source.getFeedPage(request, feedRequest)`. Discourse maps the
 *   zero-based feed page inside its adapter; Tieba/NMB fall back to their timeline channel's
 *   token page. The page number never appears in this layer.
 * - Per-source failures travel in [FeedPageData.failures]; successful sources keep their rows
 *   and tokens. The read only fails when every source failed, and a full read that fails then
 *   serves the last good page from [sessionCache] with `cached = true`, so the page can show the
 *   stale strip instead of an error pane.
 */
class DomainFeedDependencies(
    private val sourceRepository: SourceRepository,
    private val onOpen: (FeedItem) -> Unit = {},
    private val onCopy: ((String) -> Unit)? = null,
    private val onShare: ((title: String, link: String) -> Unit)? = null,
    private val onNotInterested: suspend (FeedItem) -> Result<Unit> = { Result.success(Unit) },
    /** Save/read need a real store; null means the row reports failure instead of lying. */
    private val bookmarkWriter: PostBookmarkWriter? = null,
    private val topicRepository: TopicRepository? = null,
    private val registry: ConnectorRegistry? = null,
    private val nowMs: () -> Long = { currentTimeMs() },
    mergePageSize: Int = FeedMergeCoordinator.DEFAULT_PAGE_SIZE,
    /**
     * The reader's own block rules.
     *
     * The feed is a list of rows like any other, so the same matcher that hides a floor hides a
     * feed row: a blocked author or keyword disappears here too. Rules are read once per page
     * load and the hidden rows are counted, so the page can say how many it hid instead of
     * silently shortening the list. The same object backs the “已隐藏 N 条” manager, so a rule
     * added there is the rule applied here.
     */
    private val blockFilter: DomainContentBlockFilter = DomainContentBlockFilter.Unsupported,
    /**
     * Local preference store for the row grammar, column width and pinned category tabs.
     *
     * `null` keeps the page fully usable for a caller without a store (tests/previews): the
     * choices then last for the session instead of pretending to be persisted.
     */
    private val settings: SettingsRepository? = null,
    private val sessionCache: FeedSessionCache = FeedSessionCache(),
) : FeedDependencies {

    private val reader = FeedMultiSourceReader(
        merge = FeedMergeCoordinator(mergePageSize),
        mergePageSize = mergePageSize,
        sourceName = { sourceName(it) },
        getSource = { sourceRepository.getSource(it) },
    )

    /** Server visits are idempotent per topic; one call per feed session is enough. */
    private val trackedVisits = mutableSetOf<String>()

    override suspend fun sources(): List<FeedSource> = feedSources().map { source ->
        FeedSource(
            id = source.id,
            name = source.name,
            accent = SourceIdentityTable.accentFor(source.id),
            capabilities = source.capabilities,
            trendTabs = source.trendSource
                ?.getTrendTabs()
                .orEmpty()
                .mapNotNull(::feedTrendTab),
            categories = if (source.capabilities.feed.supportsCategories) {
                categoriesOf(source)
            } else {
                emptyList()
            },
            supportsDismiss = registry?.feed(source.id) != null,
        )
    }

    override suspend fun load(query: FeedQuery): Result<FeedPageData> =
        load(query, append = false)

    override suspend fun load(query: FeedQuery, append: Boolean): Result<FeedPageData> {
        // One rule read per page, not per row; a failed read hides nothing.
        blockFilter.refresh()
        val trendTabId = query.trendTabId
        val read = if (trendTabId != null) {
            loadTrend(query, trendTabId)
        } else {
            val targets = targetSourceIds(query)
            if (targets.isEmpty()) {
                return Result.success(FeedPageData(items = emptyList(), hasMore = false))
            }
            val keyword = query.keyword?.trim()?.takeIf { it.isNotBlank() }
            reader.read(
                query = query,
                targets = targets,
                append = append,
                fetch = { source, token ->
                    val mapTopic: (ai.saniou.thread.domain.model.forum.Topic) -> FeedItem =
                        { it.toFeedItem(nowMs(), source.capabilities) }
                    if (keyword != null) {
                        loadSearchSourcePage(source, keyword, token, mapTopic)
                    } else {
                        loadFeedSourcePage(source, query, token, mapTopic)
                    }
                },
                hideBlocked = { items -> items.hideBlocked() },
            )
        }
        return read
            .onSuccess { page -> remember(query, page, append) }
            .recoverCached(query, append)
    }

    override suspend fun hideNotInterested(item: FeedItem): Result<Unit> =
        onNotInterested(item)

    /**
     * 标签页的一页：真实 `getTagFeed`（`GET /tag/{tag}/l/latest.json?page=n`）。
     *
     * 复用与信息流同一个 [Topic.toFeedItem] 投影，所以标签页的行、时间标签和后续
     * 跳转与信息流一致；页号就是标签页自己的页码，不做 token 猜测。
     */
    override suspend fun loadTagPage(
        sourceId: String,
        tag: String,
        page: Int,
    ): Result<FeedPageData> {
        if (tag.isBlank()) return Result.failure(IllegalArgumentException("标签不能为空"))
        if (page < 0) return Result.failure(IllegalArgumentException("页码不能为负"))
        val connector = registry?.feed(sourceId) ?: return Result.failure(
            UnsupportedOperationException("来源 $sourceId 没有标签页"),
        )
        val capabilities = sourceRepository.getSource(sourceId)?.capabilities
            ?: SourceCapabilities.Default
        return connector.getFeedPage(
            FeedRequest(page = page, tags = listOf(tag.trim())),
        ).map { read ->
            FeedPageData(
                items = read.data.map { it.toFeedItem(nowMs(), capabilities) },
                hasMore = read.nextCursor != null,
            )
        }
    }

    override suspend fun tagNotificationLevel(
        sourceId: String,
        tag: String,
    ): Result<TopicNotificationLevel> = registry?.tag(sourceId)
        ?.notificationLevel(tag)
        ?: Result.failure(UnsupportedOperationException("来源 $sourceId 未接入标签通知设置"))

    override suspend fun setTagNotificationLevel(
        sourceId: String,
        tag: String,
        level: TopicNotificationLevel,
    ): Result<Unit> = registry?.tag(sourceId)
        ?.setNotificationLevel(tag, level)
        ?: Result.failure(UnsupportedOperationException("来源 $sourceId 未接入标签通知设置"))

    /**
     * Saves the whole topic row through the same writer the reader uses, so a save
     * made here shows up in the Library and in the thread's 收藏 button.
     */
    override suspend fun setSaved(item: FeedItem, saved: Boolean): Result<Unit> {
        val writer = bookmarkWriter
            ?: return Result.failure(UnsupportedOperationException("该来源未接入收藏"))
        val (sourceId, topicId) = item.targetIdentity()
            ?: return Result.failure(IllegalArgumentException("无法识别信息流条目标识：${item.id}"))
        return writer.setSaved(
            sourceId = sourceId,
            topicId = topicId,
            postId = topicId,
            saved = saved,
            title = item.title,
            // A bookmark row shows its content, and the title is what identifies the
            // topic in the Library; the excerpt is only a fallback for untitled rows.
            content = item.title.ifBlank { item.excerpt },
        )
    }

    /**
     * Read state is the local `lastVisitedAt` marker (the same column the smart
     * collections count), plus a best-effort server visit so the source's own unread
     * badge agrees. Clearing the marker is what "标记为未读" means here.
     */
    override suspend fun setRead(item: FeedItem, read: Boolean): Result<Unit> {
        val repository = topicRepository
            ?: return Result.failure(UnsupportedOperationException("未接入阅读状态存储"))
        val (sourceId, topicId) = item.targetIdentity()
            ?: return Result.failure(IllegalArgumentException("无法识别信息流条目标识：${item.id}"))
        val tracking = registry?.topicTracking(sourceId)
        if (read) {
            val visitKey = "$sourceId:$topicId"
            if (tracking != null && visitKey !in trackedVisits) {
                // Best-effort: a failed visit is retried on the next toggle and never
                // blocks the local marker, which stays authoritative for the list.
                runCatching { tracking.trackVisit(topicId) }
                    .onSuccess { if (it.isSuccess) trackedVisits += visitKey }
            }
        } else {
            trackedVisits -= "$sourceId:$topicId"
            if (tracking != null) runCatching { tracking.markUnread(topicId) }
        }
        return repository.updateTopicLastAccessTime(
            sourceId = sourceId,
            topicId = topicId,
            visitedAt = if (read) nowMs() else null,
        )
    }

    // Platform callbacks (AWT clipboard, desktop share) throw; this is the boundary where
    // a throw becomes a reported failure instead of a silent success.
    override fun copyToClipboard(text: String): Result<Unit> {
        if (text.isBlank()) return Result.failure(IllegalArgumentException("没有可复制的链接"))
        val copy = onCopy
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入剪贴板"))
        return runCatching { copy(text) }
    }

    override fun share(title: String, link: String): Result<Unit> {
        val share = onShare
            ?: return Result.failure(UnsupportedOperationException("当前宿主没有接入分享"))
        return runCatching { share(title, link) }
    }

    override fun openItem(item: FeedItem) = onOpen(item)

    // ---- view preferences ----------------------------------------------------------------

    override suspend fun preferences(): FeedPreferences {
        val store = settings ?: return FeedPreferences.Default
        val mode = runCatching { store.getValue<String>(VIEW_MODE_KEY) }.getOrNull()
        val width = runCatching { store.getValue<String>(COLUMN_WIDTH_KEY) }
            .getOrNull()?.toIntOrNull()
        val multi = runCatching { store.getValue<String>(MULTI_COLUMN_KEY) }.getOrNull()
        val pins = runCatching { store.getValue<String>(CATEGORY_PINS_KEY) }.getOrNull()
        return FeedPreferences(
            viewMode = FeedViewMode.entries.firstOrNull { it.name == mode }
                ?: FeedViewMode.Compact,
            columnWidthDp = width ?: FeedPreferences.DEFAULT_COLUMN_WIDTH_DP,
            multiColumn = multi == "true",
            pinnedCategoryIds = FeedPinsCodec.parse(pins),
        )
    }

    override suspend fun savePreferences(preferences: FeedPreferences): Result<Unit> =
        FeedPersistence.savePreferences(settings, preferences)

    /**
     * Bulk read write over the rows the page showed as unread; see [FeedPersistence].
     *
     * The per-row [setRead] path is the only honest writer: it owns the local visit marker
     * **and** the source's own visit call, and it already reports a failure per row.
     */
    override suspend fun markAllRead(items: List<FeedItem>): Result<FeedMarkAllReadOutcome> {
        if (topicRepository == null) {
            return Result.failure(UnsupportedOperationException("未接入阅读状态存储"))
        }
        return FeedPersistence.markAllRead(items) { item, read -> setRead(item, read) }
    }

    // ---- block rules (the .hidden-by-filter manager) --------------------------------------

    override suspend fun blockRules(): List<FeedBlockRule> = blockFilter.rules.orEmpty()
        .map { FeedBlockRule(id = it.id, label = ContentBlockMatcher.describe(it)) }

    override suspend fun addBlockKeyword(keyword: String): Result<List<FeedBlockRule>> =
        if (blockFilter.addKeywordRule(listOf(keyword))) {
            Result.success(blockRules())
        } else {
            Result.failure(IllegalStateException("屏蔽规则保存失败"))
        }

    override suspend fun removeBlockRule(id: Long): Result<List<FeedBlockRule>> =
        if (blockFilter.removeBlock(id)) {
            Result.success(blockRules())
        } else {
            Result.failure(IllegalStateException("屏蔽规则删除失败"))
        }

    // ---- bulk dismiss --------------------------------------------------------------------

    override suspend fun dismiss(
        sourceId: String,
        unreadOnly: Boolean,
        categoryId: String?,
    ): Result<Unit> {
        val connector = registry?.feed(sourceId)
            ?: return Result.failure(
                UnsupportedOperationException("来源 $sourceId 未接入清除未读"),
            )
        return if (unreadOnly) {
            // Empty ids is the “everything unread” selection (`filter=unread` server side).
            connector.dismissUnreadTopics(emptyList(), "dismiss_posts")
        } else {
            connector.dismissNewTopics(categoryId)
        }
    }

    // ---- reads -----------------------------------------------------------------------------

    /**
     * One trend page of the scoped source. The cursor is the source's own token; nothing about
     * its shape is interpreted here.
     */
    private suspend fun loadTrend(query: FeedQuery, tabId: String): Result<FeedPageData> {
        val sourceId = query.sourceId
            ?: return Result.failure(IllegalArgumentException("榜单需要先选择一个来源"))
        val source = sourceRepository.getSource(sourceId)
            ?: return Result.failure(IllegalStateException("未知来源：$sourceId"))
        return readTrendPage(source, tabId, query.tokens[sourceId]).map { page ->
            val (visible, blocked) = page.items.hideBlocked()
            FeedPageData(
                items = visible,
                loadedSourceIds = setOf(sourceId),
                tokens = page.next?.let { mapOf(sourceId to it) }.orEmpty(),
                hasMore = page.hasMore,
                hiddenByFilter = blocked,
            )
        }
    }

    // ---- cache -----------------------------------------------------------------------------

    private suspend fun remember(query: FeedQuery, page: FeedPageData, append: Boolean) {
        if (append) return
        sessionCache.put(query.fingerprint(), page.items, page.hiddenByFilter)
    }

    /**
     * A full read that failed while a previous page exists for the same query keeps the rows
     * on screen, labelled stale. Tokens are not replayed: the old cursor belongs to the last
     * successful read, and “load more” on stale data would mix two states.
     */
    private suspend fun Result<FeedPageData>.recoverCached(
        query: FeedQuery,
        append: Boolean,
    ): Result<FeedPageData> {
        if (append) return this
        if (exceptionOrNull() == null) return this
        val cached = sessionCache.get(query.fingerprint()) ?: return this
        if (cached.first.isEmpty()) return this
        return Result.success(
            FeedPageData(
                items = cached.first,
                loadedSourceIds = query.sourceId?.let(::setOf).orEmpty(),
                hasMore = false,
                hiddenByFilter = cached.second,
                cached = true,
                staleLabel = STALE_LABEL,
            ),
        )
    }

    // ---- mapping helpers -------------------------------------------------------------------

    /**
     * A feed row as the block matcher sees it.
     *
     * The row carries no author id (the feed DTO never had one), so a user rule matches the
     * display name — the same fallback TiebaLite uses for its list rows. The board **id** is
     * what a channel-scoped rule names; its display name is not an identity.
     */
    private fun FeedItem.blockTarget(): ContentBlockTarget = ContentBlockTarget(
        text = listOfNotNull(title, excerpt).joinToString("\n"),
        userName = authorName.takeIf { it.isNotBlank() },
        sourceId = sourceId,
        channelId = channelId.takeIf { it.isNotBlank() },
    )

    private fun List<FeedItem>.hideBlocked(): Pair<List<FeedItem>, Int> {
        var blocked = 0
        val visible = filter { item ->
            val hidden = blockFilter.hiddenReason(item.blockTarget()) != null
            if (hidden) blocked += 1
            !hidden
        }
        return visible to blocked
    }

    private fun feedSources() = sourceRepository
        .getAvailableSources()
        .filter { it.capabilities.supportsFeedAggregation }

    private fun targetSourceIds(query: FeedQuery): List<String> {
        val available = feedSources().map { it.id }
        val scoped = if (query.sourceIds.isEmpty()) {
            available
        } else {
            available.filter { it in query.sourceIds }
        }
        val sourceId = query.sourceId ?: return scoped
        val matching = scoped.filter { it == sourceId }
        if (matching.isNotEmpty()) return matching
        // A source outside the aggregate catalog can still be read by id, but only
        // when the caller did not restrict the read to an explicit retry subset.
        return if (query.sourceIds.isEmpty()) {
            listOfNotNull(sourceRepository.getSource(sourceId)?.id)
        } else {
            emptyList()
        }
    }

    private fun sourceName(sourceId: String): String =
        sourceRepository.getSource(sourceId)?.name ?: sourceId

    private companion object {
        // The persisted key layout lives in FeedPersistence; this adapter must not keep a
        // second copy of it, or a read and a write could silently address different keys.
        val VIEW_MODE_KEY = FeedPersistence.VIEW_MODE_KEY
        val COLUMN_WIDTH_KEY = FeedPersistence.COLUMN_WIDTH_KEY
        val MULTI_COLUMN_KEY = FeedPersistence.MULTI_COLUMN_KEY
        val CATEGORY_PINS_KEY = FeedPersistence.CATEGORY_PINS_KEY
        const val STALE_LABEL = "显示上次加载的内容"
    }
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
