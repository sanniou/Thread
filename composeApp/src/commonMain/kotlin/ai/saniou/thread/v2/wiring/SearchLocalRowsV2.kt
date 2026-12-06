package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.v2.dialect.SourceIdentityTableV2
import ai.saniou.thread.v2.format.relativeTimeLabelV2
import ai.saniou.thread.v2.search.SearchPostV2
import ai.saniou.thread.v2.search.SearchTopicV2

/**
 * Cache hits (`search.local`) as v2 rows.
 *
 * The row keeps the *cached* source identity so the reader knows which forum the hit came
 * from, and carries `isLocal = true` so the UI labels it 本地缓存 instead of letting a
 * cached row look like a fresh server result.
 *
 * These are projections only: a cache hit has no reply count and no channel (the LIKE
 * query does not return them), so those fields stay empty rather than being invented.
 */
internal fun GlobalSearchResult.toLocalTopic(now: Long): SearchTopicV2 = SearchTopicV2(
    id = id,
    sourceId = sourceId,
    sourceName = sourceName,
    title = title,
    excerpt = snippet,
    authorName = author.orEmpty(),
    replyCount = 0,
    channelName = "",
    timeLabel = relativeTimeLabelV2(now, publishedAtEpochMillis),
    link = "",
    accent = SourceIdentityTableV2.accentFor(sourceId),
    isLocal = true,
)

/** A cache comment hit; [contextId] is the topic the cached reply belongs to. */
internal fun GlobalSearchResult.toLocalPost(now: Long): SearchPostV2 = SearchPostV2(
    id = id,
    topicId = contextId.orEmpty(),
    sourceId = sourceId,
    sourceName = sourceName,
    topicTitle = null,
    excerpt = snippet,
    authorName = author.orEmpty(),
    timeLabel = relativeTimeLabelV2(now, publishedAtEpochMillis),
    accent = SourceIdentityTableV2.accentFor(sourceId),
    isLocal = true,
)
