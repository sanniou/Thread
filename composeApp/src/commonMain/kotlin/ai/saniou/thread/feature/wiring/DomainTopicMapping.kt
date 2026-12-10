package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.feature.channels.ChannelTopic
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.format.relativeTimeLabel
import kotlin.time.ExperimentalTime

/**
 * Shared `Topic` → presentation mapping for the aggregated feed and the channel
 * browser. Keeping one function means title fallback, excerpt, author, reply count,
 * tags, link and relative time cannot drift between the two list surfaces.
 */
@OptIn(ExperimentalTime::class)
internal fun Topic.toFeedItem(nowMs: Long): FeedItem = FeedItem(
    id = "$sourceId:$id",
    sourceId = sourceId,
    sourceName = sourceName,
    channelId = channelId,
    channelName = channelName,
    title = title ?: content.lineSequence().firstOrNull().orEmpty().take(80),
    excerpt = summary ?: content.replace('\n', ' ').take(120),
    authorName = author.name,
    // `Author.avatar` is the source's own portrait URL; a source that reports none keeps
    // the initials disc instead of a guessed path.
    authorAvatarUrl = author.avatar.orEmpty(),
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
internal fun Topic.toChannelTopic(nowMs: Long): ChannelTopic = ChannelTopic(
    topicId = id,
    feed = toFeedItem(nowMs),
    pinned = false,
)
