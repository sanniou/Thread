package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.feature.channels.ChannelTopic
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.format.relativeTimeLabel
import kotlin.time.ExperimentalTime

/**
 * Shared `Topic` → presentation mapping for the aggregated feed and the channel
 * browser. Keeping one function means title fallback, excerpt, author, reply count,
 * tags, link and relative time cannot drift between the two list surfaces.
 *
 * The row's identity fields come from the source's own [SourceCapabilities]: a source that
 * names authors by hash ([SourceCapabilities.authorIdentityIsId]) prints the hash, a source
 * without portraits ([SourceCapabilities.supportsAuthorAvatars]) hides the disc, and the
 * payload's blank-field sentinels ([SourceCapabilities.usesPlaceholderSentinels]) are
 * normalized to absent here so no row prints 无名氏/无标题.
 */
@OptIn(ExperimentalTime::class)
internal fun Topic.toFeedItem(
    nowMs: Long,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
): FeedItem = FeedItem(
    id = "$sourceId:$id",
    sourceId = sourceId,
    sourceName = sourceName,
    channelId = channelId,
    channelName = channelName,
    // A sentinel title is "the payload left it blank", not a title the row may print.
    title = (title ?: content.lineSequence().firstOrNull().orEmpty().take(80))
        .displayTitle(capabilities),
    excerpt = summary?.takeIf { it.isNotBlank() } ?: content.replace('\n', ' ').take(120),
    usesPlaceholderSentinels = capabilities.usesPlaceholderSentinels,
    authorName = author.displayAuthorName(capabilities),
    // `Author.avatar` is the source's own portrait URL; a source that reports none keeps
    // the initials disc instead of a guessed path. `showAuthorAvatar` is the separate
    // declaration that says whether this source sends portraits at all (NMB does not).
    authorAvatarUrl = author.avatar.orEmpty(),
    showAuthorAvatar = capabilities.supportsAuthorAvatars,
    replyCount = commentCount,
    replyCountKnown = commentCountKnown,
    timeLabel = if (createdAtKnown) {
        relativeTimeLabel(nowMs, createdAt.toEpochMilliseconds())
    } else {
        ""
    },
    saved = isCollected == true,
    tags = tags.map { it.name },
    link = sourceUrl,
    createdMillis = if (createdAtKnown) createdAt.toEpochMilliseconds() else 0,
    lastActivityMillis = lastReplyAt ?: createdAt.toEpochMilliseconds(),
)

/**
 * Channel rows add only what the feed row does not need: the explicit topic id
 * (no `"<source>:<id>"` parsing at the page) and a pin slot.
 *
 * `Topic` carries no pin flag, so production cannot honestly set [ChannelTopic.pinned];
 * the UI reserves the badge for connectors that add it to the domain model.
 */
@OptIn(ExperimentalTime::class)
internal fun Topic.toChannelTopic(
    nowMs: Long,
    capabilities: SourceCapabilities = SourceCapabilities.Default,
): ChannelTopic = ChannelTopic(
    topicId = id,
    feed = toFeedItem(nowMs, capabilities),
    pinned = false,
    // The row's real cover: the topic's own first picture (thumbnail when the payload has
    // one). Null when the thread carries none, which keeps the author's initials disc.
    coverUrl = images.firstOrNull { it.thumbnailUrl.isNullOrBlank().not() || it.originalUrl.isNotBlank() }
        ?.let { image -> image.thumbnailUrl?.takeIf(String::isNotBlank) ?: image.originalUrl }
        ?.takeIf(String::isNotBlank),
)
