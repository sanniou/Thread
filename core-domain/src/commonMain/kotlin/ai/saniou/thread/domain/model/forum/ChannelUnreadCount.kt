package ai.saniou.thread.domain.model.forum

/**
 * One forum's real unread total, as stored by this device.
 *
 * A topic counts as unread while both of its local read markers are absent —
 * `Topic.lastViewedCommentId` (set when the reader marks a floor read) and
 * `Topic.lastVisitedAt` (set when the feed marks the row read). Neither the channel
 * catalog nor the Discourse payload's `unread` flag is persisted, so this is the only
 * unread state the app can count without a network read.
 */
data class ChannelUnreadCount(
    val sourceId: String,
    val channelId: String,
    val unread: Int,
)
