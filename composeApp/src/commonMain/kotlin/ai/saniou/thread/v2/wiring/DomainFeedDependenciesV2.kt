package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.feed.FeedDependenciesV2
import ai.saniou.thread.v2.feed.FeedItemV2
import ai.saniou.thread.v2.feed.FeedPageDataV2
import ai.saniou.thread.v2.feed.FeedQueryV2
import ai.saniou.thread.v2.feed.FeedSourceV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production adapter from [SourceRepository] to the feed port.
 *
 * Known wiring gaps (reported, not hidden):
 * - `getAggregatedFeed` only accepts page + source ids, so `filter`, `sort` and
 *   `keyword` are not forwarded. They are reflected in the UI state and would
 *   need a connector-level `FeedRequest` entry point.
 * - `Topic` carries no unread/visited flag yet; rows stay "read".
 */
class DomainFeedDependenciesV2(
    private val sourceRepository: SourceRepository,
    private val onOpen: (FeedItemV2) -> Unit = {},
    private val onCopy: (String) -> Unit = {},
    private val onShare: (title: String, link: String) -> Unit = { _, _ -> },
    private val onNotInterested: suspend (FeedItemV2) -> Result<Unit> = { Result.success(Unit) },
    private val nowMs: () -> Long = { currentTimeMs() },
) : FeedDependenciesV2 {

    override suspend fun sources(): List<FeedSourceV2> = sourceRepository
        .getAvailableSources()
        .filter { it.capabilities.supportsFeedAggregation }
        .map { source ->
            FeedSourceV2(
                id = source.id,
                name = source.name,
                accent = SourceIdentityTableV2.accentFor(source.id),
                capabilities = source.capabilities,
            )
        }

    override suspend fun load(query: FeedQueryV2): Result<FeedPageDataV2> =
        sourceRepository
            .getAggregatedFeed(
                page = query.page + 1,
                sourceIds = query.sourceId?.let { setOf(it) },
            )
            .map { page ->
                FeedPageDataV2(
                    items = page.topics.map { topic -> topic.toFeedItem(nowMs()) },
                    loadedSourceIds = page.topics.map { it.sourceId }.toSet(),
                    hasMore = page.hasMore,
                )
            }

    override suspend fun hideNotInterested(item: FeedItemV2): Result<Unit> =
        onNotInterested(item)

    override fun copyToClipboard(text: String) = onCopy(text)

    override fun share(title: String, link: String) = onShare(title, link)

    override fun openItem(item: FeedItemV2) = onOpen(item)
}

@OptIn(ExperimentalTime::class)
internal fun Topic.toFeedItem(nowMs: Long): FeedItemV2 = FeedItemV2(
    id = "$sourceId:$id",
    sourceId = sourceId,
    sourceName = sourceName,
    channelName = channelName,
    title = title ?: content.lineSequence().firstOrNull().orEmpty().take(80),
    excerpt = summary ?: content.replace('\n', ' ').take(120),
    authorName = author.name,
    replyCount = commentCount,
    timeLabel = relativeTimeLabelV2(nowMs, createdAt.toEpochMilliseconds()),
    saved = isCollected == true,
    tags = tags.map { it.name },
    link = sourceUrl,
)

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
