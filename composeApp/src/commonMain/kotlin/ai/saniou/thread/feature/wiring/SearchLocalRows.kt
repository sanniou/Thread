package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.feature.dialect.SourceIdentityTable
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.search.SearchPost
import ai.saniou.thread.feature.search.SearchTopic

/**
 * Cache hits (`search.local`) as rows.
 *
 * The row keeps the *cached* source identity so the reader knows which forum the hit came
 * from, and carries `isLocal = true` so the UI labels it 本地缓存 instead of letting a
 * cached row look like a fresh server result.
 *
 * The cache stores the payload's own strings, so the same dialect rules the live pages use
 * apply here: 无标题/无名氏 are blank-field sentinels, not content, and a source that sends no
 * portrait (A岛/NMB) declares `showAuthorAvatar = false` so its rows paint no disc.
 *
 * These are projections only: a cache hit has no reply count and no channel (the LIKE
 * query does not return them), so those fields stay empty rather than being invented.
 */
internal fun GlobalSearchResult.toLocalTopic(
    now: Long,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
): SearchTopic = SearchTopic(
    id = id,
    sourceId = sourceId,
    sourceName = sourceName,
    title = title.displayTitle(capabilities),
    excerpt = snippet,
    usesPlaceholderSentinels = capabilities.usesPlaceholderSentinels,
    authorName = author.displayAuthorText(capabilities),
    showAuthorAvatar = capabilities.supportsAuthorAvatars,
    replyCount = 0,
    channelName = "",
    timeLabel = relativeTimeLabel(now, publishedAtEpochMillis),
    link = "",
    accent = SourceIdentityTable.accentFor(sourceId),
    isLocal = true,
)

/** A cache comment hit; [contextId] is the topic the cached reply belongs to. */
internal fun GlobalSearchResult.toLocalPost(
    now: Long,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
): SearchPost = SearchPost(
    id = id,
    topicId = contextId.orEmpty(),
    sourceId = sourceId,
    sourceName = sourceName,
    topicTitle = null,
    excerpt = snippet,
    authorName = author.displayAuthorText(capabilities),
    showAuthorAvatar = capabilities.supportsAuthorAvatars,
    timeLabel = relativeTimeLabel(now, publishedAtEpochMillis),
    accent = SourceIdentityTable.accentFor(sourceId),
    isLocal = true,
)
